package pro.mikey.xray.xray;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import net.minecraft.util.math.vector.Matrix4f;

/**
 * GL_LINES POSITION_COLOR vertices kept on the GPU in a VBO, so drawing them is a single call however many
 * there are. Render thread only.
 */
final class LineMesh
{
    private static final int GL_LINES = 1;

    private VertexBuffer vertexBuffer;
    private boolean empty = true;

    /**
     * @param buffer a finished buffer, it's reset afterwards
     * @param vertexCount how many vertices it holds
     */
    void upload( BufferBuilder buffer, int vertexCount )
    {
        empty = vertexCount == 0;

        if( vertexBuffer == null )
            vertexBuffer = new VertexBuffer( DefaultVertexFormats.POSITION_COLOR );

        vertexBuffer.upload( buffer );
    }

    void clear()
    {
        empty = true;
    }

    boolean isEmpty()
    {
        return empty;
    }

    void draw( Matrix4f matrix )
    {
        if( empty )
            return;

        vertexBuffer.bindBuffer();
        DefaultVertexFormats.POSITION_COLOR.setupBufferState( 0L );
        vertexBuffer.draw( matrix, GL_LINES );
        VertexBuffer.unbindBuffer();
        DefaultVertexFormats.POSITION_COLOR.clearBufferState();
    }
}
