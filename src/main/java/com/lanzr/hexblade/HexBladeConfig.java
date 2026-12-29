package com.lanzr.hexblade;

import net.minecraftforge.common.ForgeConfigSpec;
import com.lanzr.hexblade.intent.IntentClock;
import com.mojang.logging.LogUtils;

public final class HexBladeConfig {
    static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.ConfigValue<Integer> MAX_ENERGY, THRESHOLD;
    private static final ForgeConfigSpec.ConfigValue<Double> REGEN, DRAIN;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("bladeIntent");
        MAX_ENERGY = builder.comment("Maximum shared Blade Intent, at least 5 points.").define("maxEnergy", 120);
        THRESHOLD = builder.comment("Release threshold, 1 to maxEnergy. The effective minimum is 5 points.")
                .define("activationThreshold", IntentClock.Rules.DEFAULT_THRESHOLD);
        REGEN = builder.comment("Points restored per second. Positive, up to three decimals.")
                .define("regenPerSecond", 0.1);
        DRAIN = builder.comment("Points spent per second during release. Positive, up to three decimals.")
                .define("drainPerSecond", 1.0);
        builder.pop();
        SPEC = builder.build();
    }

    public static IntentClock.Rules intentRules() {
        try {
            return IntentClock.Rules.of(MAX_ENERGY.get(), THRESHOLD.get(), REGEN.get(), DRAIN.get());
        } catch (IllegalArgumentException ex) {
            LogUtils.getLogger().warn("Invalid [bladeIntent], using defaults: {}", ex.getMessage());
            return IntentClock.Rules.DEFAULT;
        }
    }

    private HexBladeConfig() {}
}
