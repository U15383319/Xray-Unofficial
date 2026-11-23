package com.xray;

import com.xray.reference.Reference;
import net.minecraftforge.common.config.Config;

@Config(modid = Reference.MOD_ID, name = "advanced_xray", type = Config.Type.INSTANCE)
public class Configuration
{
    @Config.Comment({
            "DO NOT TOUCH!",
            "This setting is for memory only and if changed to a value not supported",
            "the game will crash on start up. This value can be changed in game very simply.",
            "If you must change it then these are the valid values 0 -> 7",
            "but please leave it alone :P"
    })
    @Config.RangeInt(min = 0, max = 7)
    public static int radius = 3;

    @Config.Name("Show XRay overlay")
    @Config.Comment("This allows you hide or show the overlay in the top corner of the screen when XRay is enabled")
    public static boolean showOverlay = true;

    public enum HudCorner { TOP_LEFT, TOP_RIGHT }

    @Config.Name("HUD corner")
    @Config.Comment("Which top corner of the screen the overlay and the block legend are drawn in: TOP_LEFT or TOP_RIGHT")
    public static HudCorner hudCorner = HudCorner.TOP_LEFT;

    @Config.Name("HUD offset rows")
    @Config.Comment({
            "How many empty lines to leave above the overlay and the block legend, e.g. to make room for",
            "another mod's HUD or a minimap in the same corner"
    })
    @Config.RangeInt(min = 0, max = 30)
    public static int hudOffsetRows = 0;

    @Config.Name("Fading Affect")
    @Config.Comment({
            "By default the blocks will begin to fade out as you get further away, some may not like this as",
            "it can sometime causes things not to show. If you're a dirty cheater (lol) then you may want",
            "to disable this as you won't be able to see chests out of your range."
    })
    public static boolean shouldFade = true;

    @Config.Name("Outline thickness")
    @Config.Comment({
            "This allows you to set your own outline thickness, I find that 1.0 is perfect but others my",
            "think differently. The max is 5.0"
    })
    @Config.RangeDouble(min = 0.5, max = 5.0)
    public static double outlineThickness = 1f;

    @Config.Name("Outline shadow")
    @Config.Comment("Draws a dark edge around the outlines so they stay readable on any background")
    public static boolean outlineShadow = true;

    @Config.Name("Merge touching outlines")
    @Config.Comment("Touching full blocks of the same kind get one outline around them all instead of one per block")
    public static boolean mergeOutlines = true;

    @Config.Name("Show looked-at block name")
    @Config.Comment("Highlights the found blocks under your crosshair and shows their name, count and distance")
    public static boolean showTargetName = true;

    @Config.Name("Show block legend")
    @Config.Comment("Lists the blocks found around you, with their outline colour and how many there are")
    public static boolean showLegend = true;

    @Config.Name("Performance logging")
    @Config.Comment({
            "Writes a summary of scan and render timings to the log every few seconds while XRay is active.",
            "Only useful for debugging or comparing performance, leave it off otherwise."
    })
    public static boolean performanceLogging = false;
}
