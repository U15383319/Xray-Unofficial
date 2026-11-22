package pro.mikey.xray.xray;

import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.store.BlockStore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import pro.mikey.xray.utils.Region;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class Controller {
    private static final int maxStepsToScan = 5;

    // Block blackList
    // Todo: move this to a configurable thing
    public static ArrayList<Block> blackList = new ArrayList<>() {{
        add(Blocks.AIR);
        add(Blocks.BEDROCK);
        add(Blocks.STONE);
        add(Blocks.GRASS);
        add(Blocks.DIRT);
    }};

    private static ChunkPos lastChunkPos = null;

    /**
     * Global blockStore used for:
     * [Rendering, GUI, Configuration Handling]
     */
    private static BlockStore blockStore = new BlockStore();

    // Block -> entry snapshot of blockStore used by the scanner, rebuilt whenever the store changes
    private static volatile BlockLookup lookup = BlockLookup.EMPTY;

    // What the scanner already knows about the world around the player
    private static final SectionCache sectionCache = new SectionCache();

    // Thread management: one scan at a time, on our own thread rather than the shared background executor
    private static final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "XRay scanner");
        thread.setDaemon(true);
        return thread;
    });
    private static Future<?> task;
    // A forced scan asked for while another one was running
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
    public static boolean isXRayActive() {
        return xrayActive && Minecraft.getInstance().level != null && Minecraft.getInstance().player != null;
    }

    public static void toggleXRay() {
        if (!xrayActive) // enable drawing
        {
            Render.clear(); // first, clear the buffer
            sectionCache.invalidateAll();
            xrayActive = true; // then, enable drawing
            requestBlockFinder(true); // finally, force a refresh

            if (!Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null)
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("xray.toggle.activated"), false);
        } else // disable drawing
        {
            if (!Configuration.general.showOverlay.get() && Minecraft.getInstance().player != null)
                Minecraft.getInstance().player.displayClientMessage(Component.translatable("xray.toggle.deactivated"), false);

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

    public static int getRadius() {
        return Mth.clamp(Configuration.store.radius.get(), 0, maxStepsToScan) * 3;
    }

    public static int getHalfRange() {
        return Math.max(0, getRadius() / 2);
    }

    /**
     * How many chunks wide the scanned square is; it covers the whole world height
     */
    public static int getScanWidth() {
        return getHalfRange() * 2 + 1;
    }

    public static void incrementCurrentDist() {
        if (Configuration.store.radius.get() < maxStepsToScan)
            Configuration.store.radius.set(Configuration.store.radius.get() + 1);
        else
            Configuration.store.radius.set(0);
    }

    public static void decrementCurrentDist() {
        if (Configuration.store.radius.get() > 0)
            Configuration.store.radius.set(Configuration.store.radius.get() - 1);
        else
            Configuration.store.radius.set(maxStepsToScan);
    }

    /**
     * Precondition: world and player must be not null
     * Has player moved to another chunk since the last region scan? The scanned chunks follow the player,
     * moving them is cheap as only the newly covered chunks are scanned.
     * This method does not update the last player location so consecutive
     * calls yield the same result.
     *
     * @return true if the player has moved since the last blockFinder call
     */
    private static boolean playerHasMoved() {
        if (Minecraft.getInstance().player == null)
            return false;

        return lastChunkPos == null || !lastChunkPos.equals(Minecraft.getInstance().player.chunkPosition());
    }

    private static void updatePlayerPosition() {
        lastChunkPos = Minecraft.getInstance().player.chunkPosition();
    }

    /**
     * Starts a region scan if possible, that is if:
     * - we actually want to draw blocks
     * - we are not already scanning an area
     * - either the player has moved since the last call
     * - or we want to (and can) force a scan
     *
     * @param force should we force a block scan even if the player hasn't moved?
     */
    public static synchronized void requestBlockFinder(boolean force) {
        if (!isXRayActive()) // world/player check done by xrayActive()
            return;

        force |= rescanRequested;
        if (!force && !playerHasMoved())
            return;

        if (task != null && !task.isDone()) {
            // Only one scan at a time; a forced one is remembered and runs once this one is done
            if (force)
                rescanRequested = true;
            return;
        }

        rescanRequested = false;
        updatePlayerPosition(); // since we're about to run, update the last known position
        Level level = Minecraft.getInstance().level;
        Region region = new Region(lastChunkPos, getHalfRange(), level.getMinBuildHeight(), level.getMaxBuildHeight() - 1);
        task = executor.submit(new RenderEnqueue(region, refreshLookup()));
    }

    /**
     * Asks for a full rescan on the next tick. Safe from any thread, many requests before the next tick
     * only cause a single scan.
     */
    public static void requestRescan() {
        rescanRequested = true;
    }

    private static BlockLookup refreshLookup() {
        BlockLookup current = lookup;
        if (current.matches(blockStore.getStore()))
            return current;

        try {
            lookup = BlockLookup.build(blockStore.getStore(), blackList);
        } catch (ConcurrentModificationException ignored) {
            // The GUI changed the store under us, the next request will pick it up
        }
        return lookup;
    }
}
