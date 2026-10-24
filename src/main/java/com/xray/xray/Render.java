package com.xray.xray;

import com.xray.Configuration;
import com.xray.reference.block.BlockData;
import com.xray.utils.PerfStats;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

public class Render
{
    /**
     * How many blocks of an entry the last scan found, for the HUD legend
     */
    public static final class LegendEntry
    {
        public final BlockData entry;
        public final int count;

        public LegendEntry( BlockData entry, int count )
        {
            this.entry = entry;
            this.count = count;
        }
    }

    private static volatile List<LegendEntry> legend = Collections.emptyList();
    // Touching blocks found by the last scan, closest first, to find the one being looked at
    private static volatile List<ScanHits.Group> groups = Collections.emptyList();

    /**
     * Outline vertices built off the render thread, waiting to be uploaded. A buffer of null means
     * "draw nothing". A newer geometry simply replaces one that was never uploaded.
     */
    private static final class Geometry
    {
        final BufferBuilder buffer;
        final int originX, originY, originZ;
        final int vertexCount;

        Geometry( BufferBuilder buffer, int originX, int originY, int originZ, int vertexCount )
        {
            this.buffer = buffer;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.vertexCount = vertexCount;
        }
    }

    private static final Geometry NO_GEOMETRY = new Geometry( null, 0, 0, 0, 0 );
    private static final AtomicReference<Geometry> pendingGeometry = new AtomicReference<>();
    private static final ConcurrentLinkedQueue<BufferBuilder> spareBuffers = new ConcurrentLinkedQueue<>();

    // Render thread only: every outline, relative to listOrigin
    private static final LineMesh outlines = new LineMesh();
    private static int listOriginX, listOriginY, listOriginZ;

    private static final int GL_FRONT_AND_BACK = 1032;
    private static final int GL_LINE = 6913;
    private static final int GL_FILL = 6914;
    private static final int GL_LINES = 1;

    // World camera captured during RenderWorldLastEvent, replayed once OptiFine's shader composite is done
    private static final FloatBuffer projectionBuffer = BufferUtils.createFloatBuffer( 16 );
    private static final FloatBuffer modelViewBuffer = BufferUtils.createFloatBuffer( 16 );
    private static boolean hasDeferred = false;
    private static double cameraX, cameraY, cameraZ;

    /**
     * With an OptiFine shader pack active, anything drawn in RenderWorldLastEvent lands in the shader's
     * gbuffers and is wiped by the final composite. So we only remember the world camera here and do the
     * actual drawing in {@link #drawDeferredOres()}, after OptiFine has switched back to the fixed pipeline.
     */
    public static void deferOres( double x, double y, double z )
    {
        projectionBuffer.clear();
        modelViewBuffer.clear();
        GlStateManager.getFloat( GL11.GL_PROJECTION_MATRIX, projectionBuffer );
        GlStateManager.getFloat( GL11.GL_MODELVIEW_MATRIX, modelViewBuffer );

        cameraX = x;
        cameraY = y;
        cameraZ = z;
        hasDeferred = true;
    }

    public static void drawDeferredOres()
    {
        if( !hasDeferred )
            return;

        hasDeferred = false;

        boolean fog = GL11.glIsEnabled( GL11.GL_FOG );
        GlStateManager.disableFog(); // vanilla has fog off during RenderWorldLastEvent too

        GlStateManager.matrixMode( GL11.GL_PROJECTION );
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.multMatrix( projectionBuffer );
        projectionBuffer.rewind();

        GlStateManager.matrixMode( GL11.GL_MODELVIEW );
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.multMatrix( modelViewBuffer );
        modelViewBuffer.rewind();

        drawOres( cameraX, cameraY, cameraZ );

        GlStateManager.popMatrix();
        GlStateManager.matrixMode( GL11.GL_PROJECTION );
        GlStateManager.popMatrix();
        GlStateManager.matrixMode( GL11.GL_MODELVIEW );

        if( fog )
            GlStateManager.enableFog();
    }

    /**
     * @param entries sorted the way they should be listed
     */
    public static void setLegend( List<LegendEntry> entries )
    {
        legend = Collections.unmodifiableList( entries );
    }

    public static List<LegendEntry> getLegend()
    {
        return legend;
    }

    static void setGroups( List<ScanHits.Group> found )
    {
        groups = Collections.unmodifiableList( found );
    }

    static List<ScanHits.Group> getGroups()
    {
        return groups;
    }

