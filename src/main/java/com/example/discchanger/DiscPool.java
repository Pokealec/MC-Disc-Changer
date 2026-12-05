package com.example.discchanger;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraftforge.registries.ForgeRegistries;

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

    /** Every registered disc, each listed once. Read live so tag reloads are respected. */
    public static List<Item> all() {
        return ForgeRegistries.ITEMS.getValues().stream()
                .filter(item -> isDisc(new ItemStack(item)))
                .toList();
    }
}
