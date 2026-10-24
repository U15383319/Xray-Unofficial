package com.xray.utils;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CubeOutlineTest
{
    /**
     * @return every emitted unit edge, failing if one is emitted twice
     */
    private static Set<List<Integer>> outline( int[]... cubes )
    {
        LongIntMap cells = new LongIntMap( cubes.length );
        for( int i = 0; i < cubes.length; i++ )
            cells.put( LongIntMap.pack( cubes[i][0], cubes[i][1], cubes[i][2] ), i );

        Set<List<Integer>> edges = new HashSet<>();
        for( int[] cube : cubes )
            CubeOutline.edges( cube[0], cube[1], cube[2], ( x, y, z ) -> cells.get( LongIntMap.pack( x, y, z ) ) >= 0,
                    ( x1, y1, z1, x2, y2, z2 ) -> assertTrue( edges.add( Arrays.asList( x1, y1, z1, x2, y2, z2 ) ), "edge emitted twice" ) );

        return edges;
    }

    @Test
    void singleCubeHasTwelveEdges()
    {
        assertEquals( 12, outline( new int[]{ 0, 0, 0 } ).size() );
    }

    @Test
    void twoAdjacentCubesShowOnlyTheirOuterBox()
    {
        // a 2x1x1 box: 4 edges of length 2 + 8 of length 1, and nothing where the cubes touch
        Set<List<Integer>> edges = outline( new int[]{ 0, 0, 0 }, new int[]{ 1, 0, 0 } );
        assertEquals( 16, edges.size() );
        assertFalse( edges.contains( Arrays.asList( 1, 0, 0, 1, 1, 0 ) ), "no edge on the shared face" );
    }

    @Test
    void flatSquareHasNoInnerLines()
    {
        assertEquals( 20, outline( new int[]{ 0, 0, 0 }, new int[]{ 1, 0, 0 }, new int[]{ 0, 0, 1 }, new int[]{ 1, 0, 1 } ).size() );
    }

    @Test
    void solidCubeOfCubesIsOneBigBox()
    {
        int[][] cubes = new int[27][];
        int i = 0;
        for( int x = 0; x < 3; x++ )
            for( int y = 0; y < 3; y++ )
                for( int z = 0; z < 3; z++ )
                    cubes[i++] = new int[]{ x, y, z };

        assertEquals( 12 * 3, outline( cubes ).size() );
    }

    @Test
    void diagonalCubesShareOneEdge()
    {
        Set<List<Integer>> edges = outline( new int[]{ 0, 0, 0 }, new int[]{ 1, 1, 0 } );
        assertEquals( 23, edges.size() );
        assertTrue( edges.contains( Arrays.asList( 1, 1, 0, 1, 1, 1 ) ) );
    }

    @Test
    void concaveCornerIsKept()
    {
        // L shape: the inner corner edge along Y is a real edge
        Set<List<Integer>> edges = outline( new int[]{ 0, 0, 0 }, new int[]{ 1, 0, 0 }, new int[]{ 0, 0, 1 } );
        assertTrue( edges.contains( Arrays.asList( 1, 0, 1, 1, 1, 1 ) ) );
        assertFalse( edges.contains( Arrays.asList( 1, 0, 0, 1, 1, 0 ) ), "flat side edge" );
    }

    @Test
    void outerEdgeRule()
    {
        assertTrue( CubeOutline.isOuterEdge( false, false, false ) );  // convex
        assertFalse( CubeOutline.isOuterEdge( true, false, false ) );  // flat
        assertFalse( CubeOutline.isOuterEdge( false, true, false ) );  // flat
        assertTrue( CubeOutline.isOuterEdge( false, false, true ) );   // diagonal
        assertTrue( CubeOutline.isOuterEdge( true, true, false ) );    // concave
        assertTrue( CubeOutline.isOuterEdge( true, false, true ) );    // concave
        assertFalse( CubeOutline.isOuterEdge( true, true, true ) );    // inside
    }

    @Test
    void mapHandlesNegativeCoordinatesAndGrowth()
    {
        LongIntMap map = new LongIntMap( 2 );
        for( int i = 0; i < 1000; i++ )
            map.put( LongIntMap.pack( -i * 7, i % 256, i * 13 - 5000 ), i );

        assertEquals( 1000, map.size() );
        for( int i = 0; i < 1000; i++ )
            assertEquals( i, map.get( LongIntMap.pack( -i * 7, i % 256, i * 13 - 5000 ) ) );
        assertEquals( -1, map.get( LongIntMap.pack( 1, 1, 1 ) ) );
        assertNotEquals( LongIntMap.pack( 0, -1, 0 ), LongIntMap.pack( 0, 255, 0 ), "y below 0 doesn't alias" );
    }
}
