package com.example.discchanger;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Saved with the world and shared by all players. */
public class DiscBlacklist extends SavedData {
    public static GameRules.Key<GameRules.BooleanValue> RULE;
    public static GameRules.Key<GameRules.BooleanValue> SIMPLE;
    public static final double DEFAULT_SECRET_PERCENT = 0.005;
    /** Relative weight of a blacklisted disc in simple mode (whitelisted = 1). */
    private static final double SIMPLE_WEIGHT = 0.25;

    private final Set<String> discs = new TreeSet<>();
    private final Set<String> locked = new TreeSet<>();
    /** Percent chances set on individual discs. */
    private final Map<String, Double> overrides = new TreeMap<>();
    private double secretPercent = DEFAULT_SECRET_PERCENT;
    /** Percent chance for each disc of a mod, by mod ID. */
    private final Map<String, Double> modChances = new TreeMap<>();
    private final Set<String> disabledMods = new TreeSet<>();
    private boolean initialized = false;

    public static void registerGameRules() {
        RULE = GameRules.register("discBlacklist", GameRules.Category.MISC,
                GameRules.BooleanValue.create(true));
        SIMPLE = GameRules.register("discSimpleMode", GameRules.Category.MISC,
                GameRules.BooleanValue.create(true));
    }

    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        DiscBlacklist data = get(server);
        if (data.initialized) return;
        if (!DiscConfig.ENABLED_BY_DEFAULT.get()) server.getGameRules().getRule(RULE).set(false, server);
        if (!DiscConfig.SIMPLE_BY_DEFAULT.get()) server.getGameRules().getRule(SIMPLE).set(false, server);
        data.initialized = true;
        data.setDirty();
    }

    public static DiscBlacklist get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(DiscBlacklist::load, DiscBlacklist::new, "discchanger_blacklist");
    }

    private static DiscBlacklist load(CompoundTag tag) {
        DiscBlacklist data = new DiscBlacklist();
        ListTag list = tag.getList("Discs", Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) data.discs.add(list.getString(i));
        ListTag locks = tag.getList("Locked", Tag.TAG_STRING);
        for (int i = 0; i < locks.size(); i++) data.locked.add(locks.getString(i));
        CompoundTag chances = tag.getCompound("Overrides");
        for (String key : chances.getAllKeys()) data.overrides.put(key, chances.getDouble(key));
        if (tag.contains("SecretPercent")) data.secretPercent = tag.getDouble("SecretPercent");
        CompoundTag mods = tag.getCompound("ModChances");
        for (String key : mods.getAllKeys()) data.modChances.put(key, mods.getDouble(key));
        ListTag disabled = tag.getList("DisabledMods", Tag.TAG_STRING);
        for (int i = 0; i < disabled.size(); i++) data.disabledMods.add(disabled.getString(i));
        data.initialized = tag.getBoolean("Initialized");
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (String id : discs) list.add(StringTag.valueOf(id));
        tag.put("Discs", list);
        ListTag locks = new ListTag();
        for (String id : locked) locks.add(StringTag.valueOf(id));
        tag.put("Locked", locks);
        CompoundTag chances = new CompoundTag();
        overrides.forEach(chances::putDouble);
        tag.put("Overrides", chances);
        tag.putDouble("SecretPercent", secretPercent);
        CompoundTag mods = new CompoundTag();
        modChances.forEach(mods::putDouble);
        tag.put("ModChances", mods);
        ListTag disabled = new ListTag();
        for (String id : disabledMods) disabled.add(StringTag.valueOf(id));
        tag.put("DisabledMods", disabled);
        tag.putBoolean("Initialized", initialized);
        return tag;
    }

    private static String id(Item item) {
        return String.valueOf(ForgeRegistries.ITEMS.getKey(item));
    }

    /** Natural use: a disc locked to the whitelist is left alone. */
    public void add(Item item) {
        if (!locked.contains(id(item)) && discs.add(id(item))) setDirty();
    }

    /**
     * Command use. lock is TRUE to lock, FALSE to unlock, null for a plain move.
     * Returns false if a plain move was refused because the disc is locked elsewhere.
     */
    public boolean move(Item item, boolean toBlacklist, Boolean lock) {
        String id = id(item);
        if (lock == null && locked.contains(id) && discs.contains(id) != toBlacklist) return false;
        if (toBlacklist) discs.add(id); else discs.remove(id);
        if (Boolean.TRUE.equals(lock)) locked.add(id);
        if (Boolean.FALSE.equals(lock)) locked.remove(id);
        setDirty();
        return true;
    }

    public boolean contains(Item item) {
        return discs.contains(id(item));
    }

    public boolean isLocked(Item item) {
        return locked.contains(id(item));
    }

    public void clear() {
        discs.clear();
        locked.clear();
        setDirty();
    }

    /** Pass null to return the disc to the default chance. */
    public void setOverride(Item item, Double percent) {
        if (percent == null) overrides.remove(id(item)); else overrides.put(id(item), percent);
        setDirty();
    }

    public void clearOverrides() {
        overrides.clear();
        modChances.clear();
        secretPercent = DEFAULT_SECRET_PERCENT;
        setDirty();
    }

    public static String modId(Item item) {
        String id = id(item);
        return id.substring(0, id.indexOf(':'));
    }

    public Double getOverride(Item item) {
        return overrides.get(id(item));
    }

    public Double getModChance(String mod) {
        return modChances.get(mod);
    }

    public Set<String> configuredMods() {
        Set<String> mods = new TreeSet<>(modChances.keySet());
        mods.addAll(disabledMods);
        return mods;
    }

    /** Pass null to clear. Replaces any single-disc chances given for that mod. */
    public void setModChance(String mod, Double percent) {
        if (percent == null) {
            modChances.remove(mod);
        } else {
            modChances.put(mod, percent);
            overrides.keySet().removeIf(id -> id.startsWith(mod + ":"));
        }
        setDirty();
    }

    public boolean isModDisabled(String mod) {
        return disabledMods.contains(mod);
    }

    public void setModDisabled(String mod, boolean disabled) {
        if (disabled) disabledMods.add(mod); else disabledMods.remove(mod);
        setDirty();
    }

    public void resetAll() {
        clear();
        clearOverrides();
        disabledMods.clear();
        setDirty();
    }

    public double getSecretPercent() {
        return secretPercent;
    }

    public void setSecretPercent(double value) {
        secretPercent = value;
        setDirty();
    }

    /**
     * The chance of each disc, in the same order, adding up to 1 (or all 0).
     * Discs with a set percentage take it first. The rest share what is left:
     * whitelisted discs equally, and blacklisted discs only in simple mode.
     */
    public double[] odds(List<Item> items, boolean useBlacklist, boolean simple) {
        double[] result = new double[items.size()];
        double[] share = new double[items.size()];
        double fixed = 0;
        double shares = 0;
        for (int i = 0; i < result.length; i++) {
            Item item = items.get(i);
            if (disabledMods.contains(modId(item))) continue;
            Double set = overrides.containsKey(id(item)) ? overrides.get(id(item)) : modChances.get(modId(item));
            if (!useBlacklist) {
                share[i] = 1;
            } else if (set != null) {
                result[i] = set;
                fixed += result[i];
            } else {
                share[i] = contains(item) ? (simple ? SIMPLE_WEIGHT : 0) : 1;
            }
            shares += share[i];
        }
        double total = 0;
        for (int i = 0; i < result.length; i++) {
            if (share[i] > 0) result[i] = Math.max(0, 100 - fixed) * share[i] / shares;
            total += result[i];
        }
        // Scale so that a roll always lands on a disc.
        if (total > 0) for (int i = 0; i < result.length; i++) result[i] /= total;
        else Arrays.fill(result, 0);
        return result;
    }
}
