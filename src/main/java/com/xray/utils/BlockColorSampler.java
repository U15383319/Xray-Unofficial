package com.xray.utils;

import com.xray.XRay;
import com.xray.reference.block.BlockData;
import com.xray.xray.Controller;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Feeds {@link AutoColor} with what a block looks like: every texture on its model, with the block's tint
 * applied (grass, leaves, ...), and its map colour. Client thread only.
 */
public final class BlockColorSampler
{
    private BlockColorSampler() {}

    /**
     * Picks a colour for this block that differs from the colours of the other entries
     * @param ignore an entry whose colour shouldn't count, e.g. the one being edited. May be null.
     */
    public static OutlineColor pickFor( IBlockState state, BlockData ignore )
    {
        List<Integer> used = new ArrayList<>();
        for( BlockData entry : Controller.getBlockStore().getStore().values() )
            if( entry != ignore && entry.isDrawing() )
                used.add( entry.getColor().getRed() << 16 | entry.getColor().getGreen() << 8 | entry.getColor().getBlue() );

        int rgb = AutoColor.pick( samplePixels( state ), mapColor( state ), used );
        return new OutlineColor( (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF );
    }

    static int[] samplePixels( IBlockState state )
    {
        Minecraft mc = Minecraft.getMinecraft();
        List<int[]> parts = new ArrayList<>();

        try {
            IBakedModel model = mc.getBlockRendererDispatcher().getModelForState( state );
            Set<String> seen = new HashSet<>(); // each texture/tint once, however many faces use it

            List<BakedQuad> quads = new ArrayList<>( model.getQuads( state, null, 0 ) );
            for( EnumFacing side : EnumFacing.values() )
                quads.addAll( model.getQuads( state, side, 0 ) );

            for( BakedQuad quad : quads )
            {
                int tint = quad.hasTintIndex() ? tint( state, quad.getTintIndex() ) : -1;
                if( seen.add( quad.getSprite().getIconName() + "#" + tint ) )
                    addPixels( parts, quad.getSprite(), tint );
            }

            // Blocks drawn by a TileEntity renderer (chests, skulls...) have no quads
            if( parts.isEmpty() )
                addPixels( parts, model.getParticleTexture(), -1 );
        }
        catch( Exception e ) {
            XRay.logger.debug( "Couldn't sample the textures of {}", state, e );
        }

        int size = 0;
        for( int[] part : parts )
            size += part.length;

        int[] pixels = new int[size];
        int offset = 0;
        for( int[] part : parts ) {
            System.arraycopy( part, 0, pixels, offset, part.length );
            offset += part.length;
        }

        return pixels;
    }

    /**
     * The game's own one-colour summary of the block, as drawn on maps
     */
    private static int mapColor( IBlockState state )
    {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            BlockPos pos = mc.player != null ? mc.player.getPosition() : BlockPos.ORIGIN;
            MapColor color = state.getMapColor( mc.world, pos );
            return color == null || color == MapColor.AIR ? AutoColor.NO_MAP_COLOR : color.colorValue;
        }
        catch( Exception e ) {
            return AutoColor.NO_MAP_COLOR;
        }
    }

    private static int tint( IBlockState state, int tintIndex )
    {
        Minecraft mc = Minecraft.getMinecraft();
        try {
            BlockPos pos = mc.player != null ? mc.player.getPosition() : null;
            return mc.getBlockColors().colorMultiplier( state, mc.world, pos, tintIndex );
        }
        catch( Exception e ) {
            return -1;
        }
    }

    private static void addPixels( List<int[]> parts, TextureAtlasSprite sprite, int tint )
    {
        int[] pixels = readSprite( sprite );
        if( pixels == null )
            return;

        if( tint != -1 )
        {
            int tr = (tint >> 16) & 0xFF, tg = (tint >> 8) & 0xFF, tb = tint & 0xFF;
            for( int i = 0; i < pixels.length; i++ ) {
                int p = pixels[i];
                pixels[i] = (p & 0xFF000000)
                        | ((((p >> 16) & 0xFF) * tr / 255) << 16)
                        | ((((p >> 8) & 0xFF) * tg / 255) << 8)
                        | ((p & 0xFF) * tb / 255);
            }
        }

        parts.add( pixels );
    }

    /**
     * Reads the sprite's image from the resource packs (first frame of animated ones). The atlas copy
     * can't be relied on as vanilla drops the pixel data of most sprites after uploading them.
     */
    private static int[] readSprite( TextureAtlasSprite sprite )
    {
        ResourceLocation name = new ResourceLocation( sprite.getIconName() );
        if( "missingno".equals( name.getPath() ) )
            return null;

        ResourceLocation file = new ResourceLocation( name.getNamespace(), "textures/" + name.getPath() + ".png" );
        try( IResource resource = Minecraft.getMinecraft().getResourceManager().getResource( file ) )
        {
            BufferedImage image = TextureUtil.readBufferedImage( resource.getInputStream() );
            int width = image.getWidth(), height = Math.min( image.getHeight(), width );
            return image.getRGB( 0, 0, width, height, null, 0, width );
        }
        catch( Exception e ) {
            // Sprites with custom loaders have no plain png, use whatever the atlas still holds
            if( sprite.getFrameCount() > 0 && sprite.getFrameTextureData( 0 ).length > 0 )
                return sprite.getFrameTextureData( 0 )[0].clone();

            return null;
        }
    }
}
