package pro.mikey.xray.xray;

import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import pro.mikey.xray.utils.PerfStats;

public class Events {
    public static void chunkLoad(ChunkEvent.Load event) {
        // Chunk data arrived for our own world (in single player the server's fires too). Block changes
        // within loaded chunks come through ClientLevelMixin.
        if (event.getLevel() != null && event.getLevel().isClientSide() && Controller.isActive()) {
            ChunkPos pos = event.getChunk().getPos();
            Controller.getSectionCache().markRangeDirty(pos.getMinBlockX(), event.getLevel().getMinBuildHeight(), pos.getMinBlockZ(),
                    pos.getMaxBlockX(), event.getLevel().getMaxBuildHeight() - 1, pos.getMaxBlockZ());
        }
    }

    public static void worldChange(LevelEvent.Unload event) {
        if (event.getLevel() != null && event.getLevel().isClientSide())
            Controller.getSectionCache().invalidateAll();
    }

    public static void tickEnd(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && Minecraft.getInstance().player != null && Minecraft.getInstance().level != null) {
            // Rescan when we moved, or straight away when blocks or chunks around us changed
            Controller.requestBlockFinder(Controller.getSectionCache().hasDirty());
        }
    }

    public static void onWorldRenderLast(RenderLevelStageEvent event) {
        // The last stage inside the level, always dispatched by vanilla code: its pose stack holds the camera rotation
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
            Render.captureView(event.getPoseStack());
            return;
        }

        // After the whole level, where RenderLevelLastEvent used to fire: entities and water don't cover the
        // outlines, and with shader packs (Oculus) they are drawn after the pack's passes
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }

        if (Controller.isXRayActive() && Minecraft.getInstance().player != null) {
            Minecraft mc = Minecraft.getInstance();
            Target.update(mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player, event.getPartialTick());
            Render.renderBlocks(event);
        }
    }

    public static void onRenderTickEnd(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.END && PerfStats.enabled())
            PerfStats.maybeReport();
    }
}
