package com.example.discchanger;

import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Rarity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.common.crafting.CraftingHelper;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;

@Mod(DiscChangerMod.MODID)
public class DiscChangerMod {
    public static final String MODID = "discchanger";

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, MODID);

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MODID);

    public static final RegistryObject<SoundEvent> SECRET_FOUND = sound("secret_found");
    public static final RegistryObject<SoundEvent> SECRET_SONG = sound("secret_disc");

    private static RegistryObject<SoundEvent> sound(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MODID, name)));
    }

    public static final RegistryObject<Item> DISC_SWAPPER =
            ITEMS.register("disc_swapper", () -> new DiscSwapperItem(new Item.Properties().stacksTo(64)));

    /** Secret disc. Not part of the normal disc pool. */
    public static final RegistryObject<Item> RICKROLL =
            ITEMS.register("rickroll", () -> new SecretDiscItem(new Item.Properties().stacksTo(1).rarity(Rarity.RARE)));

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, MODID);

    public static final RegistryObject<RecipeSerializer<?>> SWAPPER_RECIPE =
            SERIALIZERS.register("disc_swapper", DiscSwapperRecipe.Serializer::new);

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final RegistryObject<CreativeModeTab> TAB = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.discchanger"))
                    .icon(() -> new ItemStack(DISC_SWAPPER.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(DISC_SWAPPER.get());
                        output.accept(RICKROLL.get());
                    })
                    .build());

    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MODID);

    public static final RegistryObject<Codec<DisabledDiscLoot>> REPLACE_DISABLED =
            LOOT_MODIFIERS.register("replace_disabled", () -> DisabledDiscLoot.CODEC);

    public DiscChangerMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        SOUNDS.register(bus);
        ITEMS.register(bus);
        SERIALIZERS.register(bus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, DiscConfig.SPEC);
        DiscBlacklist.registerGameRules();
        MinecraftForge.EVENT_BUS.addListener(DiscCommands::register);
        MinecraftForge.EVENT_BUS.addListener(DiscCommands::redirectOldNames);
        MinecraftForge.EVENT_BUS.addListener(DiscBlacklist::onServerStarted);
        DiscNetwork.register();
        bus.addListener(this::registerIngredient);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientHooks::init);
        TABS.register(bus);
        LOOT_MODIFIERS.register(bus);
    }

    private void registerIngredient(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.RECIPE_SERIALIZER)) {
            CraftingHelper.register(new ResourceLocation(MODID, "any_disc"), AnyDiscIngredient.Serializer.INSTANCE);
        }
    }
}
