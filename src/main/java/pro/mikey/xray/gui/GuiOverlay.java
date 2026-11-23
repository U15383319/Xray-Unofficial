package pro.mikey.xray.gui;

import com.mojang.blaze3d.matrix.MatrixStack;
import com.mojang.blaze3d.systems.RenderSystem;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.XRay;
import pro.mikey.xray.utils.Region;
import pro.mikey.xray.xray.Controller;
import pro.mikey.xray.xray.Render;
import pro.mikey.xray.xray.Target;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.AbstractGui;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = XRay.MOD_ID, value = Dist.CLIENT)
public class GuiOverlay {
    private static final ResourceLocation circle = new ResourceLocation(XRay.PREFIX_GUI + "circle.png");

    private static final int LEGEND_ROWS = 8;
    private static final int ROW_HEIGHT = 12;

    @OnlyIn(Dist.CLIENT)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void RenderGameOverlayEvent(RenderGameOverlayEvent.Post event) {
        if(!Controller.isXRayActive() || event.getType() != RenderGameOverlayEvent.ElementType.TEXT )
            return;

        Minecraft mc = Minecraft.getInstance();
        MatrixStack stack = event.getMatrixStack();

        // The overlay and the legend sit in the configured top corner, below the configured number of empty lines
        boolean right = Configuration.general.hudCorner.get() == Configuration.HudCorner.TOP_RIGHT;
        int screenWidth = mc.getMainWindow().getScaledWidth();
        int top = 4 + Configuration.general.hudOffsetRows.get() * ROW_HEIGHT;

        int legendTop = top;
        if( Configuration.general.showOverlay.get() ) {
            // Draw Indicator
            RenderSystem.color3f(0, 255, 0);
            mc.getTextureManager().bindTexture(circle);
            Screen.blit(stack, edge(right, screenWidth, 5, 5), top + 1, 0f, 0f, 5, 5, 5, 5);
            RenderSystem.color4f(1, 1, 1, 1);

            String text = I18n.format("xray.overlay");
            mc.fontRenderer.drawStringWithShadow(stack, text, edge(right, screenWidth, 15, mc.fontRenderer.getStringWidth(text)), top, 0xffffffff);
            legendTop = top + ROW_HEIGHT;
        }

        if( Configuration.general.showLegend.get() )
            drawLegend(stack, legendTop, right, screenWidth);

        if( Configuration.general.showTargetName.get() && mc.currentScreen == null )
            drawTarget(stack);
    }

    /**
     * Name, count and distance of the found blocks under the crosshair, just below it
     */
    private static void drawTarget(MatrixStack stack) {
        Target.Info target = Target.getInfo();
        if( target == null )
            return;

        String text = target.count > 1
                ? I18n.format("xray.target.group", target.entry.getEntryName(), target.count, target.distance)
                : I18n.format("xray.target.single", target.entry.getEntryName(), target.distance);

        Minecraft mc = Minecraft.getInstance();
        FontRenderer font = mc.fontRenderer;
        int width = font.getStringWidth(text);
        int x = mc.getMainWindow().getScaledWidth() / 2 - (width - 7) / 2;
        int y = mc.getMainWindow().getScaledHeight() / 2 + 10;

        // Dark backdrop so the text stays readable over the outlines behind it
        AbstractGui.fill(stack, x - 10, y - 2, x + width + 2, y + 10, 0x90000000);

        // A small block in the outline colour, so it's clear which outlines the name belongs to
        AbstractGui.fill(stack, x - 7, y + 1, x - 3, y + 6, 0xFF000000 | target.entry.getColor());

        font.drawStringWithShadow(stack, text, x, y, 0xFFFFFF);
    }

    /**
     * One row per block found around the player: outline colour, icon, name and count, most found first
     */
    private static void drawLegend(MatrixStack stack, int top, boolean right, int screenWidth) {
        List<Render.LegendEntry> legend = Render.getLegend();
        Minecraft mc = Minecraft.getInstance();
        FontRenderer font = mc.fontRenderer;

        // The area of the last scan first, so the counts aren't read as what's on screen
        Region area = Controller.getScanArea();
        if( area != null )
        {
            String text = I18n.format("xray.legend.area", area.maxX - area.minX + 1, area.minY, area.maxY);
            font.drawStringWithShadow(stack, text, edge(right, screenWidth, 5, font.getStringWidth(text)), top + 2, 0xAAAAAA);
        }

        int rows = Math.min(legend.size(), LEGEND_ROWS);
        int y = top + ROW_HEIGHT;
        for( int i = 0; i < rows; i++ ) {
            Render.LegendEntry row = legend.get(i);

            int bar = edge(right, screenWidth, 5, 2);
            AbstractGui.fill(stack, bar, y + 1, bar + 2, y + ROW_HEIGHT - 1, 0xFF000000 | row.entry.getColor());

            // Items are drawn with the global matrix rather than the HUD's matrix stack
            RenderSystem.pushMatrix();
            RenderSystem.translatef(edge(right, screenWidth, 9, 10), y + 1, 0);
            RenderSystem.scalef(0.625f, 0.625f, 1f); // 10px icons
            mc.getItemRenderer().renderItemAndEffectIntoGUI(row.entry.getItemStack(), 0, 0);
            RenderSystem.popMatrix();

            String text = row.entry.getEntryName() + " ×" + row.count;
            font.drawStringWithShadow(stack, text, edge(right, screenWidth, 21, font.getStringWidth(text)), y + 2, 0xFFFFFF);
            y += ROW_HEIGHT;
        }

        if( legend.size() > rows ) {
            String more = I18n.format("xray.legend.more", legend.size() - rows);
            font.drawStringWithShadow(stack, more, edge(right, screenWidth, 21, font.getStringWidth(more)), y + 2, 0xAAAAAA);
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
