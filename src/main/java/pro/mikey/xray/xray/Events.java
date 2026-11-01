package pro.mikey.xray.xray;

import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.client.event.RenderLevelLastEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import pro.mikey.xray.XRay;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import pro.mikey.xray.utils.PerfStats;

@Mod.EventBusSubscriber(modid = XRay.MOD_ID, value = Dist.CLIENT)
public class Events
{
	@SubscribeEvent
	public static void chunkLoad( ChunkEvent.Load event )
	{
		// Chunk data arrived for our own world (in single player the server's fires too). Block changes
		// within loaded chunks come through ClientLevelMixin.
		if ( event.getWorld() != null && event.getWorld().isClientSide() && Controller.isActive() ) {
			ChunkPos pos = event.getChunk().getPos();
			Controller.getSectionCache().markRangeDirty( pos.getMinBlockX(), event.getWorld().getMinBuildHeight(), pos.getMinBlockZ(),
					pos.getMaxBlockX(), event.getWorld().getMaxBuildHeight() - 1, pos.getMaxBlockZ() );
		}
	}

	@SubscribeEvent
	public static void worldChange( WorldEvent.Unload event ) {
		if ( event.getWorld() != null && event.getWorld().isClientSide() )
			Controller.getSectionCache().invalidateAll();
	}

	@SubscribeEvent
	public static void tickEnd( TickEvent.ClientTickEvent event ) {
		if ( event.phase == TickEvent.Phase.END && Minecraft.getInstance().player != null && Minecraft.getInstance().level != null ) {
			// Rescan when we moved, or straight away when blocks or chunks around us changed
			Controller.requestBlockFinder( Controller.getSectionCache().hasDirty() );
		}
	}

	@SubscribeEvent
	public static void onWorldRenderLast( RenderLevelLastEvent event ) // Called when drawing the world.
	{
		if ( Controller.isXRayActive() && Minecraft.getInstance().player != null )
		{
			Minecraft mc = Minecraft.getInstance();
			Target.update( mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player, event.getPartialTick() );
			Render.renderBlocks(event);
		}
	}

	@SubscribeEvent
	public static void onRenderTickEnd( TickEvent.RenderTickEvent event ) {
		if ( event.phase == TickEvent.Phase.END && PerfStats.enabled() )
			PerfStats.maybeReport();
	}
}
