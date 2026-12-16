package com.lincstoel.sablesailing;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config: the wind, how hard it pushes a sail, and how well hulls float and flood. */
public final class SailingConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue MIN_WIND;
    public static final ModConfigSpec.DoubleValue MAX_WIND;
    public static final ModConfigSpec.DoubleValue SHIFT_MINUTES;
    public static final ModConfigSpec.DoubleValue SAIL_FORCE;
    public static final ModConfigSpec.DoubleValue HULL_LIFT;
    public static final ModConfigSpec.DoubleValue FLOOD_RATE;
    public static final ModConfigSpec.DoubleValue PUMP_RATE;
    public static final ModConfigSpec.IntValue MAX_SHIP_SIZE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("wind");
        MIN_WIND = builder.comment("The gentlest the wind blows in clear weather, in blocks per second.")
                .defineInRange("minSpeed", 4.0, 0.0, 64.0);
        MAX_WIND = builder.comment("The hardest the wind blows in clear weather, in blocks per second. Rain and thunder add to it.")
                .defineInRange("maxSpeed", 12.0, 0.0, 64.0);
        SHIFT_MINUTES = builder.comment("Roughly how many minutes pass before the wind turns to a new direction and strength.")
                .defineInRange("shiftMinutes", 10.0, 0.1, 1440.0);
        builder.pop();
        builder.push("sails");
        SAIL_FORCE = builder.comment("How hard the wind pushes each sail block. Create's own symmetric sails drag at 1.75 on this scale.")
                .defineInRange("force", 1.0, 0.0, 100.0);
        builder.pop();
        builder.push("hulls");
        HULL_LIFT = builder.comment("How hard a block of air inside a hull pushes up under water. A solid block pushes at 1.0.")
                .defineInRange("lift", 1.0, 0.0, 100.0);
        FLOOD_RATE = builder.comment("How many blocks of water come in each second through an opening one block wide.")
                .defineInRange("floodRate", 2.0, 0.0, 1000.0);
        PUMP_RATE = builder.comment("How many blocks of water a Bilge Pump draws each second at 256 RPM.")
                .defineInRange("pumpRate", 32.0, 0.0, 10000.0);
        MAX_SHIP_SIZE = builder.comment("The largest ship that can hold air, in blocks of the box around it, masts and all.")
                .defineInRange("maxShipSize", 4_000_000, 1000, 100_000_000);
        builder.pop();
        SPEC = builder.build();
    }

    private SailingConfig() {
    }
}
