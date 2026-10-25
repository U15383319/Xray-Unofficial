package pro.mikey.xray.xray;

import com.mojang.blaze3d.matrix.MatrixStack;
import pro.mikey.xray.utils.PerfStats;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.IVertexBuilder;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.utils.RenderBlockProps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.vector.Vector3d;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

public class Render
{
    // Written by the scan thread and block events, read when building geometry. Guarded by itself.
    private static final List<RenderBlockProps> blocks = new ArrayList<>();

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
    private static VertexBuffer vertexBuffer;
    private static boolean empty = true;
    private static int originX, originY, originZ;

    private static final int GL_FRONT_AND_BACK = 1032;
    private static final int GL_LINE = 6913;
    private static final int GL_FILL = 6914;
    private static final int GL_LINES = 1;

    /**
     * Replaces everything we draw with the result of a scan. Call {@link #buildGeometry} afterwards.
     */
    static void setBlocks( Collection<RenderBlockProps> found )
    {
        synchronized( blocks ) {
            blocks.clear();
            blocks.addAll( found );
        }
    }

    static void addBlock( RenderBlockProps block )
    {
        synchronized( blocks ) {
            blocks.add( block );
        }
        Controller.requestGeometryRebuild();
    }

    static void removeBlock( RenderBlockProps block )
    {
        boolean removed;
        synchronized( blocks ) {
            removed = blocks.remove( block );
        }
        if( removed )
            Controller.requestGeometryRebuild();
    }

    static void clear()
    {
        synchronized( blocks ) {
            blocks.clear();
        }
        recycle( pendingGeometry.getAndSet( NO_GEOMETRY ) );
    }

    /**
     * Turns the current blocks into outline vertices. Runs on the scan thread so the render thread only
     * has to upload the result; vertices are relative to an origin near the player to keep float precision.
     */
    static void buildGeometry( BlockPos origin )
    {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if( buffer == null )
            buffer = new BufferBuilder( 262144 );

        buffer.discard();
        buffer.begin( GL_LINES, DefaultVertexFormats.POSITION_COLOR );
        int count;
        synchronized( blocks ) {
            count = blocks.size();
            for( RenderBlockProps block : blocks )
                renderBlock( buffer, block, origin, 1 );
        }
        buffer.finishDrawing();

        int vertexCount = count * 24;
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

        if( empty )
            return;

        Vector3d view = Minecraft.getInstance().gameRenderer.getActiveRenderInfo().getProjectedView();

        // The vertices are relative to the origin, so this offset stays small and precise far from 0,0
        MatrixStack stack = event.getMatrixStack();
        stack.push();
        stack.translate(originX - view.x, originY - view.y, originZ - view.z);

        Profile.BLOCKS.apply(); // Sets GL state for block drawing

        vertexBuffer.bindBuffer();
        DefaultVertexFormats.POSITION_COLOR.setupBufferState( 0L );
        vertexBuffer.draw( stack.getLast().getMatrix(), GL_LINES ); // one draw call for every outline
        VertexBuffer.unbindBuffer();
        DefaultVertexFormats.POSITION_COLOR.clearBufferState();

        Profile.BLOCKS.clean();
        stack.pop();
	}

    /**
     * Uploads the built vertices into the VBO, on the render thread
     */
    private static void upload( Geometry geometry )
    {
        long start = System.nanoTime();

        empty = geometry.vertexCount == 0;
        if( geometry.buffer == null )
            return;

        if( vertexBuffer == null )
            vertexBuffer = new VertexBuffer( DefaultVertexFormats.POSITION_COLOR );

        originX = geometry.originX;
        originY = geometry.originY;
        originZ = geometry.originZ;
        vertexBuffer.upload( geometry.buffer );

        recycle( geometry );

        if( PerfStats.enabled() )
            PerfStats.recordUpload( System.nanoTime() - start );
    }

	private static void renderBlock(IVertexBuilder buffer, RenderBlockProps props, BlockPos origin, float opacity) {
        final float red = (props.getColor() >> 16 & 0xff) / 255f;
        final float green = (props.getColor() >> 8 & 0xff) / 255f;
        final float blue = (props.getColor() & 0xff) / 255f;
        final int x = props.getPos().getX() - origin.getX(), y = props.getPos().getY() - origin.getY(), z = props.getPos().getZ() - origin.getZ();

        buffer.pos(x + 0, y + 1, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 1, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 1, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 1, z + 0).color(red, green, blue, opacity).endVertex();

        // BOTTOM
        buffer.pos(x + 1, y + 0, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 0, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 0, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 0, z + 0).color(red, green, blue, opacity).endVertex();

        // Edge 1
        buffer.pos(x + 1, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 1).color(red, green, blue, opacity).endVertex();

        // Edge 2
        buffer.pos(x + 1, y + 0, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 1, y + 1, z + 0).color(red, green, blue, opacity).endVertex();

        // Edge 3
        buffer.pos(x + 0, y + 0, z + 1).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 1, z + 1).color(red, green, blue, opacity).endVertex();

        // Edge 4
        buffer.pos(x + 0, y + 0, z + 0).color(red, green, blue, opacity).endVertex();
        buffer.pos(x + 0, y + 1, z + 0).color(red, green, blue, opacity).endVertex();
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