    public static void clearOres()
    {
        legend = Collections.emptyList();
        groups = Collections.emptyList();
        recycle( pendingGeometry.getAndSet( NO_GEOMETRY ) );
    }

    /**
     * Drops cached buffers when XRay is turned off so their memory can be reclaimed
     */
    public static void releaseBuffers()
    {
        clearOres();
        spareBuffers.clear();
    }

    /**
     * Turns the found blocks into outline vertices. Runs on the scan thread so the render thread only has
     * to upload the result; vertices are relative to an origin near the camera to keep float precision.
     */
    static void buildGeometry( ScanHits hits, int originX, int originY, int originZ )
    {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if( buffer == null )
            buffer = new BufferBuilder( 262144 );

        buffer.begin( GL_LINES, DefaultVertexFormats.POSITION_COLOR );
        hits.writeOutlines( buffer, originX, originY, originZ, Configuration.mergeOutlines );
        buffer.finishDrawing();

        int vertexCount = buffer.getVertexCount();
        recycle( pendingGeometry.getAndSet( new Geometry( buffer, originX, originY, originZ, vertexCount ) ) );

        if( PerfStats.enabled() )
            PerfStats.recordBuild( System.nanoTime() - start, vertexCount );
    }

    private static void recycle( Geometry geometry )
    {
        if( geometry != null && geometry.buffer != null )
            spareBuffers.offer( geometry.buffer );
    }

	public static void drawOres( double playerX, double playerY, double playerZ )
	{
        boolean perf = PerfStats.enabled();
        long start = perf ? System.nanoTime() : 0;

        Geometry geometry = pendingGeometry.getAndSet( null );
        if( geometry != null )
            upload( geometry );

        if( !outlines.isEmpty() )
        {
            Profile.BLOCKS.apply(); // Sets GL state for block drawing

            GlStateManager.pushMatrix();
            GlStateManager.translate( listOriginX - playerX, listOriginY - playerY, listOriginZ - playerZ );
            drawLines( outlines, (float) Configuration.outlineThickness );
            GlStateManager.popMatrix();

            Target.drawHighlight( playerX, playerY, playerZ );

            Profile.BLOCKS.clean();
        }

        if( perf )
            PerfStats.recordDraw( System.nanoTime() - start );
	}

    /**
     * Uploads the built vertices into a single VBO, so a frame costs one draw call no matter how many blocks
     * were found. Falls back to compiling a display list (much slower to build) when VBOs aren't supported.
     */
    private static void upload( Geometry geometry )
    {
        long start = System.nanoTime();

        if( geometry.buffer == null ) {
            outlines.clear();
            return;
        }

        listOriginX = geometry.originX;
        listOriginY = geometry.originY;
        listOriginZ = geometry.originZ;
        outlines.upload( geometry.buffer );

        recycle( geometry );

        if( PerfStats.enabled() )
            PerfStats.recordUpload( System.nanoTime() - start );
    }

    /**
     * Draws lines at the given width, on top of a wider pass that darkens what's behind them (by the vertex
     * alpha, so it fades with the outline) to keep them readable on any background
     */
    static void drawLines( LineMesh mesh, float width )
    {
        if( Configuration.outlineShadow )
        {
            GlStateManager.blendFunc( GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
            GlStateManager.glLineWidth( width + 2 );
            mesh.draw();
            GlStateManager.blendFunc( GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
        }

        GlStateManager.glLineWidth( width );
        mesh.draw();
    }

    /**
     * OpenGL Profiles used for rendering blocks and entities
     */
    private enum Profile
    {
        BLOCKS {
            @Override
            public void apply()
            {
                GlStateManager.disableTexture2D();
                GlStateManager.disableDepth();
                GlStateManager.depthMask( false );
                GlStateManager.glPolygonMode( GL_FRONT_AND_BACK, GL_LINE );
                GlStateManager.blendFunc( GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
                GlStateManager.enableBlend();
                GlStateManager.glLineWidth( (float) Configuration.outlineThickness );
            }

            @Override
            public void clean()
            {
                GlStateManager.glPolygonMode( GL_FRONT_AND_BACK, GL_FILL );
                GlStateManager.disableBlend();
                GlStateManager.enableDepth();
                GlStateManager.depthMask( true );
                GlStateManager.enableTexture2D();
            }
        },
        // TODO:
        ENTITIES {
            @Override
            public void apply()
            {}

            @Override
            public void clean()
            {}
        };

        private Profile() {}
        public abstract void apply();
        public abstract void clean();
    }
}
