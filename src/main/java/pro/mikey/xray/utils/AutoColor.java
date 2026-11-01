package pro.mikey.xray.utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Picks an outline colour for a block, without knowing anything about the block, aiming for the colour
 * people would name for it: white wool white, grass green, diamond ore cyan, TNT red.
 *
 * 1. The block's texture pixels are grouped into a few colours (k-means in OKLab).
 * 2. If one of them is a distinct feature on top of the block's base colour, like the spots of an ore, it
 *    wins: it covers a modest part of the texture and is clearly more colourful than the block's map
 *    colour (without being much darker), or much lighter than it.
 * 3. Otherwise the block's map colour is used, which is the game's own one-colour summary of the block,
 *    as long as it actually matches the texture. If it doesn't (a modded block may just keep its
 *    material's default) the most colourful sizeable texture colour is used instead.
 * 4. The colour is kept as it is, except that dark colours are lifted to a medium brightness so they show
 *    in caves; white, greys and black are lifted proportionally so they stay apart from each other.
 * 5. If it's too close to a colour already in use it's nudged a little (lightness, then a few degrees of
 *    hue) so it still reads as the same colour. If no small nudge helps the natural colour is kept anyway,
 *    the icons and the legend tell the blocks apart.
 *
 * Pure maths, no Minecraft classes, so it can be unit tested.
 */
public final class AutoColor
{
    // Darker coloured lines vanish in caves; lighter ones are fine thanks to the dark edge around them
    static final double MIN_L = 0.55, MAX_L = 0.97;
    // White, greys and black are mapped onto this lightness range so their order is kept
    static final double GREY_MIN_L = 0.50, GREY_MAX_L = 0.97;
    // Below this chroma a colour is white, grey or black
    static final double ACHROMATIC = 0.03;
    // OKLab distance under which two outline colours are hard to tell apart
    static final double MIN_DISTANCE = 0.08;
    // Clusters smaller than this share of the pixels are noise
    static final double MIN_SHARE = 0.06;
    // A feature colour covers part of the block, not most of it
    static final double MAX_FEATURE_SHARE = 0.35;
    // How much more colourful, or lighter, than the map colour a feature has to be
    static final double FEATURE_CHROMA = 0.04, FEATURE_MAX_DARKER = 0.15, FEATURE_LIGHTER = 0.30;
    // The map colour describes the block if some sizeable texture colour is this close to it
    static final double MAP_MATCH = 0.15;
    // Used when there's nothing to sample at all
    static final int FALLBACK = 0xC8C8C8;
    public static final int NO_MAP_COLOR = -1;

    // Small changes that keep a colour recognisable, tried from the smallest
    private static final double[] LIGHTNESS_NUDGES = { 0, 0.08, -0.08, 0.16, -0.16 };
    private static final double[] HUE_NUDGES = { 0, 12, -12, 24, -24 };

    private static final int CLUSTERS = 4;
    private static final int ITERATIONS = 10;

    private AutoColor() {}

    /**
     * @param argbPixels texture pixels as 0xAARRGGBB, translucent ones are ignored. May be empty.
     * @param mapRgb     the block's map colour as 0xRRGGBB, or {@link #NO_MAP_COLOR}
     * @param usedRgb    colours (0xRRGGBB) already used by other entries
     * @return the picked colour as 0xRRGGBB
     */
    public static int pick( int[] argbPixels, int mapRgb, Collection<Integer> usedRgb )
    {
        double[] natural = naturalColor( clusters( argbPixels ), mapRgb == NO_MAP_COLOR ? null : rgbToOklab( mapRgb ) );
        if( natural == null )
            return FALLBACK;

        List<double[]> used = new ArrayList<>();
        for( int rgb : usedRgb )
            used.add( rgbToOklab( rgb ) );

        double chroma = Math.hypot( natural[1], natural[2] );
        double hue = Math.toDegrees( Math.atan2( natural[2], natural[1] ) );
        boolean grey = chroma < ACHROMATIC;
        double l;
        if( grey ) {
            chroma = 0; // white, grey and black stay neutral instead of keeping a faint tint
            l = GREY_MIN_L + (GREY_MAX_L - GREY_MIN_L) * clamp( natural[0], 0, 1 );
        }
        else
            l = clamp( natural[0], MIN_L, MAX_L );

        double[] best = null;
        double bestCost = Double.MAX_VALUE;
        for( double dl : LIGHTNESS_NUDGES )
        {
            for( double dh : grey ? new double[]{ 0 } : HUE_NUDGES )
            {
                double nudgedL = clamp( l + dl, Math.min( MIN_L, GREY_MIN_L ), MAX_L );
                if( dl != 0 && nudgedL == l )
                    continue; // clamped back to the original, not a real nudge

                double[] candidate = toGamut( nudgedL, chroma, hue + dh );
                if( minDistance( candidate, used ) < MIN_DISTANCE )
                    continue;

                double cost = Math.abs( dl ) / 0.08 + Math.abs( dh ) / 12;
                if( cost < bestCost ) {
                    bestCost = cost;
                    best = candidate;
                }
            }
        }

        return oklabToRgb( best != null ? best : toGamut( l, chroma, hue ) );
    }

