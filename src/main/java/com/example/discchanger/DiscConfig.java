package com.example.discchanger;

import net.minecraftforge.common.ForgeConfigSpec;

public final class DiscConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED_BY_DEFAULT;
    public static final ForgeConfigSpec.BooleanValue SIMPLE_BY_DEFAULT;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        ENABLED_BY_DEFAULT = builder
                .comment("Whether the disc blacklist starts enabled in a world.",
                        "Applied the first time a world is loaded with this mod.")
                .define("blacklistEnabledByDefault", true);
        SIMPLE_BY_DEFAULT = builder
                .comment("Simple mode: blacklisted discs are less likely instead of never rolled.",
                        "Recommended if you don't want to worry about discs too much.",
                        "Turns off in a world once disc settings are changed by command.",
                        "Applied the first time a world is loaded with this mod.")
                .define("simpleModeByDefault", true);
        SPEC = builder.build();
    }

    private DiscConfig() {}
}
