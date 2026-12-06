package com.example.discchanger;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.crafting.AbstractIngredient;
import net.minecraftforge.common.crafting.IIngredientSerializer;
import org.jetbrains.annotations.Nullable;

import java.util.stream.Stream;

/** Recipe ingredient: anything DiscPool considers a disc, plus the secret disc. */
public class AnyDiscIngredient extends AbstractIngredient {
    @Override
    public boolean test(@Nullable ItemStack stack) {
        return stack != null && (DiscPool.isDisc(stack) || stack.is(DiscChangerMod.RICKROLL.get()));
    }

    @Override
    public ItemStack[] getItems() {
        return Stream.concat(DiscPool.all().stream(), Stream.of(DiscChangerMod.RICKROLL.get()))
                .map(ItemStack::new).toArray(ItemStack[]::new);
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public boolean isSimple() {
        return false;
    }

    @Override
    public IIngredientSerializer<AnyDiscIngredient> getSerializer() {
        return Serializer.INSTANCE;
    }

    @Override
    public JsonElement toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("type", DiscChangerMod.MODID + ":any_disc");
        return json;
    }

    public static class Serializer implements IIngredientSerializer<AnyDiscIngredient> {
        public static final Serializer INSTANCE = new Serializer();

        @Override
        public AnyDiscIngredient parse(JsonObject json) {
            return new AnyDiscIngredient();
        }

        @Override
        public AnyDiscIngredient parse(FriendlyByteBuf buffer) {
            return new AnyDiscIngredient();
        }

        @Override
        public void write(FriendlyByteBuf buffer, AnyDiscIngredient ingredient) {
            // No data to sync.
        }
    }
}
