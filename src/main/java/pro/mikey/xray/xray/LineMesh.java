package pro.mikey.xray.xray;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.math.Matrix4f;
import net.minecraft.client.renderer.GameRenderer;

/**
 * 1 pixel wide DEBUG_LINES POSITION_COLOR vertices kept on the GPU in a VBO, so drawing them is a single
 * call however many there are. Render thread only.
 */
final class LineMesh {
    private VertexBuffer vertexBuffer;
    private boolean empty = true;

    /**
     * @param buffer a finished buffer
     * @param vertexCount how many vertices it holds
     */
    void upload(BufferBuilder buffer, int vertexCount) {
        empty = vertexCount == 0;

        if (vertexBuffer == null)
            vertexBuffer = new VertexBuffer();

        vertexBuffer.upload(buffer);
    }

    void clear() {
        empty = true;
    }

    boolean isEmpty() {
        return empty;
    }

    void draw(Matrix4f modelView, Matrix4f projection) {
        if (!empty)
            vertexBuffer.drawWithShader(modelView, projection, GameRenderer.getPositionColorShader());
    }
}
