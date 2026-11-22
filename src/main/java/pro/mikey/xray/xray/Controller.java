package pro.mikey.xray.xray;

import pro.mikey.xray.Configuration;
import pro.mikey.xray.store.BlockStore;
import pro.mikey.xray.utils.Region;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.util.math.vector.Vector3i;
import net.minecraft.util.text.TranslationTextComponent;

import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class Controller
{
    // Radius +/- around the player to search. So 8 is 8 on left and right of player plus under the player. So 17x17 area.
    private static final int[] distanceList = new int[] {8, 16, 32, 48, 64, 80, 128, 256};

    // Block blackList
	// Todo: move this to a configurable thing
    public static ArrayList blackList = new ArrayList<Block>() {{
		add(Blocks.AIR);
		add(Blocks.BEDROCK);
		add(Blocks.STONE);
		add(Blocks.GRASS);
		add(Blocks.DIRT);
	}};

	private static Vector3i lastPlayerPos = null;
	// The area the last scan covered, shown above the legend
	private static volatile Region scanArea = null;

	/**
     * Global blockStore used for:
     * [Rendering, GUI, Configuration Handling]
     */
	private static BlockStore blockStore = new BlockStore();

	// Block -> entry snapshot of blockStore used by the scanner, rebuilt whenever the store changes
	private static volatile BlockLookup lookup = BlockLookup.EMPTY;

	// What the scanner already knows about the world around the player
	private static final SectionCache sectionCache = new SectionCache();

	// Thread management: one scan at a time, on our own thread rather than the shared server executor
	private static final ExecutorService executor = Executors.newSingleThreadExecutor( runnable -> {
		Thread thread = new Thread( runnable, "XRay scanner" );
		thread.setDaemon( true );
		return thread;
	} );
	private static Future<?> task;
	// A forced scan asked for while another one was running, or after a chunk loaded
	private static volatile boolean rescanRequested = false;

	// Draw states
	private static volatile boolean xrayActive = false; // Off by default
	private static boolean lavaActive = Configuration.store.lavaActive.get();

    public static BlockStore getBlockStore() {
        return blockStore;
    }

	public static SectionCache getSectionCache() {
		return sectionCache;
	}

	/**
	 * @return true while XRay is on, without the world/player checks of {@link #isXRayActive()}. Safe from any thread.
	 */
	public static boolean isActive() {
		return xrayActive;
	}

    // Public accessors
	public static boolean isXRayActive() { return xrayActive && Minecraft.getInstance().world != null && Minecraft.getInstance().player != null; }
	public static void toggleXRay()
	{
		if ( !xrayActive) // enable drawing
		{
			Render.clear(); // first, clear the buffer
			sectionCache.invalidateAll();
			xrayActive = true; // then, enable drawing
			requestBlockFinder( true ); // finally, force a refresh

			if( !Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null )
				Minecraft.getInstance().player.sendStatusMessage(new TranslationTextComponent("xray.toggle.activated"), false);
		}
		else // disable drawing
		{
			if( !Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null )
				Minecraft.getInstance().player.sendStatusMessage(new TranslationTextComponent("xray.toggle.deactivated"), false);

			xrayActive = false;
			Render.clear();
		}
	}

	public static boolean isLavaActive() {
		return lavaActive;
	}

	public static void toggleLava() {
    	lavaActive = !lavaActive;
    	Configuration.store.lavaActive.set(lavaActive);
    	requestRescan(); // lava is always cached, it only needs collecting again
	}

	public static int getRadius() { return distanceList[Configuration.store.radius.get()]; }

	public static Region getScanArea() { return scanArea; }

	public static void incrementCurrentDist()
	{
		if ( Configuration.store.radius.get() < distanceList.length - 1 )
			Configuration.store.radius.set(Configuration.store.radius.get() + 1);
		else
			Configuration.store.radius.set(0);
	}

	public static void decrementCurrentDist()
	{
		if ( Configuration.store.radius.get() > 0 )
			Configuration.store.radius.set(Configuration.store.radius.get() - 1);
		else
			Configuration.store.radius.set( distanceList.length - 1 );
	}

	/**
	 * Precondition: world and player must be not null
	 * Has player moved since the last region scan?
	 * This method does not update the last player location so consecutive
	 * calls yield the same result.
	 * @return true if the player has moved since the last blockFinder call
	 */
	private static boolean playerHasMoved() {
		if (Minecraft.getInstance().player == null)
			return false;

		return lastPlayerPos == null
			|| lastPlayerPos.getX() != Minecraft.getInstance().player.getPosition().getX()
			|| lastPlayerPos.getZ() != Minecraft.getInstance().player.getPosition().getZ();
	}

	private static void updatePlayerPosition()
	{
		lastPlayerPos = Minecraft.getInstance().player.getPosition();
	}

	/**
	 * Starts a region scan thread if possible, that is if:
	 * - we actually want to draw syncRenderList
	 * - we are not already scanning an area
	 * - either the player has moved since the last call
	 * - or we want to (and can) force a scan
	 *
	 * @param force should we force a block scan even if the player hasn't moved?
	 */
	public static synchronized void requestBlockFinder( boolean force )
	{
		if ( !isXRayActive() ) // world/player check done by xrayActive()
			return;

		force |= rescanRequested;
		if ( !force && !playerHasMoved() )
			return;

		if ( task != null && !task.isDone() ) {
			// Only one scan at a time; a forced one is remembered and runs once this one is done
			if ( force )
				rescanRequested = true;
			return;
		}

		rescanRequested = false;
		updatePlayerPosition(); // since we're about to run, update the last known position
		Region region = new Region( lastPlayerPos, getRadius() ); // the region to scan for syncRenderList
		scanArea = region;
		task = executor.submit( new RenderEnqueue(region, refreshLookup()) );
	}

	/**
	 * Asks for a full rescan on the next tick, e.g. when a chunk loads. Safe from any thread, many
	 * requests before the next tick only cause a single scan.
	 */
	public static void requestRescan()
	{
		rescanRequested = true;
	}

	private static BlockLookup refreshLookup()
	{
		BlockLookup current = lookup;
		if ( current.matches(blockStore.getStore()) )
			return current;

		try {
			lookup = BlockLookup.build( blockStore.getStore(), blackList );
		}
		catch ( ConcurrentModificationException ignored ) {
			// The GUI changed the store under us, the next request will pick it up
		}
		return lookup;
	}
}
