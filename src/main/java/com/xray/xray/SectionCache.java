package com.xray.xray;

import com.xray.reference.block.BlockData;
import com.xray.store.StateLookup;
import com.xray.utils.WorldRegion;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers which tracked blocks every 16x16x16 chunk section contains, so moving around only scans
 * sections that weren't seen yet and block changes only rescan the sections they touch.
 *
 * Sections store the matching store entry rather than its colour or drawing flag, those are read when
 * the outlines are built so editing an entry never needs a rescan. Only the scan thread touches the
 * cached sections, other threads just mark them dirty.
 */
public class SectionCache
{
    /**
     * Tracked blocks of one section: local indexes ((y << 8) | (z << 4) | x), their entries and their
     * bounding boxes (relative to the block, {@link Block#FULL_BLOCK_AABB} itself for full cubes)
     */
    public static final class Section
    {
        static final Section EMPTY = new Section( new int[0], new BlockData[0], new AxisAlignedBB[0] );

        public final int[] indexes;
        public final BlockData[] entries;
        public final AxisAlignedBB[] boxes;

        Section( int[] indexes, BlockData[] entries, AxisAlignedBB[] boxes )
        {
            this.indexes = indexes;
            this.entries = entries;
            this.boxes = boxes;
        }
    }

    public interface HitConsumer
    {
        void accept( int x, int y, int z, BlockData entry, AxisAlignedBB box );
    }

    // Scan thread only
    private final Map<Long, Section> sections = new HashMap<>();
    private StateLookup cachedLookup = null;

    // Any thread
    private final Set<Long> dirty = ConcurrentHashMap.newKeySet();
    private volatile boolean invalidated = true;

    private static long key( int chunkX, int sectionY, int chunkZ )
    {
        return ((long) chunkX & 0x3FFFFFF) << 38 | ((long) chunkZ & 0x3FFFFFF) << 12 | (sectionY & 0xFFF);
    }

    /**
     * A block changed. Neighbouring sections are marked too as outlines depend on neighbours.
     */
    public void markBlockDirty( int x, int y, int z )
    {
        markRangeDirty( x - 1, y - 1, z - 1, x + 1, y + 1, z + 1 );
    }

    public void markRangeDirty( int x1, int y1, int z1, int x2, int y2, int z2 )
    {
        int minY = Math.max( 0, y1 ) >> 4, maxY = Math.min( 255, y2 ) >> 4;
        for( int cx = x1 >> 4; cx <= x2 >> 4; cx++ )
            for( int cz = z1 >> 4; cz <= z2 >> 4; cz++ )
                for( int sy = minY; sy <= maxY; sy++ )
                    dirty.add( key( cx, sy, cz ) );
    }

    /**
     * Forget everything, e.g. when the world changes or XRay is turned off
     */
    public void invalidateAll()
    {
        invalidated = true;
        dirty.clear();
    }

    public boolean hasDirty()
    {
        return !dirty.isEmpty();
    }

    /**
     * Scans every section in the region that isn't cached or was marked dirty. Scan thread only.
     * @return the number of blocks looked at
     */
    public long update( World world, WorldRegion box, StateLookup lookup )
    {
        if( invalidated || lookup != cachedLookup )
        {
            invalidated = false;
            cachedLookup = lookup;
            sections.clear();
        }

        for( Iterator<Long> it = dirty.iterator(); it.hasNext(); )
        {
            sections.remove( it.next() );
            it.remove();
        }

        // Drop sections well outside the region so the cache doesn't grow while travelling
        sections.keySet().removeIf( k -> {
            int cx = (int) (k >> 38), cz = (int) (k << 26 >> 38);
            return cx < box.minChunkX - 1 || cx > box.maxChunkX + 1 || cz < box.minChunkZ - 1 || cz > box.maxChunkZ + 1;
        } );

        long visited = 0;
        for( int cx = box.minChunkX; cx <= box.maxChunkX; cx++ )
        {
            for( int cz = box.minChunkZ; cz <= box.maxChunkZ; cz++ )
            {
                Chunk chunk = world.getChunkProvider().getLoadedChunk( cx, cz );
                if( chunk == null )
                    continue; // scanned once its data arrives, which marks it dirty

                ExtendedBlockStorage[] storage = chunk.getBlockStorageArray();
                for( int sy = box.minChunkY; sy <= box.maxChunkY; sy++ )
                {
                    long k = key( cx, sy, cz );
                    if( sections.containsKey( k ) )
                        continue;

                    ExtendedBlockStorage ebs = storage[sy];
                    if( ebs == null || ebs.isEmpty() ) {
                        sections.put( k, Section.EMPTY );
                        continue;
                    }

                    sections.put( k, scanSection( world, ebs, cx, sy, cz, lookup ) );
                    visited += 4096;
                }
            }
        }

        return visited;
    }

