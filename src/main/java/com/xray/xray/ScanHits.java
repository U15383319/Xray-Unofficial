package com.xray.xray;

import com.xray.reference.block.BlockData;
import com.xray.utils.CubeOutline;
import com.xray.utils.LongIntMap;
import com.xray.utils.OutlineColor;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.util.math.AxisAlignedBB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Every tracked block found by one scan, indexed by position so neighbours can be looked up.
 * Built and used on the scan thread.
 */
final class ScanHits
{
    private int size = 0;
    private int[] xs, ys, zs, alphas;
    private BlockData[] entries;
    private AxisAlignedBB[] boxes;
    private final LongIntMap index;

    ScanHits( int expected )
    {
        int capacity = Math.max( 16, expected );
        xs = new int[capacity];
        ys = new int[capacity];
        zs = new int[capacity];
        alphas = new int[capacity];
        entries = new BlockData[capacity];
        boxes = new AxisAlignedBB[capacity];
        index = new LongIntMap( capacity );
    }

    void add( int x, int y, int z, BlockData entry, AxisAlignedBB box, int alpha )
    {
        if( size == xs.length )
        {
            int capacity = size * 2;
            xs = Arrays.copyOf( xs, capacity );
            ys = Arrays.copyOf( ys, capacity );
            zs = Arrays.copyOf( zs, capacity );
            alphas = Arrays.copyOf( alphas, capacity );
            entries = Arrays.copyOf( entries, capacity );
            boxes = Arrays.copyOf( boxes, capacity );
        }

        xs[size] = x;
        ys[size] = y;
        zs[size] = z;
        alphas[size] = alpha;
        entries[size] = entry;
        boxes[size] = box;
        index.put( LongIntMap.pack( x, y, z ), size );
        size++;
    }

    int size()
    {
        return size;
    }

    private int indexOf( int x, int y, int z )
    {
        return index.get( LongIntMap.pack( x, y, z ) );
    }

    /**
     * Full cubes of the same entry are drawn as one merged shape, anything else keeps its own box
     */
    private boolean mergesWith( int x, int y, int z, BlockData entry )
    {
        int j = indexOf( x, y, z );
        return j >= 0 && entries[j] == entry && boxes[j] == Block.FULL_BLOCK_AABB;
    }

    /**
     * Writes GL_LINES POSITION_COLOR vertices for every block, relative to the origin
     * @param merge draw adjacent full cubes of the same entry as one shape
     */
    void writeOutlines( BufferBuilder buffer, int originX, int originY, int originZ, boolean merge )
    {
        for( int i = 0; i < size; i++ )
        {
            BlockData entry = entries[i];
            OutlineColor color = entry.getColor();
            int r = color.getRed(), g = color.getGreen(), b = color.getBlue(), a = alphas[i];
            int x = xs[i] - originX, y = ys[i] - originY, z = zs[i] - originZ;

            AxisAlignedBB box = boxes[i];
            if( merge && box == Block.FULL_BLOCK_AABB )
            {
                CubeOutline.edges( xs[i], ys[i], zs[i], ( nx, ny, nz ) -> mergesWith( nx, ny, nz, entry ),
                        ( x1, y1, z1, x2, y2, z2 ) -> {
                            buffer.pos( x1 - originX, y1 - originY, z1 - originZ ).color( r, g, b, a ).endVertex();
                            buffer.pos( x2 - originX, y2 - originY, z2 - originZ ).color( r, g, b, a ).endVertex();
                        } );
            }
            else
                boxEdges( buffer, x + box.minX, y + box.minY, z + box.minZ, x + box.maxX, y + box.maxY, z + box.maxZ, r, g, b, a );
        }
    }

    private static void boxEdges( BufferBuilder buffer, double x1, double y1, double z1, double x2, double y2, double z2, int r, int g, int b, int a )
    {
        // 4 edges along X, 4 along Y, 4 along Z
        for( int i = 0; i < 4; i++ )
        {
            double y = (i & 1) == 0 ? y1 : y2, z = (i & 2) == 0 ? z1 : z2;
            buffer.pos( x1, y, z ).color( r, g, b, a ).endVertex();
            buffer.pos( x2, y, z ).color( r, g, b, a ).endVertex();
        }
        for( int i = 0; i < 4; i++ )
        {
            double x = (i & 1) == 0 ? x1 : x2, z = (i & 2) == 0 ? z1 : z2;
            buffer.pos( x, y1, z ).color( r, g, b, a ).endVertex();
            buffer.pos( x, y2, z ).color( r, g, b, a ).endVertex();
        }
        for( int i = 0; i < 4; i++ )
        {
            double x = (i & 1) == 0 ? x1 : x2, y = (i & 2) == 0 ? y1 : y2;
            buffer.pos( x, y, z1 ).color( r, g, b, a ).endVertex();
            buffer.pos( x, y, z2 ).color( r, g, b, a ).endVertex();
        }
    }

