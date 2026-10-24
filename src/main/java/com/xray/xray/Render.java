package com.xray.xray;

import com.xray.Configuration;
import com.xray.reference.block.BlockInfo;
import com.xray.utils.PerfStats;
import com.xray.utils.Utils;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

public class Render
{
    // Written by the scan thread and block events, read when building geometry. Guarded by itself.
    private static final List<BlockInfo> ores = new ArrayList<>();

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

    // Render thread only: every outline in one VBO (or a display list without VBO support), relative to listOrigin
    private static VertexBuffer vertexBuffer;
    private static final WorldVertexBufferUploader UPLOADER = new WorldVertexBufferUploader();
    private static int displayList = -1;
    private static boolean listEmpty = true;
    private static int listOriginX, listOriginY, listOriginZ;

    private static final int GL_FRONT_AND_BACK = 1032;
    private static final int GL_LINE = 6913;
    private static final int GL_FILL = 6914;
    private static final int GL_LINES = 1;

    // World camera captured during RenderWorldLastEvent, replayed once OptiFine's shader composite is done
    private static final FloatBuffer deferredProjection = BufferUtils.createFloatBuffer( 16 );
    private static final FloatBuffer deferredModelView = BufferUtils.createFloatBuffer( 16 );
    private static boolean hasDeferred = false;
    private static double deferredX, deferredY, deferredZ;

    /**
     * With an OptiFine shader pack active, anything drawn in RenderWorldLastEvent lands in the shader's
     * gbuffers and is wiped by the final composite. So we only remember the world camera here and do the
     * actual drawing in {@link #drawDeferredOres()}, after OptiFine has switched back to the fixed pipeline.
     */
    public static void deferOres( double playerX, double playerY, double playerZ )
    {
        deferredProjection.clear();
        deferredModelView.clear();
        GlStateManager.getFloat( GL11.GL_PROJECTION_MATRIX, deferredProjection );
        GlStateManager.getFloat( GL11.GL_MODELVIEW_MATRIX, deferredModelView );

        deferredX = playerX;
        deferredY = playerY;
        deferredZ = playerZ;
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
        deferredProjection.rewind();
        GlStateManager.multMatrix( deferredProjection );

        GlStateManager.matrixMode( GL11.GL_MODELVIEW );
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        deferredModelView.rewind();
        GlStateManager.multMatrix( deferredModelView );

        drawOres( deferredX, deferredY, deferredZ );

        GlStateManager.popMatrix();
        GlStateManager.matrixMode( GL11.GL_PROJECTION );
        GlStateManager.popMatrix();
        GlStateManager.matrixMode( GL11.GL_MODELVIEW );

        if( fog )
            GlStateManager.enableFog();
    }

    /**
     * Replaces everything we draw with the result of a scan. Call {@link #buildGeometry} afterwards.
     */
    public static void setOres( Collection<BlockInfo> found )
    {
        synchronized( ores ) {
            ores.clear();
            ores.addAll( found );
        }
    }

    public static void addOre( BlockInfo info )
    {
        synchronized( ores ) {
            ores.add( info );
        }
        Controller.requestGeometryRebuild();
    }

    public static void removeOre( BlockInfo info )
    {
        boolean removed;
        synchronized( ores ) {
            removed = ores.remove( info );
        }
        if( removed )
            Controller.requestGeometryRebuild();
    }

    public static void clearOres()
    {
        synchronized( ores ) {
            ores.clear();
        }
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
     * Turns the current blocks into outline vertices. Runs on the scan thread so the render thread only
     * has to upload the result; vertices are relative to an origin near the camera to keep float precision.
     */
    public static void buildGeometry( int originX, int originY, int originZ )
    {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if( buffer == null )
            buffer = new BufferBuilder( 262144 );

        buffer.begin( GL_LINES, DefaultVertexFormats.POSITION_COLOR );
        buffer.setTranslation( -originX, -originY, -originZ );
        synchronized( ores ) {
            for( BlockInfo b : ores )
                Utils.renderBlockBounding( buffer, b, (int) b.alpha );
        }
        buffer.setTranslation( 0, 0, 0 );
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

        if( !listEmpty )
        {
            Profile.BLOCKS.apply(); // Sets GL state for block drawing

            GlStateManager.pushMatrix();
            GlStateManager.translate( listOriginX - playerX, listOriginY - playerY, listOriginZ - playerZ );
            if( vertexBuffer != null )
                drawVertexBuffer();
            else
                GlStateManager.callList( displayList );
            GlStateManager.popMatrix();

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

        listEmpty = geometry.vertexCount == 0;
        if( geometry.buffer == null )
            return;

        listOriginX = geometry.originX;
        listOriginY = geometry.originY;
        listOriginZ = geometry.originZ;

        if( OpenGlHelper.vboSupported )
        {
            if( vertexBuffer == null )
                vertexBuffer = new VertexBuffer( DefaultVertexFormats.POSITION_COLOR );

            vertexBuffer.bufferData( geometry.buffer.getByteBuffer() );
            geometry.buffer.reset();
        }
        else
        {
            if( displayList < 0 )
                displayList = GLAllocation.generateDisplayLists( 1 );

            GlStateManager.glNewList( displayList, GL11.GL_COMPILE );
            UPLOADER.draw( geometry.buffer ); // also resets the buffer, an empty one draws nothing
            GlStateManager.glEndList();
        }

        recycle( geometry );

        if( PerfStats.enabled() )
            PerfStats.recordUpload( System.nanoTime() - start );
    }

    private static void drawVertexBuffer()
    {
        int stride = DefaultVertexFormats.POSITION_COLOR.getSize(); // 3 floats + 4 bytes

        vertexBuffer.bindBuffer();
        GlStateManager.glVertexPointer( 3, GL11.GL_FLOAT, stride, 0 );
        GlStateManager.glColorPointer( 4, GL11.GL_UNSIGNED_BYTE, stride, 12 );
        GlStateManager.glEnableClientState( GL11.GL_VERTEX_ARRAY );
        GlStateManager.glEnableClientState( GL11.GL_COLOR_ARRAY );

        vertexBuffer.drawArrays( GL_LINES );

        vertexBuffer.unbindBuffer();
        GlStateManager.glDisableClientState( GL11.GL_VERTEX_ARRAY );
        GlStateManager.glDisableClientState( GL11.GL_COLOR_ARRAY );
        GlStateManager.resetColor(); // the color array leaves the current color undefined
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
