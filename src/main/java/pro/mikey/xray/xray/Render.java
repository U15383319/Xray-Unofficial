package pro.mikey.xray.xray;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import pro.mikey.xray.utils.PerfStats;
import pro.mikey.xray.utils.RenderBlockProps;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

public class Render {
    // Written by the scan thread, read when building geometry. Guarded by itself.
    private static final List<RenderBlockProps> blocks = new ArrayList<>();

    /**
     * Outline vertices built off the render thread, waiting to be uploaded. A buffer of null means
     * "draw nothing". A newer geometry simply replaces one that was never uploaded.
     */
    private record Geometry(BufferBuilder buffer, BufferBuilder.RenderedBuffer vertices, int originX, int originY, int originZ, int vertexCount) {}

    private static final Geometry NO_GEOMETRY = new Geometry(null, null, 0, 0, 0, 0);
    private static final AtomicReference<Geometry> pendingGeometry = new AtomicReference<>();
    private static final ConcurrentLinkedQueue<BufferBuilder> spareBuffers = new ConcurrentLinkedQueue<>();

    // Render thread only: every outline in one VBO, relative to the origin
    private static VertexBuffer vertexBuffer;
    private static boolean empty = true;
    private static int originX, originY, originZ;
    // The camera's rotation for this frame, see captureView
    private static final Matrix4f viewRotation = new Matrix4f();

    /**
     * Replaces everything we draw with the result of a scan. Call {@link #buildGeometry} afterwards.
     */
    static void setBlocks(Collection<RenderBlockProps> found) {
        synchronized (blocks) {
            blocks.clear();
            blocks.addAll(found);
        }
    }

    static void clear() {
        synchronized (blocks) {
            blocks.clear();
        }
        recycle(pendingGeometry.getAndSet(NO_GEOMETRY));
    }

    /**
     * Turns the current blocks into outline vertices. Runs on the scan thread so the render thread only
     * has to upload the result; vertices are relative to an origin near the player to keep float precision.
     */
    static void buildGeometry(BlockPos origin) {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if (buffer == null)
            buffer = new BufferBuilder(262144);

        buffer.discard();
        buffer.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        int count;
        synchronized (blocks) {
            count = blocks.size();
            for (RenderBlockProps block : blocks)
                renderBlock(buffer, block, origin);
        }
        BufferBuilder.RenderedBuffer vertices = buffer.end();

        int vertexCount = count * 24;
        recycle(pendingGeometry.getAndSet(new Geometry(buffer, vertices, origin.getX(), origin.getY(), origin.getZ(), vertexCount)));

        if (PerfStats.enabled())
            PerfStats.recordBuild(System.nanoTime() - start, vertexCount);
    }

    /**
     * Hands a builder back for the next scan, which discards whatever it still holds
     */
    private static void recycle(Geometry geometry) {
        if (geometry != null && geometry.buffer() != null)
            spareBuffers.offer(geometry.buffer());
    }

    /**
     * AFTER_LEVEL, where we draw, hands over the projection's pose stack instead of the camera's (Forge 47), so
     * the camera rotation is taken from a stage drawn inside the level, earlier in the same frame.
     */
    static void captureView(PoseStack levelPose) {
        viewRotation.set(levelPose.last().pose());
    }

    static void renderBlocks(RenderLevelStageEvent event) {
        long start = PerfStats.enabled() ? System.nanoTime() : 0;
        renderBlocksImpl(event);
        if (PerfStats.enabled())
            PerfStats.recordDraw(System.nanoTime() - start);
    }

    private static void renderBlocksImpl(RenderLevelStageEvent event) {
        Geometry geometry = pendingGeometry.getAndSet(null);
        if (geometry != null)
            upload(geometry);

        if (empty)
            return;

        Vec3 view = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();

        // No GL_LINE_SMOOTH: anti-aliased lines made drawing about ten times slower with many outlines
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();

        // The vertices are relative to the origin, so this offset stays small and precise far from 0,0
        PoseStack matrix = new PoseStack();
        matrix.mulPoseMatrix(viewRotation);
        matrix.translate(originX - view.x, originY - view.y, originZ - view.z);
        vertexBuffer.bind();
        vertexBuffer.drawWithShader(matrix.last().pose(), new Matrix4f(event.getProjectionMatrix()), GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();

        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    /**
     * Uploads the built vertices into the VBO, on the render thread
     */
    private static void upload(Geometry geometry) {
        long start = System.nanoTime();

        empty = geometry.vertexCount() == 0;
        if (geometry.buffer() == null)
            return;
        if (empty) {
            recycle(geometry);
            return;
        }

        if (vertexBuffer == null)
            vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);

        originX = geometry.originX();
        originY = geometry.originY();
        originZ = geometry.originZ();
        // Since 1.19 a VBO has to be bound to upload into it; the upload releases the vertices
        vertexBuffer.bind();
        vertexBuffer.upload(geometry.vertices());
        VertexBuffer.unbind();

        recycle(geometry);

        if (PerfStats.enabled())
            PerfStats.recordUpload(System.nanoTime() - start);
    }

    private static void renderBlock(BufferBuilder buffer, RenderBlockProps props, BlockPos origin) {
        final float size = 1.0f, opacity = 1F;
        final float red = (props.getColor() >> 16 & 0xff) / 255f;
        final float green = (props.getColor() >> 8 & 0xff) / 255f;
        final float blue = (props.getColor() & 0xff) / 255f;
        final int x = props.getPos().getX() - origin.getX(), y = props.getPos().getY() - origin.getY(), z = props.getPos().getZ() - origin.getZ();

        buffer.vertex(x, y + size, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y + size, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y + size, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y + size, z).color(red, green, blue, opacity).endVertex();

        // BOTTOM
        buffer.vertex(x + size, y, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y, z).color(red, green, blue, opacity).endVertex();

        // Edge 1
        buffer.vertex(x + size, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z + size).color(red, green, blue, opacity).endVertex();

        // Edge 2
        buffer.vertex(x + size, y, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x + size, y + size, z).color(red, green, blue, opacity).endVertex();

        // Edge 3
        buffer.vertex(x, y, z + size).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y + size, z + size).color(red, green, blue, opacity).endVertex();

        // Edge 4
        buffer.vertex(x, y, z).color(red, green, blue, opacity).endVertex();
        buffer.vertex(x, y + size, z).color(red, green, blue, opacity).endVertex();
    }
}
