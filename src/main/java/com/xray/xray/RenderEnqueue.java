package com.xray.xray;

import com.xray.Configuration;
import com.xray.XRay;
import com.xray.reference.block.BlockData;
import com.xray.store.StateLookup;
import com.xray.utils.PerfStats;
import com.xray.utils.WorldRegion;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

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

	// Size hint for the next scan's hit set
	private static volatile int lastHitCount = 16;

	/**
	 * Use Controller.requestBlockFinder() to trigger a scan.
	 * @return the number of blocks found
	 */
	private int blockFinder() {
		if ( lookup.isEmpty() ) {
		    Render.clearOres();
            return 0; // no need to scan the region if there's nothing to find
        }

		final World world = XRay.mc.world;
		final EntityPlayerSP player = XRay.mc.player;
		if ( world == null || player == null )
			return 0;

		// Only sections we haven't seen yet, or that changed, are actually scanned
		visited = Controller.getSectionCache().update( world, box, lookup );

		final double px = player.posX, py = player.posY, pz = player.posZ;
		final int radius = Controller.getRadius();
		final ScanHits hits = new ScanHits( lastHitCount );
		final Map<BlockData, int[]> counts = new IdentityHashMap<>();

		Controller.getSectionCache().forEachHit( world, box, (x, y, z, entry, shape) -> {
			counts.computeIfAbsent( entry, e -> new int[1] )[0]++;

			// Calculate distance from player to block. Fade out futher away blocks
			double alpha = 255;
			if ( Configuration.shouldFade ) {
				double dx = x - px, dy = y - py, dz = z - pz;
				alpha = Math.max(0, (radius - Math.sqrt(dx * dx + dy * dy + dz * dz)) / radius * 255);
			}

			hits.add( x, y, z, entry, shape, (int) alpha );
		} );
		lastHitCount = hits.size();

		List<Render.LegendEntry> legend = new ArrayList<>();
		counts.forEach( (entry, count) -> legend.add( new Render.LegendEntry(entry, count[0]) ) );
		legend.sort( (a, b) -> a.count != b.count ? Integer.compare(b.count, a.count) : Integer.compare(a.entry.getOrder(), b.entry.getOrder()) );
		Render.setLegend( legend );

		Render.setGroups( Configuration.showTargetName ? hits.groups( px, py, pz ) : Collections.emptyList() );

		final BlockPos origin = player.getPosition();
		Render.buildGeometry( hits, origin.getX(), origin.getY(), origin.getZ() );

		return hits.size();
	}
}
