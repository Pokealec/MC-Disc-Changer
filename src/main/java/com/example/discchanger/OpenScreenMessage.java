package com.example.discchanger;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/** Server to client: everything the settings screen shows. A chance of -1 means "default". */
public final class OpenScreenMessage {
    public record Mod(String id, String name, boolean disabled, double chance) {}

    public record Disc(ResourceLocation id, String label, String mod, boolean black, boolean locked,
                       double chance, double effective) {}

    public final boolean blacklistOn;
    public final boolean simple;
    public final boolean opOnly;
    public final boolean canChange;
    public final boolean isOp;
    public final double secret;
    public final List<Mod> mods;
    public final List<Disc> discs;
    /** What the last change said, and whether it was refused. Empty when nothing was changed. */
    public final String status;
    public final boolean error;
    /** Saved settings files, by name. */
    public final List<String> files;

    public OpenScreenMessage(boolean blacklistOn, boolean simple, boolean opOnly, boolean canChange,
                             boolean isOp, double secret, List<Mod> mods, List<Disc> discs,
                             String status, boolean error, List<String> files) {
        this.blacklistOn = blacklistOn;
        this.simple = simple;
        this.opOnly = opOnly;
        this.canChange = canChange;
        this.isOp = isOp;
        this.secret = secret;
        this.mods = mods;
        this.discs = discs;
        this.status = status;
        this.error = error;
        this.files = files;
    }

    /** Builds the current state, as seen by whoever ran the command. */
    public static OpenScreenMessage create(CommandSourceStack source) {
        return create(source, "", false);
    }

    public static OpenScreenMessage create(CommandSourceStack source, String status, boolean error) {
        MinecraftServer server = source.getServer();
        DiscBlacklist data = DiscBlacklist.get(server);
        boolean on = server.getGameRules().getBoolean(DiscBlacklist.RULE);
        boolean simple = server.getGameRules().getBoolean(DiscBlacklist.SIMPLE);
        boolean opOnly = server.getGameRules().getBoolean(DiscBlacklist.OP_ONLY);
        List<Item> all = DiscPool.all();
        double[] odds = data.odds(all, on, simple);
        // The secret disc is rolled first, so every other disc gets the rest.
        double rest = 1 - data.getSecretPercent() / 100;
        Map<String, String> names = new TreeMap<>();
        List<Disc> discs = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            Item item = all.get(i);
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            String name = DiscNames.modName(item);
            names.putIfAbsent(key.getNamespace(), name.equals("MC") ? "Minecraft (MC)" : name);
            Double set = data.getOverride(item);
            discs.add(new Disc(key, DiscNames.label(item, all), key.getNamespace(), data.contains(item),
                    data.isLocked(item), set == null ? -1 : set, odds[i] * 100 * rest));
        }
        List<Mod> mods = new ArrayList<>();
        names.forEach((id, name) -> {
            Double chance = data.getModChance(id);
            mods.add(new Mod(id, name, data.isModDisabled(id), chance == null ? -1 : chance));
        });
        return new OpenScreenMessage(on, simple, opOnly, source.hasPermission(2) || !opOnly,
                source.hasPermission(2), data.getSecretPercent(), mods, discs, status, error, DiscFiles.list());
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(blacklistOn);
        buf.writeBoolean(simple);
        buf.writeBoolean(opOnly);
        buf.writeBoolean(canChange);
        buf.writeBoolean(isOp);
        buf.writeDouble(secret);
        buf.writeVarInt(mods.size());
        for (Mod mod : mods) {
            buf.writeUtf(mod.id());
            buf.writeUtf(mod.name());
            buf.writeBoolean(mod.disabled());
            buf.writeDouble(mod.chance());
        }
        buf.writeVarInt(discs.size());
        for (Disc disc : discs) {
            buf.writeResourceLocation(disc.id());
            buf.writeUtf(disc.label());
            buf.writeUtf(disc.mod());
            buf.writeBoolean(disc.black());
            buf.writeBoolean(disc.locked());
            buf.writeDouble(disc.chance());
            buf.writeDouble(disc.effective());
        }
        buf.writeVarInt(files.size());
        for (String file : files) buf.writeUtf(file);
        buf.writeUtf(status, 1000);
        buf.writeBoolean(error);
    }

    public static OpenScreenMessage decode(FriendlyByteBuf buf) {
        boolean on = buf.readBoolean();
        boolean simple = buf.readBoolean();
        boolean opOnly = buf.readBoolean();
        boolean canChange = buf.readBoolean();
        boolean isOp = buf.readBoolean();
        double secret = buf.readDouble();
        int modCount = buf.readVarInt();
        List<Mod> mods = new ArrayList<>();
        for (int i = 0; i < modCount; i++) {
            mods.add(new Mod(buf.readUtf(), buf.readUtf(), buf.readBoolean(), buf.readDouble()));
        }
        int discCount = buf.readVarInt();
        List<Disc> discs = new ArrayList<>();
        for (int i = 0; i < discCount; i++) {
            discs.add(new Disc(buf.readResourceLocation(), buf.readUtf(), buf.readUtf(), buf.readBoolean(),
                    buf.readBoolean(), buf.readDouble(), buf.readDouble()));
        }
        int fileCount = buf.readVarInt();
        List<String> files = new ArrayList<>();
        for (int i = 0; i < fileCount; i++) files.add(buf.readUtf());
        String status = buf.readUtf(1000);
        boolean error = buf.readBoolean();
        return new OpenScreenMessage(on, simple, opOnly, canChange, isOp, secret, mods, discs, status, error, files);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() ->
                DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHooks.open(this)));
        context.get().setPacketHandled(true);
    }
}
