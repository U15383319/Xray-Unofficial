package com.xray.gui;

import com.xray.xray.Controller;
import com.xray.Configuration;
import com.xray.XRay;
import com.xray.reference.Reference;
import com.xray.utils.OutlineColor;
import com.xray.utils.WorldRegion;
import com.xray.xray.Render;
import com.xray.xray.Target;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.awt.*;
import java.util.List;

public class GuiOverlay {
    private static final ResourceLocation circle = new ResourceLocation(Reference.PREFIX_GUI + "circle.png");

    private static final int LEGEND_ROWS = 8;
    private static final int ROW_HEIGHT = 12;

    @SideOnly(Side.CLIENT)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void RenderGameOverlayEvent(RenderGameOverlayEvent.Post event) {
        if(!Controller.drawOres() || event.getType() != RenderGameOverlayEvent.ElementType.TEXT)
            return;

        // The overlay and the legend sit in the configured top corner, below the configured number of empty lines
        boolean right = Configuration.hudCorner == Configuration.HudCorner.TOP_RIGHT;
        int screenWidth = event.getResolution().getScaledWidth();
        int top = 4 + Configuration.hudOffsetRows * ROW_HEIGHT;

        int legendTop = top;
        if( Configuration.showOverlay ) {
            // Draw Indicator
            GlStateManager.enableBlend();
            GlStateManager.color(0, 255, 0, 30);
            XRay.mc.renderEngine.bindTexture(circle);
            Gui.drawModalRectWithCustomSizedTexture(edge(right, screenWidth, 5, 5), top + 1, 0f, 0f, 5, 5, 5, 5);
            GlStateManager.disableBlend();

            String text = I18n.format("xray.overlay");
            XRay.mc.fontRenderer.drawStringWithShadow(text, edge(right, screenWidth, 15, XRay.mc.fontRenderer.getStringWidth(text)), top, Color.getHSBColor(0f, 0f, 1f).getRGB() + (30 << 24));
            legendTop = top + ROW_HEIGHT;
        }

        if( Configuration.showLegend )
            drawLegend(legendTop, right, screenWidth);

        if( Configuration.showTargetName && XRay.mc.currentScreen == null )
            drawTarget(event.getResolution());
    }

    /**
     * Name, count and distance of the found blocks under the crosshair, just below it
     */
    private static void drawTarget(ScaledResolution resolution) {
        Target.Info target = Target.getInfo();
        if( target == null )
            return;

        String text = target.count > 1
                ? I18n.format("xray.target.group", target.entry.getEntryName(), target.count, target.distance)
                : I18n.format("xray.target.single", target.entry.getEntryName(), target.distance);

        FontRenderer font = XRay.mc.fontRenderer;
        int width = font.getStringWidth(text);
        int x = resolution.getScaledWidth() / 2 - (width - 7) / 2;
        int y = resolution.getScaledHeight() / 2 + 10;

        // Dark backdrop so the text stays readable over the outlines behind it
        Gui.drawRect(x - 10, y - 2, x + width + 2, y + 10, 0x90000000);

        // A small block in the outline colour, so it's clear which outlines the name belongs to
        OutlineColor color = target.entry.getColor();
        Gui.drawRect(x - 7, y + 1, x - 3, y + 6, 0xFF000000 | color.getRed() << 16 | color.getGreen() << 8 | color.getBlue());

        font.drawStringWithShadow(text, x, y, 0xFFFFFF);
    }

    /**
     * One row per block found around the player: outline colour, icon, name and count, most found first
     */
    private static void drawLegend(int top, boolean right, int screenWidth) {
        List<Render.LegendEntry> legend = Render.getLegend();
        FontRenderer font = XRay.mc.fontRenderer;

        // The area of the last scan first, so the counts aren't read as what's on screen
        WorldRegion area = Controller.getScanArea();
        if( area != null )
        {
            String text = I18n.format("xray.legend.area", area.maxX - area.minX + 1, area.minY, area.maxY);
            font.drawStringWithShadow(text, edge(right, screenWidth, 5, font.getStringWidth(text)), top + 2, 0xAAAAAA);
        }

        int rows = Math.min(legend.size(), LEGEND_ROWS);
        int y = top + ROW_HEIGHT;
        for( int i = 0; i < rows; i++ ) {
            Render.LegendEntry row = legend.get(i);
            OutlineColor color = row.entry.getColor();

            int bar = edge(right, screenWidth, 5, 2);
            Gui.drawRect(bar, y + 1, bar + 2, y + ROW_HEIGHT - 1, 0xFF000000 | color.getRed() << 16 | color.getGreen() << 8 | color.getBlue());

            GlStateManager.pushMatrix();
            GlStateManager.translate(edge(right, screenWidth, 9, 10), y + 1, 0);
            GlStateManager.scale(0.625f, 0.625f, 1f); // 10px icons
            RenderHelper.enableGUIStandardItemLighting();
            XRay.mc.getRenderItem().renderItemAndEffectIntoGUI(row.entry.getItemStack(), 0, 0);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.popMatrix();

            String text = row.entry.getEntryName() + " ×" + row.count;
            font.drawStringWithShadow(text, edge(right, screenWidth, 21, font.getStringWidth(text)), y + 2, 0xFFFFFF);
            y += ROW_HEIGHT;
        }

        if( legend.size() > rows ) {
            String more = I18n.format("xray.legend.more", legend.size() - rows);
            font.drawStringWithShadow(more, edge(right, screenWidth, 21, font.getStringWidth(more)), y + 2, 0xAAAAAA);
        }
    }

    /**
     * Where something {@code width} wide starts that is {@code inset} away from the screen edge of the HUD's corner,
     * so the right corner is a mirror of the left one
     */
    private static int edge(boolean right, int screenWidth, int inset, int width) {
        return right ? screenWidth - inset - width : inset;
    }
}
