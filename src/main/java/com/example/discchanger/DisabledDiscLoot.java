package com.example.discchanger;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

/** Swaps loot discs from disabled mods for Disc Swappers. */
public class DisabledDiscLoot extends LootModifier {
    public static final Codec<DisabledDiscLoot> CODEC = RecordCodecBuilder.create(
            instance -> codecStart(instance).apply(instance, DisabledDiscLoot::new));

    public DisabledDiscLoot(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        DiscBlacklist data = DiscBlacklist.get(context.getLevel().getServer());
        for (int i = 0; i < loot.size(); i++) {
            ItemStack stack = loot.get(i);
            if (DiscPool.isDisc(stack) && data.isModDisabled(DiscBlacklist.modId(stack.getItem()))) {
                loot.set(i, new ItemStack(DiscChangerMod.DISC_SWAPPER.get(), stack.getCount()));
            }
        }
        return loot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
