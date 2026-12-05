package com.example.discchanger;

import com.google.gson.JsonObject;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.server.ServerLifecycleHooks;

/** A normal shaped recipe that adds the used disc to the blacklist. */
public class DiscSwapperRecipe extends ShapedRecipe {
    public DiscSwapperRecipe(ShapedRecipe base) {
        super(base.getId(), base.getGroup(), base.category(), base.getWidth(), base.getHeight(),
                base.getIngredients(), base.getResultItem(RegistryAccess.EMPTY), base.showNotification());
    }

    /** Called once each time a craft is actually taken, before ingredients are used up. */
    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingContainer grid) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null && server.isSameThread()) {
            for (int slot = 0; slot < grid.getContainerSize(); slot++) {
                ItemStack stack = grid.getItem(slot);
                if (DiscPool.isDisc(stack)) DiscBlacklist.get(server).add(stack.getItem());
            }
        }
        return super.getRemainingItems(grid);
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return DiscChangerMod.SWAPPER_RECIPE.get();
    }

    public static class Serializer implements RecipeSerializer<DiscSwapperRecipe> {
        @Override
        public DiscSwapperRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new DiscSwapperRecipe(RecipeSerializer.SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public DiscSwapperRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new DiscSwapperRecipe(RecipeSerializer.SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, DiscSwapperRecipe recipe) {
            RecipeSerializer.SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