    private static Section scanSection( World world, ExtendedBlockStorage ebs, int cx, int sy, int cz, StateLookup lookup )
    {
        int[] indexes = null;
        BlockData[] entries = null;
        AxisAlignedBB[] boxes = null;
        int count = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for( int y = 0; y < 16; y++ )
            for( int z = 0; z < 16; z++ )
                for( int x = 0; x < 16; x++ )
                {
                    IBlockState state = ebs.get( x, y, z );
                    BlockData entry = lookup.get( state );
                    if( entry == null )
                        continue;

                    if( indexes == null ) {
                        indexes = new int[16];
                        entries = new BlockData[16];
                        boxes = new AxisAlignedBB[16];
                    }
                    else if( count == indexes.length ) {
                        indexes = Arrays.copyOf( indexes, count * 2 );
                        entries = Arrays.copyOf( entries, count * 2 );
                        boxes = Arrays.copyOf( boxes, count * 2 );
                    }

                    indexes[count] = (y << 8) | (z << 4) | x;
                    entries[count] = entry;
                    boxes[count] = shapeOf( state, world, pos.setPos( (cx << 4) | x, (sy << 4) | y, (cz << 4) | z ) );
                    count++;
                }

        if( count == 0 )
            return Section.EMPTY;

        return new Section( Arrays.copyOf( indexes, count ), Arrays.copyOf( entries, count ), Arrays.copyOf( boxes, count ) );
    }

    /**
     * The block's own outline (slabs, torches, chests...), or the full cube when it has none
     */
    private static AxisAlignedBB shapeOf( IBlockState state, World world, BlockPos pos )
    {
        try {
            AxisAlignedBB box = state.getBoundingBox( world, pos );
            if( box == null || box.maxX - box.minX <= 0 || box.maxY - box.minY <= 0 || box.maxZ - box.minZ <= 0 )
                return Block.FULL_BLOCK_AABB;

            if( box.minX == 0 && box.minY == 0 && box.minZ == 0 && box.maxX == 1 && box.maxY == 1 && box.maxZ == 1 )
                return Block.FULL_BLOCK_AABB;

            return box;
        }
        catch( Exception e ) {
            return Block.FULL_BLOCK_AABB; // some modded blocks don't like being asked from another thread
        }
    }

    /**
     * Visits every cached tracked block inside the region whose entry is currently drawn. Scan thread only.
     * @return the number of blocks visited
     */
    public int forEachHit( World world, WorldRegion box, HitConsumer consumer )
    {
        int hits = 0;
        for( int cx = box.minChunkX; cx <= box.maxChunkX; cx++ )
        {
            for( int cz = box.minChunkZ; cz <= box.maxChunkZ; cz++ )
            {
                if( world.getChunkProvider().getLoadedChunk( cx, cz ) == null )
                    continue;

                for( int sy = box.minChunkY; sy <= box.maxChunkY; sy++ )
                {
                    Section section = sections.get( key( cx, sy, cz ) );
                    if( section == null )
                        continue;

                    for( int i = 0; i < section.indexes.length; i++ )
                    {
                        BlockData entry = section.entries[i];
                        if( !entry.isDrawing() )
                            continue;

                        int index = section.indexes[i];
                        int x = (cx << 4) | (index & 15);
                        int y = (sy << 4) | (index >> 8);
                        int z = (cz << 4) | ((index >> 4) & 15);
                        if( x < box.minX || x > box.maxX || y < box.minY || y > box.maxY || z < box.minZ || z > box.maxZ )
                            continue;

                        consumer.accept( x, y, z, entry, section.boxes[i] );
                        hits++;
                    }
                }
            }
        }

        return hits;
    }
}