    /**
     * A set of touching blocks of the same entry, e.g. a vein, a wall or a single chest
     */
    static final class Group
    {
        final BlockData entry;
        final int count;
        // The member blocks and their shapes
        final int[] xs, ys, zs;
        final AxisAlignedBB[] boxes;
        // Bounding box of the whole group in world coordinates, max is exclusive
        final int minX, minY, minZ, maxX, maxY, maxZ;
        // Centre and half diagonal of that box, for a quick test against the line of sight
        final double centerX, centerY, centerZ, radius;
        final double distanceSq; // from the player to the group's closest block

        Group( BlockData entry, int[] xs, int[] ys, int[] zs, AxisAlignedBB[] boxes, double distanceSq )
        {
            this.entry = entry;
            this.count = xs.length;
            this.xs = xs;
            this.ys = ys;
            this.zs = zs;
            this.boxes = boxes;
            this.distanceSq = distanceSq;

            int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE;
            int x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
            for( int i = 0; i < count; i++ ) {
                x1 = Math.min( x1, xs[i] );
                y1 = Math.min( y1, ys[i] );
                z1 = Math.min( z1, zs[i] );
                x2 = Math.max( x2, xs[i] + 1 );
                y2 = Math.max( y2, ys[i] + 1 );
                z2 = Math.max( z2, zs[i] + 1 );
            }
            minX = x1;
            minY = y1;
            minZ = z1;
            maxX = x2;
            maxY = y2;
            maxZ = z2;

            centerX = (x1 + x2) / 2.0;
            centerY = (y1 + y2) / 2.0;
            centerZ = (z1 + z2) / 2.0;
            radius = Math.sqrt( (double) (x2 - x1) * (x2 - x1) + (double) (y2 - y1) * (y2 - y1) + (double) (z2 - z1) * (z2 - z1) ) / 2;
        }

        boolean contains( int x, int y, int z )
        {
            if( x < minX || x >= maxX || y < minY || y >= maxY || z < minZ || z >= maxZ )
                return false;

            for( int i = 0; i < count; i++ )
                if( xs[i] == x && ys[i] == y && zs[i] == z )
                    return true;

            return false;
        }
    }

    /**
     * Joins face-touching blocks of the same entry
     * @return every group, closest first
     */
    List<Group> groups( double playerX, double playerY, double playerZ )
    {
        int[] parent = new int[size];
        for( int i = 0; i < size; i++ )
            parent[i] = i;

        for( int i = 0; i < size; i++ )
        {
            link( parent, i, indexOf( xs[i] + 1, ys[i], zs[i] ) );
            link( parent, i, indexOf( xs[i], ys[i] + 1, zs[i] ) );
            link( parent, i, indexOf( xs[i], ys[i], zs[i] + 1 ) );
        }

        int[] roots = new int[size], count = new int[size];
        for( int i = 0; i < size; i++ ) {
            roots[i] = find( parent, i );
            count[roots[i]]++;
        }

        // Copy every block into its group's member arrays
        int[][] gx = new int[size][], gy = new int[size][], gz = new int[size][];
        AxisAlignedBB[][] gb = new AxisAlignedBB[size][];
        int[] filled = new int[size];
        double[] nearest = new double[size];
        Arrays.fill( nearest, Double.MAX_VALUE );
        for( int i = 0; i < size; i++ )
        {
            int root = roots[i];
            if( gx[root] == null ) {
                gx[root] = new int[count[root]];
                gy[root] = new int[count[root]];
                gz[root] = new int[count[root]];
                gb[root] = new AxisAlignedBB[count[root]];
            }

            int k = filled[root]++;
            gx[root][k] = xs[i];
            gy[root][k] = ys[i];
            gz[root][k] = zs[i];
            gb[root][k] = boxes[i];

            double dx = xs[i] + 0.5 - playerX, dy = ys[i] + 0.5 - playerY, dz = zs[i] + 0.5 - playerZ;
            nearest[root] = Math.min( nearest[root], dx * dx + dy * dy + dz * dz );
        }

        List<Group> groups = new ArrayList<>();
        for( int i = 0; i < size; i++ )
            if( count[i] > 0 )
                groups.add( new Group( entries[i], gx[i], gy[i], gz[i], gb[i], nearest[i] ) );

        groups.sort( ( g1, g2 ) -> Double.compare( g1.distanceSq, g2.distanceSq ) );
        return groups;
    }

    /**
     * The blocks of one group, at full opacity, e.g. to highlight it
     */
    static ScanHits of( Group group )
    {
        ScanHits hits = new ScanHits( group.count );
        for( int i = 0; i < group.count; i++ )
            hits.add( group.xs[i], group.ys[i], group.zs[i], group.entry, group.boxes[i], 255 );

        return hits;
    }

    private void link( int[] parent, int i, int j )
    {
        if( j < 0 || entries[i] != entries[j] )
            return;

        int ri = find( parent, i ), rj = find( parent, j );
        if( ri != rj )
            parent[Math.max( ri, rj )] = Math.min( ri, rj );
    }

    private static int find( int[] parent, int i )
    {
        while( parent[i] != i ) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }
}
