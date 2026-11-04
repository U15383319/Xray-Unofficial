package pro.mikey.xray.xray;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

/**
 * 1 pixel wide DEBUG_LINES POSITION_COLOR vertices kept on the GPU in a VBO, so drawing them is a single
 * call however many there are. Render thread only.
 */
final class LineMesh {
    private VertexBuffer vertexBuffer;
    private boolean empty = true;

    /**
     * @param vertices a finished buffer, released here
     * @param vertexCount how many vertices it holds
     */
    void upload(BufferBuilder.RenderedBuffer vertices, int vertexCount) {
        empty = vertexCount == 0;
        if (empty) {
            vertices.release();
            return;
        }

        if (vertexBuffer == null)
            vertexBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);

        // Since 1.19 a VBO has to be bound to upload into it or draw from it
        vertexBuffer.bind();
        vertexBuffer.upload(vertices);
        VertexBuffer.unbind();
    }

    void clear() {
        empty = true;
    }

    boolean isEmpty() {
        return empty;
    }

    void draw(Matrix4f modelView, Matrix4f projection) {
        if (empty)
            return;

        vertexBuffer.bind();
        vertexBuffer.drawWithShader(modelView, projection, GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
    }
}
