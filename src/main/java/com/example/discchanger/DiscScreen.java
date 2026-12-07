package com.example.discchanger;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Client only. Stage 1: shows the settings, grouped by mod, with search and a list filter. */
final class DiscScreen extends Screen {
    private static final int ROW = 22;
    private static final int LEFT = 20;
    private static final String[] MODES = {"All", "Whitelist", "Blacklist"};

    private record Row(OpenScreenMessage.Mod mod, OpenScreenMessage.Disc disc, int white, int black) {}

    private final OpenScreenMessage data;
    private final Map<String, List<OpenScreenMessage.Disc>> discsByMod = new HashMap<>();
    private final Map<ResourceLocation, ItemStack> stacks = new HashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private List<Row> rows = new ArrayList<>();
    private EditBox search;
    private int mode;
    private double scroll;

    DiscScreen(OpenScreenMessage data) {
        super(Component.literal("Disc Settings (view only)"));
        this.data = data;
        for (OpenScreenMessage.Disc disc : data.discs) {
            discsByMod.computeIfAbsent(disc.mod(), key -> new ArrayList<>()).add(disc);
        }
        discsByMod.values().forEach(list -> list.sort(Comparator.comparing(
                OpenScreenMessage.Disc::label, String.CASE_INSENSITIVE_ORDER)));
        data.mods.sort(Comparator.comparing(OpenScreenMessage.Mod::name, String.CASE_INSENSITIVE_ORDER));
    }