    public static int pick( int[] argbPixels, Collection<Integer> usedRgb )
    {
        return pick( argbPixels, NO_MAP_COLOR, usedRgb );
    }

    /**
     * Steps 2 and 3 of the class description
     * @return the colour people would name for the block, in OKLab, or null if there's nothing to go on
     */
    static double[] naturalColor( List<double[]> clusters, double[] map )
    {
        if( map == null )
            return salientColor( clusters );
        if( clusters.isEmpty() )
            return map;

        double mapChroma = Math.hypot( map[1], map[2] );
        double[] feature = null;
        double featureScore = 0, closest = Double.MAX_VALUE;
        for( double[] cluster : clusters )
        {
            if( cluster[3] < MIN_SHARE )
                continue;

            double distance = Math.sqrt( distanceSq( cluster, map ) );
            closest = Math.min( closest, distance );

            if( cluster[3] > MAX_FEATURE_SHARE )
                continue;

            boolean moreColourful = Math.hypot( cluster[1], cluster[2] ) - mapChroma >= FEATURE_CHROMA && cluster[0] >= map[0] - FEATURE_MAX_DARKER;
            boolean muchLighter = cluster[0] - map[0] >= FEATURE_LIGHTER;
            if( !moreColourful && !muchLighter )
                continue;

            double score = Math.sqrt( cluster[3] ) * distance;
            if( score > featureScore ) {
                featureScore = score;
                feature = cluster;
            }
        }

        if( feature != null )
            return feature;

        return closest <= MAP_MATCH ? map : salientColor( clusters );
    }

    /**
     * @return the OKLab colour of the most salient cluster, or null if there are no opaque pixels
     */
    static double[] salientColor( List<double[]> clusters )
    {
        double[] best = null;
        double bestScore = -1;
        for( double[] cluster : clusters )
        {
            if( cluster[3] < MIN_SHARE )
                continue;

            double score = Math.sqrt( cluster[3] ) * (Math.hypot( cluster[1], cluster[2] ) + 0.02);
            if( score > bestScore ) {
                bestScore = score;
                best = cluster;
            }
        }

        return best;
    }

