package com.example.discchanger;

import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

public class DiscSwapperItem extends Item {
    public DiscSwapperItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        // The server picks the disc; the client just swings the arm.
        if (level.isClientSide) return InteractionResultHolder.success(held);

        boolean secret = level.random.nextDouble() * 100.0
                < DiscBlacklist.get(level.getServer()).getSecretPercent();
        Item disc = secret ? DiscChangerMod.RICKROLL.get() : pick(DiscPool.all(), level, level.random);
        if (disc == null) {
            player.displayClientMessage(Component.literal(
                    "No discs available. Use /disc blacklist clear to reset."), true);
            return InteractionResultHolder.fail(held);
        }

        ItemStack result = new ItemStack(disc);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                secret ? DiscChangerMod.SECRET_FOUND.get() : SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, 0.7F, 1.0F);

        // Last one in the stack: the disc takes its place in the hand.
        if (held.getCount() == 1) return InteractionResultHolder.consume(result);

        held.shrink(1);
        if (!player.getInventory().add(result)) player.drop(result, false);
        return InteractionResultHolder.consume(held);
    }

    /** Returns null if there is nothing that may be given. */
    private static Item pick(List<Item> discs, Level level, RandomSource random) {
        double[] odds = DiscBlacklist.get(level.getServer()).odds(discs,
                level.getGameRules().getBoolean(DiscBlacklist.RULE),
                level.getGameRules().getBoolean(DiscBlacklist.SIMPLE));
        double roll = random.nextDouble();
        Item last = null;
        for (int i = 0; i < odds.length; i++) {
            if (odds[i] <= 0) continue;
            last = discs.get(i);
            roll -= odds[i];
            if (roll < 0) break;
        }
        return last;
    }
}
