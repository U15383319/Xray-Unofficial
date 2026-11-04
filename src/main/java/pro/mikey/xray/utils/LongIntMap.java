package pro.mikey.xray.utils;

import java.util.Arrays;

/**
 * Minimal open addressing map from long keys to non-negative int values, so looking up thousands of
 * block positions doesn't box a Long for every query.
 */
public final class LongIntMap
{
    private long[] keys;
    private int[] values; // -1 marks an empty slot
    private int size;
    private int mask;

    public LongIntMap( int expectedSize )
    {
        int capacity = Integer.highestOneBit( Math.max( 4, expectedSize ) * 2 - 1 ) << 1;
        keys = new long[capacity];
        values = new int[capacity];
        Arrays.fill( values, -1 );
        mask = capacity - 1;
    }

    /**
     * @param value must be >= 0
     */
    public void put( long key, int value )
    {
        if( (size + 1) * 2 > keys.length )
            grow();

        int slot = slot( key );
        if( values[slot] < 0 )
            size++;

        keys[slot] = key;
        values[slot] = value;
    }

    /**
     * @return the value, or -1 if the key isn't in the map
     */
    public int get( long key )
    {
        for( int slot = mix( key ) & mask; ; slot = (slot + 1) & mask )
        {
            if( values[slot] < 0 )
                return -1;
            if( keys[slot] == key )
                return values[slot];
        }
    }

    public int size()
    {
        return size;
    }

    private int slot( long key )
    {
        int slot = mix( key ) & mask;
        while( values[slot] >= 0 && keys[slot] != key )
            slot = (slot + 1) & mask;

        return slot;
    }

    private void grow()
    {
        long[] oldKeys = keys;
        int[] oldValues = values;

        keys = new long[oldKeys.length * 2];
        values = new int[oldValues.length * 2];
        Arrays.fill( values, -1 );
        mask = keys.length - 1;
        size = 0;

        for( int i = 0; i < oldKeys.length; i++ )
            if( oldValues[i] >= 0 )
                put( oldKeys[i], oldValues[i] );
    }

    private static int mix( long key )
    {
        key ^= key >>> 33;
        key *= 0xff51afd7ed558ccdL;
        key ^= key >>> 33;
        key *= 0xc4ceb9fe1a85ec53L;
        key ^= key >>> 33;
        return (int) key;
    }

    /**
     * Packs a block position into a key, valid for the whole world border
     */
    public static long pack( int x, int y, int z )
    {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF);
    }
}
