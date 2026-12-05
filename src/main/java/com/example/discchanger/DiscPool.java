package com.example.discchanger;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;

import java.util.List;

/** The single definition of "music disc", shared by the recipe and the item. */
public final class DiscPool {
    private static final TagKey<Item> FORGE_DISCS = ItemTags.create(new ResourceLocation("forge", "music_discs"));
    private static final TagKey<Item> COMMON_DISCS = ItemTags.create(new ResourceLocation("c", "music_discs"));

    private DiscPool() {}

    public static boolean isDisc(ItemStack stack) {
        if (stack.isEmpty() || stack.is(DiscChangerMod.DISC_SWAPPER.get())
                || stack.is(DiscChangerMod.RICKROLL.get())) return false;
        return stack.is(ItemTags.MUSIC_DISCS)
                || stack.is(FORGE_DISCS)
                || stack.is(COMMON_DISCS)
                || stack.getItem() instanceof RecordItem;
    }

    /**
     * Every disc, each listed once. Uses Minecraft's own item registry: in some
     * modpacks Forge's ITEMS.getValues() comes back empty.
     */
    public static List<Item> all() {
        return BuiltInRegistries.ITEM.stream()
                .filter(item -> isDisc(new ItemStack(item)))
                .toList();
    }
}
