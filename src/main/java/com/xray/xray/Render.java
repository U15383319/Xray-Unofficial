package com.xray.xray;

import com.xray.Configuration;
import com.xray.reference.block.BlockInfo;
import com.xray.utils.Utils;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Render
{
    public static List<BlockInfo> ores = Collections.synchronizedList( new ArrayList<>() ); // this is accessed by threads

    private static final int GL_FRONT_AND_BACK = 1032;
    private static final int GL_LINE = 6913;
    private static final int GL_FILL = 6914;
    private static final int GL_LINES = 1;

    // World camera captured during RenderWorldLastEvent, replayed once OptiFine's shader composite is done
    private static final FloatBuffer deferredProjection = BufferUtils.createFloatBuffer( 16 );
    private static final FloatBuffer deferredModelView = BufferUtils.createFloatBuffer( 16 );
    private static boolean hasDeferred = false;
    private static float deferredX, deferredY, deferredZ;

    /**
     * With an OptiFine shader pack active, anything drawn in RenderWorldLastEvent lands in the shader's
     * gbuffers and is wiped by the final composite. So we only remember the world camera here and do the
     * actual drawing in {@link #drawDeferredOres()}, after OptiFine has switched back to the fixed pipeline.
     */
    public static void deferOres( float playerX, float playerY, float playerZ )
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

	public static void drawOres( float playerX, float playerY, float playerZ )
	{
        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();
        Profile.BLOCKS.apply(); // Sets GL state for block drawing

        buffer.setTranslation( -playerX, -playerY, -playerZ );

        ores.forEach( b -> {
            buffer.begin( GL_LINES, DefaultVertexFormats.POSITION_COLOR );
            Utils.renderBlockBounding( buffer, b, (int) b.alpha );
            tessellator.draw();
        } );

        buffer.setTranslation( 0, 0, 0 );

        Profile.BLOCKS.clean();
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
