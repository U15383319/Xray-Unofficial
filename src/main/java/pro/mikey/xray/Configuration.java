package pro.mikey.xray;

import net.minecraftforge.common.ForgeConfigSpec;

public class Configuration
{
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public static final General general = new General();
    public static final Store store = new Store();

    public enum HudCorner { TOP_LEFT, TOP_RIGHT }

    public static class General {
        public final ForgeConfigSpec.BooleanValue showOverlay;
        public final ForgeConfigSpec.EnumValue<HudCorner> hudCorner;
        public final ForgeConfigSpec.IntValue hudOffsetRows;
        public final ForgeConfigSpec.DoubleValue outlineThickness;
        public final ForgeConfigSpec.BooleanValue outlineShadow;
        public final ForgeConfigSpec.BooleanValue mergeOutlines;
        public final ForgeConfigSpec.BooleanValue showTargetName;
        public final ForgeConfigSpec.BooleanValue showLegend;
        public final ForgeConfigSpec.BooleanValue performanceLogging;

        General() {
            BUILDER.push("general");

            showOverlay = BUILDER
                    .comment("This allows you hide or show the overlay in the top corner of the screen when XRay is enabled")
                    .define("showOverlay", true);

            hudCorner = BUILDER
                    .comment("Which top corner of the screen the overlay and the block legend are drawn in: TOP_LEFT or TOP_RIGHT")
                    .defineEnum("hudCorner", HudCorner.TOP_LEFT);

            hudOffsetRows = BUILDER
                    .comment("How many empty lines to leave above the overlay and the block legend, e.g. to make room for",
                            "another mod's HUD or a minimap in the same corner")
                    .defineInRange("hudOffsetRows", 0, 0, 30);

            outlineThickness = BUILDER
                    .comment("This allows you to set your own outline thickness, I find that 1.0 is perfect but others my",
                            "think differently. The max is 5.0")
                    .defineInRange("outlineThickness", 1.0, 1.0, 5.0);

            outlineShadow = BUILDER
                    .comment("Draws a dark edge around the outlines so they stay readable on any background")
                    .define("outlineShadow", true);

            mergeOutlines = BUILDER
                    .comment("Touching full blocks of the same kind get one outline around them all instead of one per block")
                    .define("mergeOutlines", true);

            showTargetName = BUILDER
                    .comment("Highlights the found blocks under your crosshair and shows their name, count and distance")
                    .define("showTargetName", true);

            showLegend = BUILDER
                    .comment("Lists the blocks found around you, with their outline colour and how many there are")
                    .define("showLegend", true);

            performanceLogging = BUILDER
                    .comment("Writes a summary of scan and render timings to the log every few seconds while XRay is active.",
                            "Only useful for debugging or comparing performance, leave it off otherwise.")
                    .define("performanceLogging", false);

            BUILDER.pop();
        }
    }

    public static class Store {
        public final ForgeConfigSpec.IntValue radius;
        public final ForgeConfigSpec.BooleanValue lavaActive;

        Store() {
            BUILDER.comment("DO NOT TOUCH!").push("store");

            radius = BUILDER
                    .comment("DO NOT TOUCH!",
                            "This setting is for memory only and if changed to a value not supported",
                            "the game will crash on start up. This value can be changed in game very simply.",
                            "If you must change it then these are the valid values 0 -> 7",
                            "but please leave it alone :P")
                    .defineInRange("radius", 3, 0, 9);

            lavaActive = BUILDER
                    .comment("Memory value for if you're currently wanting Lava to be rendered into the mix")
                    .define("lavaActive", false);

            BUILDER.pop();
        }
    }

    public static final ForgeConfigSpec SPEC = BUILDER.build();
}
