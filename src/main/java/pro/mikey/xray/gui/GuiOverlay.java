package pro.mikey.xray.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.math.Matrix4f;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import pro.mikey.xray.Configuration;
import pro.mikey.xray.XRay;
import pro.mikey.xray.xray.Controller;
import pro.mikey.xray.xray.Render;
import pro.mikey.xray.xray.Target;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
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
    public static void RenderGameOverlayEvent(RenderGuiOverlayEvent.Post event) {
        // Once a frame, after the debug text like on older versions (the event fires around every HUD element)
        if(!Controller.isXRayActive() || !event.getOverlay().id().equals(VanillaGuiOverlay.DEBUG_TEXT.id()) )
            return;

        Minecraft mc = Minecraft.getInstance();
        PoseStack stack = event.getPoseStack();

        // The overlay and the legend sit in the configured top corner, below the configured number of empty lines
        boolean right = Configuration.general.hudCorner.get() == Configuration.HudCorner.TOP_RIGHT;
        int screenWidth = mc.getWindow().getGuiScaledWidth();
        int top = 4 + Configuration.general.hudOffsetRows.get() * ROW_HEIGHT;

        int legendTop = top;
        if( Configuration.general.showOverlay.get() ) {
            // Draw Indicator
            RenderSystem.setShaderColor(0, 1F, 0, 1F);
            RenderSystem.setShaderTexture(0, circle);
            Screen.blit(stack, edge(right, screenWidth, 5, 5), top + 1, 0f, 0f, 5, 5, 5, 5);
            RenderSystem.setShaderColor(1F, 1F, 1F, 1F);

            String text = I18n.get("xray.overlay");
            mc.font.drawShadow(stack, text, edge(right, screenWidth, 15, mc.font.width(text)), top, 0xffffffff);
            legendTop = top + ROW_HEIGHT;
        }

        if( Configuration.general.showLegend.get() )
            drawLegend(stack, legendTop, right, screenWidth);

        if( Configuration.general.showTargetName.get() && mc.screen == null )
            drawTarget(stack);
    }

    /**
     * Name, count and distance of the found blocks under the crosshair, just below it
     */
    private static void drawTarget(PoseStack stack) {
        Target.Info target = Target.getInfo();
        if( target == null )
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
        GuiComponent.fill(stack, x - 10, y - 2, x + width + 2, y + 10, 0x90000000);

        // A small block in the outline colour, so it's clear which outlines the name belongs to
        GuiComponent.fill(stack, x - 7, y + 1, x - 3, y + 6, 0xFF000000 | target.entry.getColor());

        font.drawShadow(stack, text, x, y, 0xFFFFFF);
    }

    /**
     * One row per block found around the player: outline colour, icon, name and count, most found first
     */
    private static void drawLegend(PoseStack stack, int top, boolean right, int screenWidth) {
        List<Render.LegendEntry> legend = Render.getLegend();
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        // The area first, so the counts aren't read as what's on screen
        int rowsTop = top + ROW_HEIGHT;
        int rows = Math.min(legend.size(), LEGEND_ROWS);
        int y = rowsTop;
        for( int i = 0; i < rows; i++ ) {
            Render.LegendEntry row = legend.get(i);

            int bar = edge(right, screenWidth, 5, 2);
            GuiComponent.fill(stack, bar, y + 1, bar + 2, y + ROW_HEIGHT - 1, 0xFF000000 | row.entry.getColor());

            // Items are drawn with the global model view stack rather than the HUD's pose stack
            PoseStack modelView = RenderSystem.getModelViewStack();
            modelView.pushPose();
            modelView.translate(edge(right, screenWidth, 9, 10), y + 1, 0);
            modelView.scale(0.625f, 0.625f, 1f); // 10px icons
            RenderSystem.applyModelViewMatrix();
            mc.getItemRenderer().renderAndDecorateItem(row.entry.getItemStack(), 0, 0);
            modelView.popPose();
            RenderSystem.applyModelViewMatrix();

            y += ROW_HEIGHT;
        }

        // All text in one draw call, after the bars and icons as those use the same shared buffer
        MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        Matrix4f pose = stack.last().pose();
        String area = I18n.get("xray.legend.area", Controller.getScanWidth() * 16);
        font.drawInBatch(area, edge(right, screenWidth, 5, font.width(area)), top + 2, 0xAAAAAA, true, pose, buffers, false, 0, LightTexture.FULL_BRIGHT);
        y = rowsTop;
        for( int i = 0; i < rows; i++ ) {
            Render.LegendEntry row = legend.get(i);
            String text = row.entry.getEntryName() + " ×" + row.count;
            font.drawInBatch(text, edge(right, screenWidth, 21, font.width(text)), y + 2, 0xFFFFFF, true, pose, buffers, false, 0, LightTexture.FULL_BRIGHT);
            y += ROW_HEIGHT;
        }

        String more = I18n.get("xray.legend.more", legend.size() - rows);
        if( legend.size() > rows )
            font.drawInBatch(more, edge(right, screenWidth, 21, font.width(more)), y + 2, 0xAAAAAA, true, pose, buffers, false, 0, LightTexture.FULL_BRIGHT);

        buffers.endBatch();
    }

    /**
     * Where something {@code width} wide starts that is {@code inset} away from the screen edge of the HUD's corner,
     * so the right corner is a mirror of the left one
     */
    private static int edge(boolean right, int screenWidth, int inset, int width) {
        return right ? screenWidth - inset - width : inset;
    }
}
