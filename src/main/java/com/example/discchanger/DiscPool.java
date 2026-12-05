package com.example.discchanger;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

    private static final String[] VANILLA = {"13", "cat", "blocks", "chirp", "far", "mall", "mellohi",
            "stal", "strad", "ward", "11", "wait", "otherside", "5", "pigstep", "relic"};

    /**
     * Every disc, each listed once. Combines the registry search with direct tag
     * lookups and the vanilla disc IDs, so one failing source can't empty the pool.
     */
    public static List<Item> all() {
        Set<Item> found = new LinkedHashSet<>(searchRegistry());
        for (TagKey<Item> tag : List.of(ItemTags.MUSIC_DISCS, FORGE_DISCS, COMMON_DISCS)) {
            for (Holder<Item> holder : BuiltInRegistries.ITEM.getTagOrEmpty(tag)) found.add(holder.value());
        }
        for (String name : VANILLA) {
            BuiltInRegistries.ITEM.getOptional(new ResourceLocation("music_disc_" + name)).ifPresent(found::add);
        }
        found.remove(DiscChangerMod.DISC_SWAPPER.get());
        found.remove(DiscChangerMod.RICKROLL.get());
        return List.copyOf(found);
    }

    private static List<Item> searchRegistry() {
        return ForgeRegistries.ITEMS.getValues().stream()
                .filter(item -> isDisc(new ItemStack(item)))
                .toList();
    }

    /** Non-null if the registry search is failing and only the fallbacks are working. */
    public static String problem() {
        if (!searchRegistry().isEmpty()) return null;
        long records = ForgeRegistries.ITEMS.getValues().stream()
                .filter(item -> item instanceof RecordItem).count();
        return "Disc search problem: items=" + ForgeRegistries.ITEMS.getValues().size()
                + ", builtin=" + BuiltInRegistries.ITEM.stream().count()
                + ", records=" + records + ", fallback=" + all().size();
    }
}
