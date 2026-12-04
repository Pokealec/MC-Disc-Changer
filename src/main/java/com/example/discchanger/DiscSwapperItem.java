package com.example.discchanger;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

        List<Item> discs = DiscPool.all();
        if (discs.isEmpty()) return InteractionResultHolder.fail(held);

        ItemStack result = new ItemStack(discs.get(level.random.nextInt(discs.size())));
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7F, 1.0F);
        return InteractionResultHolder.consume(result);
    }
}
