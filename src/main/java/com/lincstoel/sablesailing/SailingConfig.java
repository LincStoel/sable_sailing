package com.lincstoel.sablesailing;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server config: the wind, how hard it pushes a sail, and how well hulls float, flood and hold their course. Client config:
 * whether to draw what is in hulls.
 */
public final class SailingConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec CLIENT_SPEC;

    /** How water gets into hulls and out again. */
    public enum Flooding {
        GRADUAL, INSTANT, OFF
    }

    public static final ModConfigSpec.DoubleValue MIN_WIND;
    public static final ModConfigSpec.DoubleValue MAX_WIND;
    public static final ModConfigSpec.DoubleValue SHIFT_MINUTES;
    public static final ModConfigSpec.DoubleValue SAIL_FORCE;
    public static final ModConfigSpec.DoubleValue SAIL_LEVER;
    public static final ModConfigSpec.DoubleValue HULL_LIFT;
    public static final ModConfigSpec.DoubleValue LATERAL_DRAG;
    public static final ModConfigSpec.DoubleValue LENGTHWISE_DRAG;
    public static final ModConfigSpec.DoubleValue FULL_DRAG_SPEED;
    public static final ModConfigSpec.EnumValue<Flooding> FLOODING;
    public static final ModConfigSpec.DoubleValue FLOOD_RATE;
    public static final ModConfigSpec.DoubleValue PUMP_RATE;
    public static final ModConfigSpec.IntValue MAX_SHIP_SIZE;
    public static final ModConfigSpec.IntValue MAX_SAVED_POSES;

    /** Only there on clients. */
    public static final ModConfigSpec.BooleanValue SHOW_HULLS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("wind");
        MIN_WIND = builder.comment("The gentlest the wind blows in clear weather, in blocks per second.")
                .defineInRange("minSpeed", 8.0, 0.0, 64.0);
        MAX_WIND = builder.comment("The hardest the wind blows in clear weather, in blocks per second. Rain and thunder add to it.")
                .defineInRange("maxSpeed", 32.0, 0.0, 64.0);
        SHIFT_MINUTES = builder.comment("Roughly how many minutes pass before the wind turns to a new direction and strength.")
                .defineInRange("shiftMinutes", 10.0, 0.1, 1440.0);
        builder.pop();
        builder.push("sails");
        SAIL_FORCE = builder.comment("How hard the wind pushes each sail block. Create's own symmetric sails drag at 1.75 on this scale.")
                .defineInRange("force", 1.0, 0.0, 100.0);
        SAIL_LEVER = builder.comment("How much the wind's push on a sail tips the ship forward or over, from 0 to 1. At 1 it does as much as it",
                        "would from up on the mast, which is enough to bury the bow of a ship that carries a lot of sail. At 0, it",
                        "does as little as if the push were on the ship's center of mass. It turns the ship just the same either way.")
                .defineInRange("lever", 0.25, 0.0, 1.0);
        builder.pop();
        builder.push("hulls");
        HULL_LIFT = builder.comment("How hard a block of air inside a hull pushes up under water. A solid block pushes at 1.0.")
                .defineInRange("lift", 1.0, 0.0, 100.0);
        LATERAL_DRAG = builder.comment("How hard water resists each block of the length of a keel, rudder or narrow hull moving sideways.",
                        "Sable's own drag on a block under water is 1.7 on this scale, whichever way it moves. With 0, keels do nothing",
                        "against slipping sideways.")
                .defineInRange("lateralDrag", 8.0, 0.0, 100.0);
        // Not down to nothing, as a ship that nothing slows down would be a hazard.
        LENGTHWISE_DRAG = builder.comment("How much of Sable's own drag is left on a keel or hull at least twice as long as wide while it moves",
                        "slowly along its length, either way. Stouter ones get less of the benefit. With 1, ships are as slow as in",
                        "Sable itself.")
                .defineInRange("lengthwiseDrag", 0.05, 0.01, 1.0);
        FULL_DRAG_SPEED = builder.comment("How fast such a ship has to go for all of Sable's drag to be back, in blocks per second. Up to there, it",
                        "grows along with the speed.")
                .defineInRange("fullDragSpeed", 30.0, 0.1, 1000.0);
        FLOODING = builder.comment("How water gets into a hull and out again.",
                        "GRADUAL: a bit at a time, at the rates below.",
                        "INSTANT: all at once, which is less work for the server and for players' computers. A hull dries out as",
                        "soon as its pumps can draw water faster than it comes in, and fills up as soon as they can't.",
                        "OFF: not at all. A hull that has been dry stays dry, even with a hole in it.")
                .defineEnum("flooding", Flooding.GRADUAL);
        FLOOD_RATE = builder.comment("How many blocks of water come in each second through an opening one block wide.")
                .defineInRange("floodRate", 2.0, 0.0, 1000.0);
        PUMP_RATE = builder.comment("How many blocks of water a Bilge Pump draws each second at 256 RPM.")
                .defineInRange("pumpRate", 32.0, 0.0, 10000.0);
        // Players are told the shape of a hull along with the chunk its pump is in, and are disconnected if a block there has
        // more than 2 MiB to say. At this size, a single hold as large as the ship takes about half of that.
        MAX_SHIP_SIZE = builder.comment("The largest ship that can hold air or have a keel, in blocks of the box around it, masts and all.")
                .defineInRange("maxShipSize", 4_000_000, 1000, 4_000_000);
        builder.pop();
        builder.push("statues");
        MAX_SAVED_POSES = builder.comment("How many poses each player may keep in a world's Saved Poses, so that no one fills the server's disk.")
                .defineInRange("maxSavedPoses", 100, 0, 10_000);
        builder.pop();
        SPEC = builder.build();

        builder = new ModConfigSpec.Builder();
        builder.push("hulls");
        SHOW_HULLS = builder.comment("Whether to keep the sea from showing inside hulls, and to draw the water that has got into them.",
                        "Turning it off saves some work for your computer. Ships float and flood just the same, and you can still",
                        "walk about in a dry hull, but it looks as full of water as the sea around it.")
                .define("showHulls", true);
        builder.pop();
        CLIENT_SPEC = builder.build();
    }

    private SailingConfig() {
    }
}