    /**
     * Groups the opaque pixels into a few colours (k-means in OKLab)
     * @return clusters as { L, a, b, share of the pixels }, biggest first
     */
    static List<double[]> clusters( int[] argbPixels )
    {
        List<double[]> pixels = new ArrayList<>();
        for( int argb : argbPixels )
            if( (argb >>> 24) >= 128 )
                pixels.add( rgbToOklab( argb & 0xFFFFFF ) );

        List<double[]> clusters = new ArrayList<>();
        if( pixels.isEmpty() )
            return clusters;

        // Deterministic start: cluster centres at lightness quantiles
        pixels.sort( ( p1, p2 ) -> Double.compare( p1[0], p2[0] ) );
        int k = Math.min( CLUSTERS, pixels.size() );
        double[][] centres = new double[k][];
        for( int i = 0; i < k; i++ )
            centres[i] = pixels.get( (int) ((i + 0.5) * pixels.size() / k) ).clone();

        int[] assignment = new int[pixels.size()];
        int[] counts = new int[k];
        for( int iteration = 0; iteration < ITERATIONS; iteration++ )
        {
            for( int p = 0; p < pixels.size(); p++ )
            {
                double nearest = Double.MAX_VALUE;
                for( int c = 0; c < k; c++ ) {
                    double d = distanceSq( pixels.get( p ), centres[c] );
                    if( d < nearest ) {
                        nearest = d;
                        assignment[p] = c;
                    }
                }
            }

            double[][] sums = new double[k][3];
            Arrays.fill( counts, 0 );
            for( int p = 0; p < pixels.size(); p++ ) {
                double[] pixel = pixels.get( p );
                double[] sum = sums[assignment[p]];
                sum[0] += pixel[0];
                sum[1] += pixel[1];
                sum[2] += pixel[2];
                counts[assignment[p]]++;
            }
            for( int c = 0; c < k; c++ )
                if( counts[c] > 0 )
                    centres[c] = new double[]{ sums[c][0] / counts[c], sums[c][1] / counts[c], sums[c][2] / counts[c] };
        }

        for( int c = 0; c < k; c++ )
            if( counts[c] > 0 )
                clusters.add( new double[]{ centres[c][0], centres[c][1], centres[c][2], counts[c] / (double) pixels.size() } );

        clusters.sort( ( c1, c2 ) -> Double.compare( c2[3], c1[3] ) );
        return clusters;
    }

    /**
     * Builds an OKLab colour from lightness, chroma and hue, lowering the chroma until it fits in sRGB
     */
    static double[] toGamut( double l, double chroma, double hueDegrees )
    {
        double h = Math.toRadians( hueDegrees );
        for( double c = chroma; c > 0; c -= 0.005 )
        {
            double[] lab = { l, c * Math.cos( h ), c * Math.sin( h ) };
            if( inGamut( lab ) )
                return lab;
        }

        return new double[]{ l, 0, 0 };
    }

    static double minDistance( double[] lab, List<double[]> others )
    {
        double min = Double.MAX_VALUE;
        for( double[] other : others )
            min = Math.min( min, Math.sqrt( distanceSq( lab, other ) ) );

        return min;
    }

    private static double distanceSq( double[] a, double[] b )
    {
        double dl = a[0] - b[0], da = a[1] - b[1], db = a[2] - b[2];
        return dl * dl + da * da + db * db;
    }

    private static double clamp( double v, double min, double max )
    {
        return v < min ? min : v > max ? max : v;
    }

    // --- OKLab, see https://bottosson.github.io/posts/oklab/

    static double[] rgbToOklab( int rgb )
    {
        double r = toLinear( (rgb >> 16) & 0xFF ), g = toLinear( (rgb >> 8) & 0xFF ), b = toLinear( rgb & 0xFF );

        double l = Math.cbrt( 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b );
        double m = Math.cbrt( 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b );
        double s = Math.cbrt( 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b );

        return new double[]{
                0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        };
    }

    static int oklabToRgb( double[] lab )
    {
        double[] linear = oklabToLinear( lab );
        return toSrgb( linear[0] ) << 16 | toSrgb( linear[1] ) << 8 | toSrgb( linear[2] );
    }

    private static boolean inGamut( double[] lab )
    {
        for( double v : oklabToLinear( lab ) )
            if( v < -1e-4 || v > 1 + 1e-4 )
                return false;

        return true;
    }

    private static double[] oklabToLinear( double[] lab )
    {
        double l = lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2];
        double m = lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2];
        double s = lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2];
        l = l * l * l;
        m = m * m * m;
        s = s * s * s;

        return new double[]{
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        };
    }

    private static double toLinear( int channel )
    {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow( (c + 0.055) / 1.055, 2.4 );
    }

    private static int toSrgb( double linear )
    {
        double c = linear <= 0.0031308 ? linear * 12.92 : 1.055 * Math.pow( linear, 1 / 2.4 ) - 0.055;
        return (int) Math.round( clamp( c, 0, 1 ) * 255 );
    }
}