    @Override
    protected void init() {
        String oldSearch = search == null ? "" : search.getValue();
        search = new EditBox(font, LEFT, 28, 170, 20, Component.literal("Search"));
        search.setHint(Component.literal("Search discs or mods"));
        search.setResponder(text -> {
            scroll = 0;
            rebuild();
        });
        addRenderableWidget(search);
        addRenderableWidget(Button.builder(modeText(), button -> {
            mode = (mode + 1) % MODES.length;
            button.setMessage(modeText());
            scroll = 0;
            rebuild();
        }).bounds(LEFT + 176, 28, 110, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .bounds(width / 2 - 50, height - 26, 100, 20).build());
        search.setValue(oldSearch);
        rebuild();
    }

    private Component modeText() {
        return Component.literal("Show: " + MODES[mode]);
    }

    private boolean searching() {
        return search != null && !search.getValue().trim().isEmpty();
    }

    private void rebuild() {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<Row> out = new ArrayList<>();
        for (OpenScreenMessage.Mod mod : data.mods) {
            List<OpenScreenMessage.Disc> all = discsByMod.getOrDefault(mod.id(), List.of());
            int black = (int) all.stream().filter(OpenScreenMessage.Disc::black).count();
            boolean modMatches = query.isEmpty() || mod.name().toLowerCase(Locale.ROOT).contains(query)
                    || mod.id().contains(query);
            List<OpenScreenMessage.Disc> shown = new ArrayList<>();
            for (OpenScreenMessage.Disc disc : all) {
                if (mode == 1 && disc.black()) continue;
                if (mode == 2 && !disc.black()) continue;
                if (modMatches || disc.label().toLowerCase(Locale.ROOT).contains(query)) shown.add(disc);
            }
            if (shown.isEmpty()) continue;
            out.add(new Row(mod, null, all.size() - black, black));
            if (expanded.contains(mod.id()) || !query.isEmpty()) {
                for (OpenScreenMessage.Disc disc : shown) out.add(new Row(mod, disc, 0, 0));
            }
        }
        rows = out;
        scroll = Math.min(scroll, maxScroll());
    }

    private int listTop() {
        return 78;
    }

    private int listBottom() {
        return height - 32;
    }

    private int listRight() {
        return width - LEFT;
    }

    private double maxScroll() {
        return Math.max(0, rows.size() * ROW - (listBottom() - listTop()));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - delta * ROW));
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (button == 0 && x >= LEFT && x < listRight() && y >= listTop() && y < listBottom()) {
            int index = (int) ((y - listTop() + scroll) / ROW);
            if (index >= 0 && index < rows.size() && rows.get(index).disc() == null && !searching()) {
                String id = rows.get(index).mod().id();
                if (!expanded.remove(id)) expanded.add(id);
                rebuild();
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        graphics.drawString(font, "Blacklist: " + (data.blacklistOn ? "on" : "off")
                + "    Simple mode: " + (data.simple ? "on" : "off")
                + "    Changes: " + (data.opOnly ? "operators only" : "everyone"), LEFT, 54, 0xAAAAAA);
        graphics.drawString(font, "Rickroll Disc chance: " + percent(data.secret)
                + (data.secret == DiscBlacklist.DEFAULT_SECRET_PERCENT ? "" : " (changed)")
                + "    Discs: " + data.discs.size() + "    Click a mod to open it", LEFT, 65, 0xAAAAAA);

        int top = listTop();
        int bottom = listBottom();
        int right = listRight();
        graphics.fill(LEFT - 2, top, right + 2, bottom, 0x80000000);
        graphics.enableScissor(LEFT, top, right, bottom);
        int y = top - (int) scroll;
        Row hovered = null;
        int hoveredY = 0;
        for (Row row : rows) {
            if (y + ROW > top && y < bottom) {
                boolean over = mouseX >= LEFT && mouseX < right && mouseY >= Math.max(y, top)
                        && mouseY < Math.min(y + ROW, bottom);
                if (over) {
                    graphics.fill(LEFT, y, right, y + ROW - 2, 0x30FFFFFF);
                    hovered = row;
                    hoveredY = y;
                }
                if (row.disc() == null) drawMod(graphics, row, y); else drawDisc(graphics, row.disc(), y);
            }
            y += ROW;
        }
        graphics.disableScissor();
        if (rows.isEmpty()) {
            graphics.drawCenteredString(font, "Nothing matches.", width / 2, top + 12, 0x999999);
        }
        double max = maxScroll();
        if (max > 0) {
            int view = bottom - top;
            int barHeight = Math.max(12, (int) (view * (double) view / (rows.size() * ROW)));
            int barY = top + (int) ((view - barHeight) * (scroll / max));
            graphics.fill(right + 3, barY, right + 6, barY + barHeight, 0xFFAAAAAA);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hovered != null) {
            String id = hovered.disc() == null ? hovered.mod().id() : hovered.disc().id().toString();
            graphics.renderTooltip(font, Component.literal(id), mouseX, mouseY);
        }
    }

    private void drawMod(GuiGraphics graphics, Row row, int y) {
        OpenScreenMessage.Mod mod = row.mod();
        boolean open = expanded.contains(mod.id()) || searching();
        graphics.drawString(font, open ? "v" : ">", LEFT + 4, y + 7, 0xAAAAAA);
        ModIcons.Logo logo = ModIcons.logo(mod.id());
        if (logo != null) {
            logo.draw(graphics, LEFT + 16, y + 2, 16);
        } else {
            graphics.renderItem(modFallback(mod), LEFT + 16, y + 2);
        }
        int x = listRight() - 6;
        x = right(graphics, mod.chance() < 0 ? "default" : percent(mod.chance()) + " each", 0x55FFFF, x, y);
        if (row.black() > 0) x = right(graphics, "B " + row.black(), 0xFF5555, x, y);
        if (row.white() > 0) x = right(graphics, "W " + row.white(), 0x55FF55, x, y);
        if (mod.disabled()) x = right(graphics, "disabled", 0xFF5555, x, y);
        graphics.drawString(font, font.plainSubstrByWidth(mod.name(), Math.max(20, x - (LEFT + 38))),
                LEFT + 38, y + 7, mod.disabled() ? 0xAA5555 : 0xFFFF55);
    }

    private void drawDisc(GuiGraphics graphics, OpenScreenMessage.Disc disc, int y) {
        graphics.renderItem(stack(disc), LEFT + 22, y + 2);
        int x = listRight() - 6;
        x = right(graphics, percent(disc.effective()) + (disc.chance() >= 0 ? " (set)" : ""), 0x55FFFF, x, y);
        if (disc.locked()) x = right(graphics, "locked", 0xAAAAAA, x, y);
        x = right(graphics, disc.black() ? "blacklist" : "whitelist", disc.black() ? 0xFF5555 : 0x55FF55, x, y);
        graphics.drawString(font, font.plainSubstrByWidth(disc.label(), Math.max(20, x - (LEFT + 44))),
                LEFT + 44, y + 7, 0xFFFFFF);
    }

    /** Draws text ending at xRight and returns where the next piece to its left should end. */
    private int right(GuiGraphics graphics, String text, int color, int xRight, int y) {
        int width = font.width(text);
        graphics.drawString(font, text, xRight - width, y + 7, color);
        return xRight - width - 8;
    }

    private ItemStack stack(OpenScreenMessage.Disc disc) {
        return stacks.computeIfAbsent(disc.id(), id -> new ItemStack(BuiltInRegistries.ITEM.get(id)));
    }

    /** Stand-in for a mod without a logo: its first disc. Minecraft gets a jukebox. */
    private ItemStack modFallback(OpenScreenMessage.Mod mod) {
        if (mod.id().equals("minecraft")) return new ItemStack(Items.JUKEBOX);
        List<OpenScreenMessage.Disc> list = discsByMod.getOrDefault(mod.id(), List.of());
        return list.isEmpty() ? new ItemStack(Items.JUKEBOX) : stack(list.get(0));
    }

    private static String percent(double value) {
        return BigDecimal.valueOf(value).setScale(4, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString() + "%";
    }
}
