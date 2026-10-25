package pro.mikey.xray.xray;

import pro.mikey.xray.Configuration;
import pro.mikey.xray.utils.BlockData;
import pro.mikey.xray.utils.PerfStats;
import pro.mikey.xray.utils.Region;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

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

	// Size hint for the next scan's hit set
	private static volatile int lastHitCount = 16;

	/**
	 * Use Controller.requestBlockFinder() to trigger a scan.
	 * @return the number of blocks found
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

		// Only sections we haven't seen yet, or that changed, are actually scanned
		visited = Controller.getSectionCache().update( world, box, lookup );

		final ScanHits hits = new ScanHits( lastHitCount );
		final Map<BlockData, int[]> counts = new IdentityHashMap<>();
		Controller.getSectionCache().forEachHit( world, box, lava, (x, y, z, entry, shape) -> {
			counts.computeIfAbsent( entry, e -> new int[1] )[0]++;
			hits.add( x, y, z, entry, shape );
		} );
		lastHitCount = hits.size();

		List<Render.LegendEntry> legend = new ArrayList<>();
		counts.forEach( (entry, count) -> legend.add( new Render.LegendEntry(entry, count[0]) ) );
		legend.sort( (a, b) -> a.count != b.count ? Integer.compare(b.count, a.count) : Integer.compare(a.entry.getOrder(), b.entry.getOrder()) );
		Render.setLegend( legend );

		// Only needed to find the looked-at blocks
		Render.setGroups( Configuration.general.showTargetName.get()
				? hits.groups( player.getPosX(), player.getPosY(), player.getPosZ() )
				: Collections.emptyList() );
		Render.buildGeometry( hits, player.getPosition() );

		return hits.size();
	}
}
