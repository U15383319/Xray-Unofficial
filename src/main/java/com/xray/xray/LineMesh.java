package com.xray.xray;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.WorldVertexBufferUploader;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexBuffer;
import org.lwjgl.opengl.GL11;

/**
 * GL_LINES POSITION_COLOR vertices kept on the GPU, so drawing them is a single call however many there are.
 * Uses a VBO, or a display list (much slower to build) where VBOs aren't supported. Render thread only.
 */
final class LineMesh
{
    private static final WorldVertexBufferUploader UPLOADER = new WorldVertexBufferUploader();

    private VertexBuffer vertexBuffer;
    private int displayList = -1;
    private boolean empty = true;

    /**
     * @param buffer a finished buffer, it's reset afterwards
     */
    void upload( BufferBuilder buffer )
    {
        empty = buffer.getVertexCount() == 0;

        if( OpenGlHelper.vboSupported )
        {
            if( vertexBuffer == null )
                vertexBuffer = new VertexBuffer( DefaultVertexFormats.POSITION_COLOR );

            vertexBuffer.bufferData( buffer.getByteBuffer() );
            buffer.reset();
        }
        else
        {
            if( displayList < 0 )
                displayList = GLAllocation.generateDisplayLists( 1 );

            GlStateManager.glNewList( displayList, GL11.GL_COMPILE );
            UPLOADER.draw( buffer ); // also resets the buffer, an empty one draws nothing
            GlStateManager.glEndList();
        }
    }

    void clear()
    {
        empty = true;
    }

    boolean isEmpty()
    {
        return empty;
    }

    void draw()
    {
        if( empty )
            return;

        if( vertexBuffer == null ) {
            GlStateManager.callList( displayList );
            return;
        }

        int stride = DefaultVertexFormats.POSITION_COLOR.getSize(); // 3 floats + 4 bytes

        vertexBuffer.bindBuffer();
        GlStateManager.glVertexPointer( 3, GL11.GL_FLOAT, stride, 0 );
        GlStateManager.glColorPointer( 4, GL11.GL_UNSIGNED_BYTE, stride, 12 );
        GlStateManager.glEnableClientState( GL11.GL_VERTEX_ARRAY );
        GlStateManager.glEnableClientState( GL11.GL_COLOR_ARRAY );

        vertexBuffer.drawArrays( GL11.GL_LINES );

        vertexBuffer.unbindBuffer();
        GlStateManager.glDisableClientState( GL11.GL_VERTEX_ARRAY );
        GlStateManager.glDisableClientState( GL11.GL_COLOR_ARRAY );
        GlStateManager.resetColor(); // the color array leaves the current color undefined
    }
}
