package com.xray.xray;

import com.xray.Configuration;
import com.xray.XRay;
import com.xray.reference.block.BlockData;
import com.xray.reference.block.BlockInfo;
import com.xray.store.StateLookup;
import com.xray.utils.PerfStats;
import com.xray.utils.WorldRegion;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.*;

public class RenderEnqueue implements Runnable
{
	private final WorldRegion box;
	private final StateLookup lookup;

	public RenderEnqueue(WorldRegion region, StateLookup lookup )
	{
		box = region;
		this.lookup = lookup;
	}

	@Override
	public void run() // Our thread code for finding ores near the player.
	{
		boolean perf = PerfStats.enabled();
		long start = perf ? System.nanoTime() : 0;
		long allocStart = perf ? PerfStats.threadAllocatedBytes() : -1;

		int hits = blockFinder();

		if ( perf )
			PerfStats.recordScan( System.nanoTime() - start, visited, hits, allocStart < 0 ? -1 : PerfStats.threadAllocatedBytes() - allocStart );
	}

	private long visited = 0; // blocks looked at by the last scan, for PerfStats

	/**
	 * Use Controller.requestBlockFinder() to trigger a scan.
	 * @return the number of blocks found
	 */
	private int blockFinder() {
		if ( lookup.isEmpty() ) {
		    Render.clearOres();
            return 0; // no need to scan the region if there's nothing to find
        }

		long visitedBlocks = 0;

		final World world = XRay.mc.world;
		final List<BlockInfo> renderQueue = new ArrayList<>();

		int lowBoundX, highBoundX, lowBoundY, highBoundY, lowBoundZ, highBoundZ;

		// Used for cleaning up the searching process
		IBlockState currentState;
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
				Chunk chunk = world.getChunk( chunkX, chunkZ );
				if (!chunk.isLoaded()) {
					continue; // We won't find anything interesting in unloaded chunks
				}
				ExtendedBlockStorage[] extendsList = chunk.getBlockStorageArray();

				// Pre-compute the extend bounds on Z
				int z = chunkZ << 4;
				lowBoundZ = (z < box.minZ) ? box.minZ - z : 0;
				highBoundZ = (z + 15 > box.maxZ) ? box.maxZ - z : 15;

				// Loop on the extends around the player's layer (6 down, 2 up)
				for ( int curExtend = box.minChunkY; curExtend <= box.maxChunkY; curExtend++ )
				{
					ExtendedBlockStorage ebs = extendsList[curExtend];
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
								currentState = ebs.get(i, j, k);
								visitedBlocks++;

								// Blacklisted and untracked states aren't in the lookup
								blockData = lookup.get(currentState);
								if( blockData == null || !blockData.isDrawing() )
									continue;

								// Calculate distance from player to block. Fade out futher away blocks
								double alpha = !Configuration.shouldFade ? 255 : Math.max(0, ((Controller.getRadius() - XRay.mc.player.getDistance(x + i, y + j, z + k)) / Controller.getRadius() ) * 255);

								// Push the block to the render queue
								renderQueue.add(new BlockInfo(x + i, y + j, z + k, blockData.getColor().getColor(), alpha));
							}
						}
					}
				}
			}
		}
		final BlockPos playerPos = XRay.mc.player.getPosition();
		renderQueue.sort((t, t1) -> Double.compare(t1.distanceSq(playerPos), t.distanceSq(playerPos)));
		Render.setOres( renderQueue ); // Hand all our found blocks to Render for drawing
		Render.buildGeometry( playerPos.getX(), playerPos.getY(), playerPos.getZ() );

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
	public static void checkBlock( BlockPos pos, IBlockState state, boolean add )
	{
		if ( !Controller.drawOres() )
		    return; // just pass

		// Let's see if the block to check is one we monitor
		BlockData data = Controller.getLookup().get(state);
		if ( data != null )
		{
		    if( !add )
		    {
                Render.removeOre( new BlockInfo(pos, null, 0.0) );
                return;
            }

            if( !data.isDrawing() )
            	return;

			double alpha = !Configuration.shouldFade ? 255 : Math.max(0, ((Controller.getRadius() - XRay.mc.player.getDistance(pos.getX(), pos.getY(), pos.getZ())) / Controller.getRadius() ) * 255);

            // the block was added to the world, let's add it to the drawing buffer
            Render.addOre( new BlockInfo(pos, data.getColor().getColor(), alpha) );
		}
	}
}
