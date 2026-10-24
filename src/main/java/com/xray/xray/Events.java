package com.xray.xray;

import com.xray.XRay;
import com.xray.utils.OptiFineCompat;
import com.xray.utils.PerfStats;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

public class Events
{
	@SubscribeEvent
	public void pickupItem( BlockEvent.BreakEvent event )
	{
		RenderEnqueue.checkBlock( event.getPos(), event.getState(), false);
	}

	@SubscribeEvent
	public void placeItem( BlockEvent.PlaceEvent event )
	{
		RenderEnqueue.checkBlock( event.getPos(), event.getState(), true);
	}

	@SubscribeEvent
	public void chunkLoad( ChunkEvent.Load event )
	{
		Controller.requestBlockFinder( true );
	}

	@SubscribeEvent
	public void tickEnd( TickEvent.ClientTickEvent event )
	{
		if ( event.phase == TickEvent.Phase.END )
		{
			Controller.requestBlockFinder( false );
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

			// OptiFine shaders would swallow lines drawn now, draw them once the composite is finished instead
			if ( OptiFineCompat.isShaderPackActive() )
			{
				if ( !OptiFineCompat.isShadowPass() )
					Render.deferOres( x, y, z );
			}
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
