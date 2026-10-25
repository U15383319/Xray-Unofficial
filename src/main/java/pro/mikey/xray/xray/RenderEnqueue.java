package pro.mikey.xray.xray;

import pro.mikey.xray.utils.PerfStats;
import pro.mikey.xray.utils.Region;
import pro.mikey.xray.utils.RenderBlockProps;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.World;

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

		final List<RenderBlockProps> renderQueue = new ArrayList<>();
		Controller.getSectionCache().forEachHit( world, box, lava,
				(x, y, z, entry) -> renderQueue.add( new RenderBlockProps(x, y, z, entry.getColor()) ) );

		Render.setBlocks( renderQueue ); // Hand all our found blocks to Render
		Render.buildGeometry( player.getPosition() );

		return renderQueue.size();
	}
}
