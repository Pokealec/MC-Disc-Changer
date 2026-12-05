package com.example.discchanger;

import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.RecordItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JukeboxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/** A playable disc: opens a link on right click and grants an advancement. */
public class SecretDiscItem extends RecordItem {
    /** Length of sounds/secret_disc.ogg in ticks (20 per second). */
    private static final int LENGTH_TICKS = 160;

    public SecretDiscItem(Item.Properties properties) {
        super(15, DiscChangerMod.SECRET_SONG, properties, LENGTH_TICKS);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SecretLink.open());
        } else {
            award(player);
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockState state = context.getLevel().getBlockState(context.getClickedPos());
        boolean inserting = state.is(Blocks.JUKEBOX) && !state.getValue(JukeboxBlock.HAS_RECORD);
        InteractionResult result = super.useOn(context);
        if (inserting && !context.getLevel().isClientSide) award(context.getPlayer());
        return result;
    }

    private static void award(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        Advancement advancement = serverPlayer.server.getAdvancements()
                .getAdvancement(new ResourceLocation(DiscChangerMod.MODID, "rick_rolled"));
        if (advancement != null) serverPlayer.getAdvancements().award(advancement, "done");
    }
}
