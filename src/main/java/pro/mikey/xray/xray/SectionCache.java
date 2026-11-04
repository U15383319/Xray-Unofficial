package pro.mikey.xray.xray;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.Region;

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
 * Sections store the matching store entry (or {@link #LAVA}) rather than its colour or drawing flag, those
 * are read when the outlines are collected, so toggling an entry or lava never needs a rescan. Only the scan
 * thread touches the cached sections, other threads just mark them dirty.
 */
public class SectionCache
{
    /**
     * Stands in for lava, which is always cached and only collected while lava is shown
     */
    public static final BlockData LAVA = new BlockData( "Lava", "minecraft:lava", 0xff0000, ItemStack.EMPTY, true, -1 );

    /**
     * Tracked blocks of one section: local indexes ((y << 8) | (z << 4) | x) and their entries
     */
    private static final class Section
    {
        static final Section EMPTY = new Section( new int[0], new BlockData[0] );

        final int[] indexes;
        final BlockData[] entries;

        Section( int[] indexes, BlockData[] entries )
        {
            this.indexes = indexes;
            this.entries = entries;
        }
    }

    public interface HitConsumer
    {
        void accept( int x, int y, int z, BlockData entry );
    }

    // Scan thread only
    private final Map<Long, Section> sections = new HashMap<>();
    private BlockLookup cachedLookup = null;

    // Any thread
    private final Set<Long> dirty = ConcurrentHashMap.newKeySet();
    private volatile boolean invalidated = true;
    // Chunks we cache: the last scanned region plus one chunk around it. Changes elsewhere don't concern us,
    // that area isn't cached and gets scanned fresh once the player gets there. Null until the first scan.
    private volatile int[] interest = null;

    // Section y can be negative since 1.18
    private static long key( int chunkX, int sectionY, int chunkZ )
    {
        return ((long) chunkX & 0x3FFFFFF) << 38 | ((long) chunkZ & 0x3FFFFFF) << 12 | (sectionY & 0xFFF);
    }

    /**
     * A block changed. Neighbouring sections are marked too when the block is on a section edge.
     */
    public void markBlockDirty( int x, int y, int z )
    {
        markRangeDirty( x - 1, y - 1, z - 1, x + 1, y + 1, z + 1 );
    }

    public void markRangeDirty( int x1, int y1, int z1, int x2, int y2, int z2 )
    {
        int[] area = interest;
        for( int cx = x1 >> 4; cx <= x2 >> 4; cx++ )
            for( int cz = z1 >> 4; cz <= z2 >> 4; cz++ )
            {
                if( area != null && (cx < area[0] || cx > area[1] || cz < area[2] || cz > area[3]) )
                    continue;

                for( int sy = y1 >> 4; sy <= y2 >> 4; sy++ )
                    dirty.add( key( cx, sy, cz ) );
            }
    }

    /**
     * Forget everything, e.g. when the world changes or XRay is turned on
     */
    public void invalidateAll()
    {
        invalidated = true;
        interest = null;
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
    public long update( Level world, Region box, BlockLookup lookup )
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
        interest = new int[]{ box.minChunkX - 1, box.maxChunkX + 1, box.minChunkZ - 1, box.maxChunkZ + 1 };
        sections.keySet().removeIf( k -> {
            int cx = (int) (k >> 38), cz = (int) (k << 26 >> 38);
            return cx < box.minChunkX - 1 || cx > box.maxChunkX + 1 || cz < box.minChunkZ - 1 || cz > box.maxChunkZ + 1;
        } );

        long visited = 0;
        for( int cx = box.minChunkX; cx <= box.maxChunkX; cx++ )
        {
            for( int cz = box.minChunkZ; cz <= box.maxChunkZ; cz++ )
            {
                if( !world.hasChunk( cx, cz ) )
                    continue; // scanned once its data arrives, which marks it dirty

                LevelChunkSection[] storage = world.getChunk( cx, cz ).getSections();
                for( int sy = box.minChunkY; sy <= box.maxChunkY; sy++ )
                {
                    long k = key( cx, sy, cz );
                    if( sections.containsKey( k ) )
                        continue;

                    int index = world.getSectionIndexFromSectionY( sy );
                    LevelChunkSection section = index >= 0 && index < storage.length ? storage[index] : null;
                    if( section == null || section.hasOnlyAir() ) {
                        sections.put( k, Section.EMPTY );
                        continue;
                    }

                    sections.put( k, scanSection( section, lookup ) );
                    visited += 4096;
                }
            }
        }

        return visited;
    }

    private static Section scanSection( LevelChunkSection section, BlockLookup lookup )
    {
        int[] indexes = null;
        BlockData[] entries = null;
        int count = 0;

        for( int y = 0; y < 16; y++ )
            for( int z = 0; z < 16; z++ )
                for( int x = 0; x < 16; x++ )
                {
                    BlockState state = section.getBlockState( x, y, z );
                    BlockData entry = lookup.get( state.getBlock() );
                    if( entry == null ) {
                        Fluid fluid = state.getFluidState().getType();
                        if( fluid != Fluids.LAVA && fluid != Fluids.FLOWING_LAVA )
                            continue;
                        entry = LAVA;
                    }

                    if( indexes == null ) {
                        indexes = new int[16];
                        entries = new BlockData[16];
                    }
                    else if( count == indexes.length ) {
                        indexes = Arrays.copyOf( indexes, count * 2 );
                        entries = Arrays.copyOf( entries, count * 2 );
                    }

                    indexes[count] = (y << 8) | (z << 4) | x;
                    entries[count] = entry;
                    count++;
                }

        if( count == 0 )
            return Section.EMPTY;

        return new Section( Arrays.copyOf( indexes, count ), Arrays.copyOf( entries, count ) );
    }

    /**
     * Visits every cached block inside the region that is currently shown. Scan thread only.
     * @return the number of blocks visited
     */
    public int forEachHit( Level world, Region box, boolean lava, HitConsumer consumer )
    {
        int hits = 0;
        for( int cx = box.minChunkX; cx <= box.maxChunkX; cx++ )
        {
            for( int cz = box.minChunkZ; cz <= box.maxChunkZ; cz++ )
            {
                if( !world.hasChunk( cx, cz ) )
                    continue;

                for( int sy = box.minChunkY; sy <= box.maxChunkY; sy++ )
                {
                    Section section = sections.get( key( cx, sy, cz ) );
                    if( section == null )
                        continue;

                    for( int i = 0; i < section.indexes.length; i++ )
                    {
                        BlockData entry = section.entries[i];
                        if( entry == LAVA ? !lava : !entry.isDrawing() )
                            continue;

                        int index = section.indexes[i];
                        int x = (cx << 4) | (index & 15);
                        int y = (sy << 4) | (index >> 8);
                        int z = (cz << 4) | ((index >> 4) & 15);
                        if( x < box.minX || x > box.maxX || y < box.minY || y > box.maxY || z < box.minZ || z > box.maxZ )
                            continue;

                        consumer.accept( x, y, z, entry );
                        hits++;
                    }
                }
            }
        }

        return hits;
    }
}
