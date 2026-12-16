package com.lincstoel.sablesailing;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config: how hard the wind blows, how often it shifts and how hard it pushes a sail. */
public final class SailingConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue MIN_WIND;
    public static final ModConfigSpec.DoubleValue MAX_WIND;
    public static final ModConfigSpec.DoubleValue SHIFT_MINUTES;
    public static final ModConfigSpec.DoubleValue SAIL_FORCE;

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
        SPEC = builder.build();
    }

    private SailingConfig() {
    }
}
