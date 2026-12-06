package com.example.discchanger;

import net.minecraftforge.common.ForgeConfigSpec;

public final class DiscConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue ENABLED_BY_DEFAULT;
    public static final ForgeConfigSpec.BooleanValue SIMPLE_BY_DEFAULT;

    public static final ForgeConfigSpec.BooleanValue OP_ONLY_BY_DEFAULT;

    public static final ForgeConfigSpec.ConfigValue<String> APRIL_FOOLS_URL;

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
        OP_ONLY_BY_DEFAULT = builder
                .comment("Whether only operators may change disc settings. Everyone can still view them.",
                        "Applied the first time a world is loaded with this mod.")
                .define("operatorOnlyByDefault", false);
        APRIL_FOOLS_URL = builder
                .comment("Link opened by the Rickroll Disc on April 1st (autoplay is added).")
                .define("aprilFoolsLink", "https://www.youtube.com/watch?v=wpV-gGA4PSk");
        SPEC = builder.build();
    }

    private DiscConfig() {}
}
