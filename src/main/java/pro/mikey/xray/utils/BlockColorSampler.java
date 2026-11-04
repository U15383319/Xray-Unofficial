package pro.mikey.xray.utils;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.client.model.data.ModelData;
import pro.mikey.xray.XRay;
import pro.mikey.xray.xray.Controller;

import java.io.InputStream;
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
     * @return the colour as 0xRRGGBB
     */
    public static int pickFor( BlockState state, BlockData ignore )
    {
        List<Integer> used = new ArrayList<>();
        for( BlockData entry : Controller.getBlockStore().getStore().values() )
            if( entry != ignore && entry.isDrawing() )
                used.add( entry.getColor() & 0xFFFFFF );

        return AutoColor.pick( samplePixels( state ), mapColor( state ), used );
    }

    static int[] samplePixels( BlockState state )
    {
        Minecraft mc = Minecraft.getInstance();
        List<int[]> parts = new ArrayList<>();

        try {
            BakedModel model = mc.getBlockRenderer().getBlockModel( state );
            Set<String> seen = new HashSet<>(); // each texture/tint once, however many faces use it

            // A null render type gives the quads of every layer
            RandomSource random = RandomSource.create( 42 );
            List<BakedQuad> quads = new ArrayList<>( model.getQuads( state, null, random, ModelData.EMPTY, null ) );
            for( Direction side : Direction.values() ) {
                random.setSeed( 42 );
                quads.addAll( model.getQuads( state, side, random, ModelData.EMPTY, null ) );
            }

            for( BakedQuad quad : quads )
            {
                int tint = quad.isTinted() ? tint( state, quad.getTintIndex() ) : -1;
                if( seen.add( quad.getSprite().contents().name() + "#" + tint ) )
                    addPixels( parts, quad.getSprite(), tint );
            }

            // Blocks drawn by a BlockEntity renderer (chests, skulls...) have no quads
            if( parts.isEmpty() )
                addPixels( parts, model.getParticleIcon( ModelData.EMPTY ), -1 );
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
    private static int mapColor( BlockState state )
    {
        try {
            Minecraft mc = Minecraft.getInstance();
            BlockPos pos = mc.player != null ? mc.player.blockPosition() : BlockPos.ZERO;
            MapColor color = state.getMapColor( mc.level, pos );
            return color == null || color == MapColor.NONE ? AutoColor.NO_MAP_COLOR : color.col;
        }
        catch( Exception e ) {
            return AutoColor.NO_MAP_COLOR;
        }
    }

    private static int tint( BlockState state, int tintIndex )
    {
        Minecraft mc = Minecraft.getInstance();
        try {
            BlockPos pos = mc.player != null ? mc.player.blockPosition() : null;
            return mc.getBlockColors().getColor( state, mc.level, pos, tintIndex );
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
     * Reads the sprite's image from the resource packs (first frame of animated ones) as ARGB, or what the
     * atlas holds for sprites without a plain png
     */
    private static int[] readSprite( TextureAtlasSprite sprite )
    {
        ResourceLocation name = sprite.contents().name();
        if( "missingno".equals( name.getPath() ) )
            return null;

        ResourceLocation file = new ResourceLocation( name.getNamespace(), "textures/" + name.getPath() + ".png" );
        try( InputStream in = Minecraft.getInstance().getResourceManager().open( file );
             NativeImage image = NativeImage.read( in ) )
        {
            int width = image.getWidth(), height = Math.min( image.getHeight(), width );
            int[] pixels = new int[width * height];
            for( int y = 0; y < height; y++ )
                for( int x = 0; x < width; x++ )
                    pixels[y * width + x] = toArgb( image.getPixelRGBA( x, y ) );

            return pixels;
        }
        catch( Exception e ) {
            try {
                int width = sprite.contents().width(), height = sprite.contents().height();
                int[] pixels = new int[width * height];
                for( int y = 0; y < height; y++ )
                    for( int x = 0; x < width; x++ )
                        pixels[y * width + x] = toArgb( sprite.getPixelRGBA( 0, x, y ) );

                return pixels;
            }
            catch( Exception ignored ) {
                return null;
            }
        }
    }

    /**
     * NativeImage pixels are ABGR
     */
    private static int toArgb( int abgr )
    {
        return (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >> 16) & 0xFF);
    }
}
