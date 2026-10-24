package com.xray.store;

import com.xray.reference.block.BlockData;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.ResourceLocation;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Collections;

/**
 * Immutable snapshot of the block store keyed by {@link IBlockState} identity, so the scanner can
 * match blocks with a single map lookup instead of building state strings for every block.
 *
 * Matching rules are the same as the string keys in the store:
 * - an entry keyed by a block's default state matches every state of that block
 * - an entry keyed by a specific state matches only that state, and wins over the default state entry
 * - blacklisted blocks never match
 */
public final class StateLookup
{
    public static final StateLookup EMPTY = new StateLookup( new IdentityHashMap<>(), 0 );

    private final IdentityHashMap<IBlockState, BlockData> byState;
    private final long fingerprint;

    private StateLookup( IdentityHashMap<IBlockState, BlockData> byState, long fingerprint )
    {
        this.byState = byState;
        this.fingerprint = fingerprint;
    }

    /**
     * @return the entry tracking this state, or null if it isn't tracked
     */
    public BlockData get( IBlockState state )
    {
        return byState.get( state );
    }

    public boolean isEmpty()
    {
        return byState.isEmpty();
    }

    /**
     * @return true if this lookup was built from a store with the same keys and entry objects
     */
    public boolean matches( Map<String, BlockData> store )
    {
        return this != EMPTY && fingerprint == fingerprint( store );
    }

    public static StateLookup build( Map<String, BlockData> store, Collection<Block> blacklist )
    {
        Set<Block> blocks = Collections.newSetFromMap( new IdentityHashMap<>() );
        for( String key : store.keySet() )
        {
            Block block = blockFromKey( key );
            if( block != null && !blacklist.contains( block ) )
                blocks.add( block );
        }

        IdentityHashMap<IBlockState, BlockData> byState = new IdentityHashMap<>();
        for( Block block : blocks )
        {
            BlockData byDefault = store.get( block.getDefaultState().toString() );
            for( IBlockState state : block.getBlockState().getValidStates() )
            {
                BlockData exact = store.get( state.toString() );
                BlockData data = exact != null ? exact : byDefault;
                if( data != null )
                    byState.put( state, data );
            }
        }

        return new StateLookup( byState, fingerprint( store ) );
    }

    /**
     * Cheap order-independent fingerprint of the store's keys and entry objects. Entries edited in
     * place (drawing toggled, colour changed) keep their identity, which is fine as those are read live.
     */
    private static long fingerprint( Map<String, BlockData> store )
    {
        long hash = store.size();
        for( Map.Entry<String, BlockData> entry : store.entrySet() )
            hash += 31L * entry.getKey().hashCode() + System.identityHashCode( entry.getValue() );

        return hash;
    }

    /**
     * Store keys are {@link IBlockState#toString()}, e.g. "minecraft:stone[variant=granite]"
     */
    private static Block blockFromKey( String key )
    {
        int bracket = key.indexOf( '[' );
        ResourceLocation name = new ResourceLocation( bracket < 0 ? key : key.substring( 0, bracket ) );

        return Block.REGISTRY.containsKey( name ) ? Block.REGISTRY.getObject( name ) : null;
    }
}
