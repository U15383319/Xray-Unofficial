package pro.mikey.xray.xray;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.PerfStats;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;

public class Render {
    /**
     * How many blocks of an entry the last scan found, for the HUD legend
     */
    public static final class LegendEntry {
        public final BlockData entry;
        public final int count;

        public LegendEntry(BlockData entry, int count) {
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
    private record Geometry(BufferBuilder buffer, BufferBuilder.RenderedBuffer vertices, int originX, int originY, int originZ, int vertexCount) {}

    private static final Geometry NO_GEOMETRY = new Geometry(null, null, 0, 0, 0, 0);
    private static final AtomicReference<Geometry> pendingGeometry = new AtomicReference<>();
    private static final ConcurrentLinkedQueue<BufferBuilder> spareBuffers = new ConcurrentLinkedQueue<>();

    // Render thread only: every outline in one VBO, relative to the origin
    private static final LineMesh outlines = new LineMesh();
    private static int originX, originY, originZ;
    // The camera's rotation for this frame, see captureView
    private static final Matrix4f viewRotation = new Matrix4f();

    /**
     * @param entries sorted the way they should be listed
     */
    static void setLegend(List<LegendEntry> entries) {
        legend = Collections.unmodifiableList(entries);
    }

    public static List<LegendEntry> getLegend() {
        return legend;
    }

    static void setGroups(List<ScanHits.Group> found) {
        groups = Collections.unmodifiableList(found);
    }

    static List<ScanHits.Group> getGroups() {
        return groups;
    }

    static void clear() {
        legend = Collections.emptyList();
        groups = Collections.emptyList();
        recycle(pendingGeometry.getAndSet(NO_GEOMETRY));
    }

    /**
     * Turns the found blocks into outline vertices. Runs on the scan thread so the render thread only
     * has to upload the result; vertices are relative to an origin near the player to keep float precision.
     */
    static void buildGeometry(ScanHits hits, BlockPos origin) {
        long start = System.nanoTime();

        BufferBuilder buffer = spareBuffers.poll();
        if (buffer == null)
            buffer = new BufferBuilder(262144);

        buffer.discard();
        buffer.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
        int vertexCount = hits.writeOutlines(buffer, origin.getX(), origin.getY(), origin.getZ(), Configuration.general.mergeOutlines.get());
        BufferBuilder.RenderedBuffer vertices = buffer.end();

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

        if (outlines.isEmpty())
            return;

        Vec3 view = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        Matrix4f projection = event.getProjectionMatrix();

        // No GL_LINE_SMOOTH: anti-aliased lines made drawing about ten times slower with many outlines
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();

        // The vertices are relative to the origin, so this offset stays small and precise far from 0,0
        PoseStack matrix = new PoseStack();
        matrix.mulPoseMatrix(viewRotation);
        matrix.pushPose();
        matrix.translate(originX - view.x, originY - view.y, originZ - view.z);
        drawLines(outlines, matrix.last().pose(), projection, lineRadius());
        matrix.popPose();

        Target.drawHighlight(matrix, view, projection);

        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
    }

    /**
     * Uploads the built vertices into the VBO, on the render thread
     */
    private static void upload(Geometry geometry) {
        long start = System.nanoTime();

        if (geometry.buffer() == null) {
            outlines.clear();
            return;
        }

        originX = geometry.originX();
        originY = geometry.originY();
        originZ = geometry.originZ();
        outlines.upload(geometry.vertices(), geometry.vertexCount());

        recycle(geometry);

        if (PerfStats.enabled())
            PerfStats.recordUpload(System.nanoTime() - start);
    }

    /**
     * How many pixels the configured outline thickness adds on each side of a 1 pixel line
     */
    static int lineRadius() {
        return (int) Math.floor((Configuration.general.outlineThickness.get() - 1) / 2 + 0.5);
    }

    /**
     * Draws lines thickened by {@code radius} pixels on each side, on top of a pass one pixel wider that
     * darkens what's behind them, to keep them readable on any background.
     *
     * Wide lines don't exist in the core OpenGL profile Minecraft uses since 1.17, and its own thick line
     * shader needs more than twice the vertex data, so lines are thickened by drawing the same 1 pixel
     * lines again shifted by whole pixels on the screen.
     */
    static void drawLines(LineMesh mesh, Matrix4f modelView, Matrix4f projection, int radius) {
        if (Configuration.general.outlineShadow.get()) {
            RenderSystem.blendFunc(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            drawShifted(mesh, modelView, projection, radius + 1);
            RenderSystem.defaultBlendFunc();
        }

        drawShifted(mesh, modelView, projection, radius);
    }

    /**
     * Draws the mesh at every whole pixel offset within {@code radius} (a diamond, so lines of any direction
     * get about as thick)
     */
    private static void drawShifted(LineMesh mesh, Matrix4f modelView, Matrix4f projection, int radius) {
        Window window = Minecraft.getInstance().getWindow();
        float pixelX = 2f / window.getWidth(), pixelY = 2f / window.getHeight();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                if (Math.abs(dx) + Math.abs(dy) > radius)
                    continue;

                if (dx == 0 && dy == 0) {
                    mesh.draw(modelView, projection);
                    continue;
                }

                // Moves clip space x, y by whole pixels whatever the depth: x' = x + offset * w
                Matrix4f shifted = new Matrix4f().translation(dx * pixelX, dy * pixelY, 0).mul(projection);
                mesh.draw(modelView, shifted);
            }
        }
    }
}
