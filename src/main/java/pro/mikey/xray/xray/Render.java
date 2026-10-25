package pro.mikey.xray.xray;

import com.mojang.blaze3d.matrix.MatrixStack;
import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.PerfStats;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import pro.mikey.xray.Configuration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.vector.Matrix4f;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;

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

    // Render thread only: every outline in one VBO, relative to the origin
    private static final LineMesh outlines = new LineMesh();
    private static int originX, originY, originZ;

    private static final int GL_FRONT_AND_BACK = 1032;
    private static final int GL_LINE = 6913;
    private static final int GL_FILL = 6914;
    private static final int GL_LINES = 1;

    /**
     * @param entries sorted the way they should be listed
     */
    static void setLegend( List<LegendEntry> entries )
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

    static void clear()
    {
        legend = Collections.emptyList();
        groups = Collections.emptyList();
        recycle( pendingGeometry.getAndSet( NO_GEOMETRY ) );
    }

    /**
     * Turns the found blocks into outline vertices. Runs on the scan thread so the render thread only
     * has to upload the result; vertices are relative to an origin near the player to keep float precision.
     */
    static void buildGeometry( ScanHits hits, BlockPos origin )
    {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if( buffer == null )
            buffer = new BufferBuilder( 262144 );

        buffer.discard();
        buffer.begin( GL_LINES, DefaultVertexFormats.POSITION_COLOR );
        int vertexCount = hits.writeOutlines( buffer, origin.getX(), origin.getY(), origin.getZ(), Configuration.general.mergeOutlines.get() );
        buffer.finishDrawing();

        recycle( pendingGeometry.getAndSet( new Geometry( buffer, origin.getX(), origin.getY(), origin.getZ(), vertexCount ) ) );

        if( PerfStats.enabled() )
            PerfStats.recordBuild( System.nanoTime() - start, vertexCount );
    }

    private static void recycle( Geometry geometry )
    {
        if( geometry != null && geometry.buffer != null )
            spareBuffers.offer( geometry.buffer );
    }

	static void renderBlocks(RenderWorldLastEvent event) {
        long start = PerfStats.enabled() ? System.nanoTime() : 0;
        renderBlocksImpl(event);
        if( PerfStats.enabled() )
            PerfStats.recordDraw( System.nanoTime() - start );
	}

	private static void renderBlocksImpl(RenderWorldLastEvent event) {
        Geometry geometry = pendingGeometry.getAndSet( null );
        if( geometry != null )
            upload( geometry );

        if( outlines.isEmpty() )
            return;

        Vector3d view = Minecraft.getInstance().gameRenderer.getActiveRenderInfo().getProjectedView();

        Profile.BLOCKS.apply(); // Sets GL state for block drawing

        // The vertices are relative to the origin, so this offset stays small and precise far from 0,0
        MatrixStack stack = event.getMatrixStack();
        stack.push();
        stack.translate(originX - view.x, originY - view.y, originZ - view.z);
        drawLines( outlines, stack.getLast().getMatrix(), (float) Configuration.general.outlineThickness.get().doubleValue() ); // one draw call for every outline
        stack.pop();

        Target.drawHighlight( stack, view );

        Profile.BLOCKS.clean();
	}

    /**
     * Uploads the built vertices into the VBO, on the render thread
     */
    private static void upload( Geometry geometry )
    {
        long start = System.nanoTime();

        if( geometry.buffer == null ) {
            outlines.clear();
            return;
        }

        originX = geometry.originX;
        originY = geometry.originY;
        originZ = geometry.originZ;
        outlines.upload( geometry.buffer, geometry.vertexCount );

        recycle( geometry );

        if( PerfStats.enabled() )
            PerfStats.recordUpload( System.nanoTime() - start );
    }

    /**
     * Draws lines at the given width, on top of a wider pass that darkens what's behind them to keep them
     * readable on any background
     */
    static void drawLines( LineMesh mesh, Matrix4f matrix, float width )
    {
        if( Configuration.general.outlineShadow.get() )
        {
            RenderSystem.blendFunc( GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
            RenderSystem.lineWidth( width + 2 );
            mesh.draw( matrix );
            RenderSystem.blendFunc( GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
        }

        RenderSystem.lineWidth( width );
        mesh.draw( matrix );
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
                RenderSystem.disableTexture();
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask( false );
                RenderSystem.polygonMode( GL_FRONT_AND_BACK, GL_LINE );
                RenderSystem.blendFunc( GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA );
                RenderSystem.enableBlend();
                RenderSystem.lineWidth( (float) Configuration.general.outlineThickness.get().doubleValue() );
            }

            @Override
            public void clean()
            {
                RenderSystem.polygonMode( GL_FRONT_AND_BACK, GL_FILL );
                RenderSystem.disableBlend();
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask( true );
                RenderSystem.enableTexture();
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
