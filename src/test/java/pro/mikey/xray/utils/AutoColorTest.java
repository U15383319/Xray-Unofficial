package pro.mikey.xray.utils;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutoColorTest
{
    private static int[] fill( int count, int argb )
    {
        int[] pixels = new int[count];
        Arrays.fill( pixels, argb );
        return pixels;
    }

    private static int[] concat( int[] a, int[] b )
    {
        int[] out = Arrays.copyOf( a, a.length + b.length );
        System.arraycopy( b, 0, out, a.length, b.length );
        return out;
    }

    private static int pick( int rgb )
    {
        return AutoColor.pick( fill( 256, 0xFF000000 | rgb ), Collections.emptyList() );
    }

    private static double hue( int rgb )
    {
        double[] lab = AutoColor.rgbToOklab( rgb );
        return (Math.toDegrees( Math.atan2( lab[2], lab[1] ) ) + 360) % 360;
    }

    private static double hueDifference( int rgb1, int rgb2 )
    {
        double d = Math.abs( hue( rgb1 ) - hue( rgb2 ) );
        return Math.min( d, 360 - d );
    }

    private static double lightness( int rgb )
    {
        return AutoColor.rgbToOklab( rgb )[0];
    }

    private static double chroma( int rgb )
    {
        double[] lab = AutoColor.rgbToOklab( rgb );
        return Math.hypot( lab[1], lab[2] );
    }

    private static double distance( int rgb1, int rgb2 )
    {
        return AutoColor.minDistance( AutoColor.rgbToOklab( rgb1 ), Collections.singletonList( AutoColor.rgbToOklab( rgb2 ) ) );
    }

    @Test
    void oklabRoundTrips()
    {
        for( int rgb : new int[]{ 0x000000, 0xFFFFFF, 0xFF0000, 0x00FF00, 0x0000FF, 0x7F7F7F, 0x123456, 0xC8A050 } )
            assertEquals( rgb, AutoColor.oklabToRgb( AutoColor.rgbToOklab( rgb ) ), Integer.toHexString( rgb ) );
    }

    @Test
    void whiteStaysWhite()
    {
        int picked = pick( 0xE9ECEC ); // white wool
        assertTrue( chroma( picked ) < 0.01, "no tint" );
        assertTrue( lightness( picked ) > 0.9, "still white" );
    }

    @Test
    void greyStaysGrey()
    {
        int picked = pick( 0x7D7D7D ); // stone
        assertTrue( chroma( picked ) < 0.01, "no tint" );
        assertTrue( lightness( picked ) > lightness( pick( 0x141519 ) ) && lightness( picked ) < lightness( pick( 0xE9ECEC ) ), "between black and white" );
    }

    @Test
    void blackBecomesAVisibleDarkGrey()
    {
        int picked = pick( 0x141519 ); // black wool
        assertTrue( chroma( picked ) < 0.01, "still neutral" );
        assertTrue( lightness( picked ) >= AutoColor.GREY_MIN_L, "visible" );
    }

    @Test
    void greysKeepTheirOrder()
    {
        // black, grey, light grey and white wool stay distinguishable
        int[] wools = { 0x141519, 0x3E4447, 0x8E8E86, 0xE9ECEC };
        for( int i = 1; i < wools.length; i++ )
            assertTrue( lightness( pick( wools[i] ) ) - lightness( pick( wools[i - 1] ) ) >= 0.05, Integer.toHexString( wools[i] ) );
    }

    @Test
    void brownStaysBrownNotOrange()
    {
        int planks = 0x9C7F4E; // oak planks
        int picked = pick( planks );
        assertTrue( hueDifference( picked, planks ) < 5 );
        assertEquals( chroma( planks ), chroma( picked ), 0.01, "saturation unchanged" );
        assertEquals( lightness( planks ), lightness( picked ), 0.01, "already bright enough" );
    }

    @Test
    void darkRedStaysRedNotPink()
    {
        int netherBrick = 0x4A1E24;
        int picked = pick( netherBrick );
        assertTrue( hueDifference( picked, netherBrick ) < 10, "same hue" );
        assertTrue( lightness( picked ) <= AutoColor.MIN_L + 0.01, "only lifted to medium brightness" );
        assertTrue( chroma( picked ) >= chroma( netherBrick ) - 0.01, "not washed out" );
    }

    @Test
    void brightColourIsUntouched()
    {
        int gold = 0xF5DA2A;
        assertTrue( distance( pick( gold ), gold ) < 0.01 );
    }

    @Test
    void colourfulDetailBeatsGreyBackground()
    {
        // Mostly grey with 12% saturated red details, like an ore
        int[] pixels = concat( fill( 225, 0xFF808080 ), fill( 31, 0xFFE02020 ) );
        int picked = AutoColor.pick( pixels, Collections.emptyList() );
        assertTrue( hueDifference( picked, 0xE02020 ) < 15, "picked the red detail" );
    }

    @Test
    void tinyDetailsAreIgnored()
    {
        // 2% red specks on a green block
        int[] pixels = concat( fill( 250, 0xFF30A030 ), fill( 6, 0xFFFF0000 ) );
        int picked = AutoColor.pick( pixels, Collections.emptyList() );
        assertTrue( hueDifference( picked, 0x30A030 ) < 15, "kept the main green" );
    }

    @Test
    void translucentPixelsAreIgnored()
    {
        int[] pixels = concat( fill( 200, 0x00FF0000 ), fill( 56, 0xFF2060E0 ) );
        int picked = AutoColor.pick( pixels, Collections.emptyList() );
        assertTrue( hueDifference( picked, 0x2060E0 ) < 15 );
    }

    @Test
    void nothingToSampleGivesTheFallback()
    {
        assertEquals( AutoColor.FALLBACK, AutoColor.pick( new int[0], Collections.emptyList() ) );
    }

    @Test
    void takenColourIsNudgedButStaysTheSameColour()
    {
        int natural = pick( 0x2060E0 );
        int picked = AutoColor.pick( fill( 256, 0xFF2060E0 ), Collections.singletonList( natural ) );
        assertTrue( distance( picked, natural ) >= AutoColor.MIN_DISTANCE, "moved away from the taken colour" );
        assertTrue( hueDifference( picked, natural ) <= 24, "still blue" );
    }

    @Test
    void takenWhiteBecomesLightGreyNotAColour()
    {
        int white = pick( 0xE9ECEC );
        int picked = AutoColor.pick( fill( 256, 0xFFDDDDDD ), Collections.singletonList( white ) );
        assertTrue( chroma( picked ) < 0.01, "still neutral" );
        assertTrue( distance( picked, white ) >= AutoColor.MIN_DISTANCE );
    }

    @Test
    void crowdedColoursKeepTheNaturalOne()
    {
        // Every nearby blue is taken, rather than turning purple or green it stays blue
        int natural = pick( 0x2060E0 );
        java.util.List<Integer> used = new java.util.ArrayList<>();
        for( int dl = -3; dl <= 3; dl++ )
            for( int dh = -3; dh <= 3; dh++ )
                used.add( AutoColor.oklabToRgb( AutoColor.toGamut( lightness( natural ) + dl * 0.04, chroma( natural ), hue( natural ) + dh * 8 ) ) );

        int picked = AutoColor.pick( fill( 256, 0xFF2060E0 ), used );
        assertTrue( hueDifference( picked, natural ) <= 24, "still blue" );
    }

    // --- with the block's map colour, modelled on the measured clusters of the vanilla textures

    private static int[] texture( int... shareAndColour )
    {
        int[] pixels = new int[0];
        for( int i = 0; i < shareAndColour.length; i += 2 )
            pixels = concat( pixels, fill( shareAndColour[i], 0xFF000000 | shareAndColour[i + 1] ) );
        return pixels;
    }

    @Test
    void oreSpotsWinOverTheStoneMapColour()
    {
        int[] diamondOre = texture( 48, 0x868686, 32, 0x747474, 14, 0xA2E6FB, 5, 0x686868 );
        assertTrue( hueDifference( AutoColor.pick( diamondOre, 0x707070, Collections.emptyList() ), 0xA2E6FB ) < 10 );

        int[] lapisOre = texture( 33, 0x727272, 25, 0x7F7F7F, 24, 0x1B48A5, 18, 0x8F8F8F );
        assertTrue( hueDifference( AutoColor.pick( lapisOre, 0x707070, Collections.emptyList() ), 0x1B48A5 ) < 10, "darker blue spots still count" );
    }

    @Test
    void lightSpotsOnAColouredBaseWin()
    {
        int quartz = AutoColor.pick( texture( 30, 0x632C2A, 26, 0x301413, 23, 0xA9746C, 21, 0xD4C2B5 ), 0x700200, Collections.emptyList() );
        assertTrue( lightness( quartz ) > 0.8, "the white quartz, not the netherrack" );
    }

    @Test
    void stripesAndLettersDontCountAsFeatures()
    {
        int tnt = AutoColor.pick( texture( 41, 0x913720, 27, 0xD54219, 23, 0xA6A6A6, 8, 0x000000 ), 0xFF0000, Collections.emptyList() );
        assertTrue( hueDifference( tnt, 0xFF0000 ) < 10 && chroma( tnt ) > 0.15, "TNT stays red" );
    }

    @Test
    void darkerShadingDoesntCountAsAFeature()
    {
        int seaLantern = AutoColor.pick( texture( 53, 0xDCE8E0, 25, 0x518579, 13, 0xB7D5CD, 9, 0x85B6AA ), 0xFFFCF5, Collections.emptyList() );
        assertTrue( lightness( seaLantern ) > 0.9, "sea lantern stays white" );
    }

    @Test
    void mapColourWinsWhenTheTextureIsMostlySomethingElse()
    {
        int grass = AutoColor.pick( texture( 49, 0x7B573C, 23, 0x4D642F, 14, 0x5D7A39, 14, 0xA19659 ), 0x7FB238, Collections.emptyList() );
        assertTrue( hueDifference( grass, 0x7FB238 ) < 10, "grass is green, not dirt brown" );
    }

    @Test
    void mapColourThatDoesntMatchTheTextureIsIgnored()
    {
        // e.g. a modded orange block that only got its material's default grey map colour
        int picked = AutoColor.pick( texture( 70, 0xE07020, 30, 0xA05010 ), 0xA7A7A7, Collections.emptyList() );
        assertTrue( hueDifference( picked, 0xE07020 ) < 10 );
    }

    @Test
    void isDeterministic()
    {
        int[] pixels = concat( fill( 200, 0xFF808080 ), fill( 56, 0xFF20A0E0 ) );
        List<Integer> used = Arrays.asList( 0x88CCFF, 0x00880A );
        assertEquals( AutoColor.pick( pixels, used ), AutoColor.pick( pixels, used ) );
    }
}
