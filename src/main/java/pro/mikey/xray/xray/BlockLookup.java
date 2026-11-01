package pro.mikey.xray.xray;

import net.minecraft.world.level.block.Block;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import pro.mikey.xray.utils.BlockData;

import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Immutable snapshot of the block store keyed by {@link Block} identity, so the scanner can match a block
 * with one map lookup instead of building its registry name string for every block it looks at.
 * Blacklisted blocks are left out.
 */
public final class BlockLookup
{
    public static final BlockLookup EMPTY = new BlockLookup( new IdentityHashMap<>(), 0 );

    private final IdentityHashMap<Block, BlockData> byBlock;
    private final long fingerprint;

    private BlockLookup( IdentityHashMap<Block, BlockData> byBlock, long fingerprint )
    {
        this.byBlock = byBlock;
        this.fingerprint = fingerprint;
    }

    /**
     * @return the entry tracking this block, or null if it isn't tracked
     */
    public BlockData get( Block block )
    {
        return byBlock.get( block );
    }

    public boolean isEmpty()
    {
        return byBlock.isEmpty();
    }

    /**
     * @return true if this lookup was built from a store with the same entries
     */
    public boolean matches( Map<?, BlockData> store )
    {
        return this != EMPTY && fingerprint == fingerprint( store );
    }

    public static BlockLookup build( Map<?, BlockData> store, Collection<Block> blacklist )
    {
        IdentityHashMap<Block, BlockData> byBlock = new IdentityHashMap<>();
        for( BlockData data : store.values() )
        {
            ResourceLocation name = ResourceLocation.tryParse( data.getBlockName() );
            if( name == null || !ForgeRegistries.BLOCKS.containsKey( name ) )
                continue;

            Block block = ForgeRegistries.BLOCKS.getValue( name );
            if( block != null && !blacklist.contains( block ) )
                byBlock.put( block, data );
        }

        return new BlockLookup( byBlock, fingerprint( store ) );
    }

    /**
     * Cheap order-independent fingerprint of the store's entry objects. Entries edited in place (drawing
     * toggled) keep their identity, which is fine as that flag is read live.
     */
    private static long fingerprint( Map<?, BlockData> store )
    {
        long hash = store.size();
        for( BlockData data : store.values() )
            hash += 31L * data.getBlockName().hashCode() + System.identityHashCode( data );

        return hash;
    }
}
