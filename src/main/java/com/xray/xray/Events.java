package com.xray.xray;

import com.xray.XRay;
import com.xray.utils.OptiFineCompat;
import com.xray.utils.PerfStats;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

public class Events
{
	@SubscribeEvent
	public void worldLoad( WorldEvent.Load event )
	{
		// The client world tells us about block changes and received chunks, see WorldListener
		if ( event.getWorld().isRemote )
		{
			event.getWorld().addEventListener( new WorldListener() );
			Controller.getSectionCache().invalidateAll();
		}
	}

	@SubscribeEvent
	public void worldUnload( WorldEvent.Unload event )
	{
		if ( event.getWorld().isRemote )
			Controller.getSectionCache().invalidateAll();
	}

	@SubscribeEvent
	public void tickEnd( TickEvent.ClientTickEvent event )
	{
		if ( event.phase == TickEvent.Phase.END )
		{
			// Rescan when we moved, or straight away when blocks or chunks around us changed
			Controller.requestBlockFinder( Controller.getSectionCache().hasDirty() );
		}
	}

	@SubscribeEvent
	public void onWorldRenderLast( RenderWorldLastEvent event ) // Called when drawing the world.
	{
		if ( Controller.drawOres() )
		{
			float f = event.getPartialTicks();

			// this is a world pos of the player
			double x = XRay.mc.player.prevPosX + ( XRay.mc.player.posX - XRay.mc.player.prevPosX ) * f;
			double y = XRay.mc.player.prevPosY + ( XRay.mc.player.posY - XRay.mc.player.prevPosY ) * f;
			double z = XRay.mc.player.prevPosZ + ( XRay.mc.player.posZ - XRay.mc.player.prevPosZ ) * f;

			if ( OptiFineCompat.isShadowPass() )
				return;

			Target.update( XRay.mc.getRenderViewEntity() != null ? XRay.mc.getRenderViewEntity() : XRay.mc.player, f );

			// OptiFine shaders would swallow lines drawn now, draw them once the composite is finished instead
			if ( OptiFineCompat.isShaderPackActive() )
				Render.deferOres( x, y, z );
			else
				Render.drawOres( x, y, z );
		}
	}

	@SubscribeEvent
	public void onOverlayRender( RenderGameOverlayEvent.Pre event ) // First thing drawn after the world, so the HUD stays on top
	{
		if ( event.getType() == RenderGameOverlayEvent.ElementType.ALL )
			Render.drawDeferredOres();
	}

	@SubscribeEvent
	public void onRenderTickEnd( TickEvent.RenderTickEvent event ) // Fallback for when the HUD isn't drawn (F1)
	{
		if ( event.phase == TickEvent.Phase.END )
		{
			Render.drawDeferredOres();

			if ( PerfStats.enabled() )
				PerfStats.maybeReport();
		}
	}
}
