package pro.mikey.xray.xray;

import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.PerfStats;
import pro.mikey.xray.utils.Region;
import pro.mikey.xray.utils.RenderBlockProps;
import net.minecraft.block.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkSection;

import java.util.ArrayList;
import java.util.List;

public class RenderEnqueue implements Runnable
{
	private final Region box;
	private final BlockLookup lookup;

	public RenderEnqueue(Region region, BlockLookup lookup )
	{
		box = region;
		this.lookup = lookup;
	}

	@Override
	public void run() // Our thread code for finding syncRenderList near the player.
	{
		boolean perf = PerfStats.enabled();
		long start = perf ? System.nanoTime() : 0;
		long allocStart = perf ? PerfStats.threadAllocatedBytes() : -1;
		if ( perf )
			PerfStats.scanStarted();

		int hits = blockFinder();

		if ( perf )
			PerfStats.recordScan( System.nanoTime() - start, visited, hits, allocStart < 0 ? -1 : PerfStats.threadAllocatedBytes() - allocStart );
	}

	private long visited = 0; // blocks looked at by the last scan, for PerfStats

	/**
	 * Use Controller.requestBlockFinder() to trigger a scan.
	 */
	private int blockFinder() {
        final boolean lava = Controller.isLavaActive();
        if ( lookup.isEmpty() && !lava ) {
		    Render.clear();
            return 0; // no need to scan the region if there's nothing to find
        }

		final World world = Minecraft.getInstance().world;
        final PlayerEntity player = Minecraft.getInstance().player;
        if( world == null || player == null )
        	return 0;

		long visitedBlocks = 0;

		final List<RenderBlockProps> renderQueue = new ArrayList<>();
		int lowBoundX, highBoundX, lowBoundY, highBoundY, lowBoundZ, highBoundZ;

		// Used for cleaning up the searching process
		BlockState currentState;
		FluidState currentFluid;

		BlockData blockData;

		// Loop on chunks (x, z)
		for ( int chunkX = box.minChunkX; chunkX <= box.maxChunkX; chunkX++ )
		{
			// Pre-compute the extend bounds on X
			int x = chunkX << 4; // lowest x coord of the chunk in block/world coordinates
			lowBoundX = (x < box.minX) ? box.minX - x : 0; // lower bound for x within the extend
			highBoundX = (x + 15 > box.maxX) ? box.maxX - x : 15;// and higher bound. Basically, we clamp it to fit the radius.

			for ( int chunkZ = box.minChunkZ; chunkZ <= box.maxChunkZ; chunkZ++ )
			{
				// Time to getStore the chunk (16x256x16) and split it into 16 vertical extends (16x16x16)
				if (!world.chunkExists(chunkX, chunkZ)) {
					continue; // We won't find anything interesting in unloaded chunks
				}

				Chunk chunk = world.getChunk( chunkX, chunkZ );
				ChunkSection[] extendsList = chunk.getSections();

				// Pre-compute the extend bounds on Z
				int z = chunkZ << 4;
				lowBoundZ = (z < box.minZ) ? box.minZ - z : 0;
				highBoundZ = (z + 15 > box.maxZ) ? box.maxZ - z : 15;

				// Loop on the extends around the player's layer (6 down, 2 up)
				for ( int curExtend = box.minChunkY; curExtend <= box.maxChunkY; curExtend++ )
				{
					ChunkSection ebs = extendsList[curExtend];
					if (ebs == null) // happens quite often!
						continue;

					// Pre-compute the extend bounds on Y
					int y = curExtend << 4;
					lowBoundY = (y < box.minY) ? box.minY - y : 0;
					highBoundY = (y + 15 > box.maxY) ? box.maxY - y : 15;

					// Now that we have an extend, let's check all its blocks
					for ( int i = lowBoundX; i <= highBoundX; i++ ) {
						for ( int j = lowBoundY; j <= highBoundY; j++ ) {
							for ( int k = lowBoundZ; k <= highBoundZ; k++ ) {
								currentState = ebs.getBlockState(i, j, k);
								visitedBlocks++;
								currentFluid = currentState.getFluidState();

								if( lava && (currentFluid.getFluid() == Fluids.LAVA || currentFluid.getFluid() == Fluids.FLOWING_LAVA) ) {
									renderQueue.add(new RenderBlockProps(x + i, y + j, z + k, 0xff0000));
									continue;
								}

								// Blacklisted and untracked blocks aren't in the lookup
								blockData = lookup.get(currentState.getBlock());
								if( blockData == null || !blockData.isDrawing() )
									continue;

								// Push the block to the render queue
								renderQueue.add(new RenderBlockProps(x + i, y + j, z + k, blockData.getColor()));
							}
						}
					}
				}
			}
		}
		Render.setBlocks( renderQueue ); // Hand all our found blocks to Render
		Render.buildGeometry( player.getPosition() );

		visited = visitedBlocks;
		return renderQueue.size();
	}

	/**
	 * Single-block version of blockFinder. Can safely be called directly
	 * for quick block check.
	 * @param pos the BlockPos to check
	 * @param state the current state of the block
	 * @param add true if the block was added to world, false if it was removed
	 */
	public static void checkBlock(BlockPos pos, BlockState state, boolean add )
	{
		if ( !Controller.isXRayActive() )
		    return; // just pass

		// If we're removing then remove :D
		if( !add ) {
			Render.removeBlock( new RenderBlockProps(pos,0) );
			return;
		}

		BlockData blockData = Controller.getLookup().get(state.getBlock());
		if( blockData == null || !blockData.isDrawing() )
			return;

		// the block was added to the world, let's add it to the drawing buffer
		Render.addBlock( new RenderBlockProps(pos, blockData.getColor()) );
	}
}
