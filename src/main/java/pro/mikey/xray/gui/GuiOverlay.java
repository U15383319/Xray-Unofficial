package pro.mikey.xray.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.XRay;
import pro.mikey.xray.xray.Controller;
import pro.mikey.xray.xray.Render;
import pro.mikey.xray.xray.Target;

import java.util.List;

@Mod.EventBusSubscriber(modid = XRay.MOD_ID, value = Dist.CLIENT)
public class GuiOverlay {
    private static final ResourceLocation CIRCLE = new ResourceLocation(XRay.PREFIX_GUI + "circle.png");

    private static final int LEGEND_ROWS = 8;
    private static final int ROW_HEIGHT = 12;

    @OnlyIn(Dist.CLIENT)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void RenderGameOverlayEvent(RenderGuiOverlayEvent.Post event) {
        // Once a frame, after the debug text like on older versions (the event fires around every HUD element)
        if(!Controller.isXRayActive() || !event.getOverlay().id().equals(VanillaGuiOverlay.DEBUG_TEXT.id()))
            return;

        Minecraft mc = Minecraft.getInstance();
        GuiGraphics guiGraphics = event.getGuiGraphics();

        int legendTop = 4;
        if (Configuration.general.showOverlay.get()) {
            // Draw Indicator
            RenderSystem.setShaderColor(0, 1F, 0, 1F);
            RenderSystem.setShaderTexture(0, CIRCLE);
            guiGraphics.blit(CIRCLE, 5, 5, 0f, 0f, 5, 5, 5, 5);

            guiGraphics.drawString(mc.font, I18n.get("xray.overlay"), 15, 4, 0xffffffff);

            // Reset color
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);
            legendTop = 16;
        }

        if (Configuration.general.showLegend.get())
            drawLegend(guiGraphics, legendTop);

        if (Configuration.general.showTargetName.get() && mc.screen == null)
            drawTarget(guiGraphics);
    }

    /**
     * Name, count and distance of the found blocks under the crosshair, just below it
     */
    private static void drawTarget(GuiGraphics guiGraphics) {
        Target.Info target = Target.getInfo();
        if (target == null)
            return;

        String text = target.count > 1
                ? I18n.get("xray.target.group", target.entry.getEntryName(), target.count, target.distance)
                : I18n.get("xray.target.single", target.entry.getEntryName(), target.distance);

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int width = font.width(text);
        int x = mc.getWindow().getGuiScaledWidth() / 2 - (width - 7) / 2;
        int y = mc.getWindow().getGuiScaledHeight() / 2 + 10;

        // Dark backdrop so the text stays readable over the outlines behind it
        guiGraphics.fill(x - 10, y - 2, x + width + 2, y + 10, 0x90000000);

        // A small block in the outline colour, so it's clear which outlines the name belongs to
        guiGraphics.fill(x - 7, y + 1, x - 3, y + 6, 0xFF000000 | target.entry.getColor());

        guiGraphics.drawString(font, text, x, y, 0xFFFFFF);
    }

    /**
     * The scanned area, then one row per block found in it: outline colour, icon, name and count, most found
     * first. The area line is there so the counts aren't read as what's on screen.
     */
    private static void drawLegend(GuiGraphics guiGraphics, int top) {
        List<Render.LegendEntry> legend = Render.getLegend();
        Font font = Minecraft.getInstance().font;
        String area = I18n.get("xray.legend.area", Controller.getScanWidth() * 16);
        int rowsTop = top + ROW_HEIGHT;
        int rows = Math.min(legend.size(), LEGEND_ROWS);
        int y = rowsTop;
        for (int i = 0; i < rows; i++) {
            Render.LegendEntry row = legend.get(i);

            guiGraphics.fill(5, y + 1, 7, y + ROW_HEIGHT - 1, 0xFF000000 | row.entry.getColor());

            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(9, y + 1, 0);
            guiGraphics.pose().scale(0.625f, 0.625f, 1f); // 10px icons
            guiGraphics.renderItem(row.entry.getItemStack(), 0, 0);
            guiGraphics.pose().popPose();

            y += ROW_HEIGHT;
        }

        // All text in one draw call (GuiGraphics otherwise flushes after every string)
        guiGraphics.drawManaged(() -> {
            guiGraphics.drawString(font, area, 5, top + 2, 0xAAAAAA);
            int textY = rowsTop;
            for (int i = 0; i < rows; i++) {
                Render.LegendEntry row = legend.get(i);
                guiGraphics.drawString(font, row.entry.getEntryName() + " ×" + row.count, 21, textY + 2, 0xFFFFFF);
                textY += ROW_HEIGHT;
            }

            if (legend.size() > rows)
                guiGraphics.drawString(font, I18n.get("xray.legend.more", legend.size() - rows), 21, textY + 2, 0xAAAAAA);
        });
    }
}
