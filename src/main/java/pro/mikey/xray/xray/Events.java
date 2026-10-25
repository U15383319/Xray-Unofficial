package pro.mikey.xray.xray;

import pro.mikey.xray.XRay;
import pro.mikey.xray.utils.PerfStats;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = XRay.MOD_ID, value = Dist.CLIENT)
public class Events
{
	@SubscribeEvent
	public static void chunkLoad( ChunkEvent.Load event )
	{
		// Chunk data arrived for our own world (in single player the server's fires too). Block changes
		// within loaded chunks come through ClientWorldMixin.
		if ( event.getWorld() != null && event.getWorld().isRemote() && Controller.isActive() ) {
			int x = event.getChunk().getPos().getXStart(), z = event.getChunk().getPos().getZStart();
			Controller.getSectionCache().markRangeDirty( x, 0, z, x + 15, 255, z + 15 );
		}
	}

	@SubscribeEvent
	public static void worldChange( WorldEvent.Unload event ) {
		if ( event.getWorld() != null && event.getWorld().isRemote() )
			Controller.getSectionCache().invalidateAll();
	}

	@SubscribeEvent
	public static void tickEnd( TickEvent.ClientTickEvent event ) {
		if ( event.phase == TickEvent.Phase.END ) {
			// Rescan when we moved, or straight away when blocks or chunks around us changed
			Controller.requestBlockFinder( Controller.getSectionCache().hasDirty() );
		}
	}

	@SubscribeEvent
	public static void onWorldRenderLast( RenderWorldLastEvent event ) // Called when drawing the world.
	{
		if ( Controller.isXRayActive() && Minecraft.getInstance().player != null )
		{
			Minecraft mc = Minecraft.getInstance();
			Target.update( mc.getRenderViewEntity() != null ? mc.getRenderViewEntity() : mc.player, event.getPartialTicks() );
			Render.renderBlocks(event);
		}
	}

	@SubscribeEvent
	public static void onRenderTickEnd( TickEvent.RenderTickEvent event ) {
		if ( event.phase == TickEvent.Phase.END && PerfStats.enabled() )
			PerfStats.maybeReport();
	}
}
