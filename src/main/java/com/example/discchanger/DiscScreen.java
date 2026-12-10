package com.example.discchanger;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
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

/**
 * Client only. Settings grouped by mod, with search, a list filter and (when allowed) editing.
 * Every change is sent to the server as a /disc command, and the server answers with fresh data.
 */
final class DiscScreen extends Screen {
    private static final int ROW = 22;
    private static final int LEFT = 20;
    private static final String[] MODES = {"All", "Whitelist", "Blacklist"};

    private record Row(OpenScreenMessage.Mod mod, OpenScreenMessage.Disc disc, int white, int black) {}

    private interface CellAction {
        void run(Cell cell, int rowY);
    }

    /** A clickable box drawn inside a list row. */
    private record Cell(int x, int width, String text, int color, String tip, CellAction action) {}

    private OpenScreenMessage data;
    private final Map<String, List<OpenScreenMessage.Disc>> discsByMod = new HashMap<>();
    private final Map<ResourceLocation, ItemStack> stacks = new HashMap<>();
    private final Set<String> expanded = new HashSet<>();
    private List<Row> rows = new ArrayList<>();
    private EditBox search;
    private EditBox chanceBox;
    /** What the chance box is editing: "secret", "mod:<id>" or "disc:<id>". Null when closed. */
    private String editing;
    private int mode;
    private double scroll;
    private boolean dragging;
    private String status = "";
    private boolean statusError;
    private long statusUntil;

    DiscScreen(OpenScreenMessage data) {
        super(Component.literal("Disc Settings"));
        load(data);
    }

    OpenScreenMessage data() {
        return data;
    }

    private void setStatus(String text, boolean isError) {
        status = text;
        statusError = isError;
        statusUntil = System.currentTimeMillis() + (isError ? 7000 : 4000);
    }

    private void load(OpenScreenMessage message) {
        data = message;
        discsByMod.clear();
        for (OpenScreenMessage.Disc disc : data.discs) {
            discsByMod.computeIfAbsent(disc.mod(), key -> new ArrayList<>()).add(disc);
        }
        discsByMod.values().forEach(list -> list.sort(Comparator.comparing(
                OpenScreenMessage.Disc::label, String.CASE_INSENSITIVE_ORDER)));
        data.mods.sort(Comparator.comparing(OpenScreenMessage.Mod::name, String.CASE_INSENSITIVE_ORDER));
    }

    /** New data from the server. Search, scroll and opened mods stay as they were. */
    void update(OpenScreenMessage message) {
        load(message);
        setStatus(message.status, message.error);
        init(minecraft, width, height);
    }

    @Override
    protected void init() {
        String oldSearch = search == null ? "" : search.getValue();
        editing = null;
        search = new EditBox(font, LEFT, 22, 170, 18, Component.literal("Search"));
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
        }).bounds(LEFT + 176, 21, 100, 20).build());

        chanceBox = new EditBox(font, 0, 0, 60, ROW - 4, Component.literal("Chance"));
        chanceBox.setMaxLength(9);
        chanceBox.setFilter(text -> text.matches("[0-9.]*"));
        chanceBox.visible = false;
        addWidget(chanceBox);

        int y = 44;
        Button blacklist = addRenderableWidget(Button.builder(
                Component.literal("Blacklist: " + (data.blacklistOn ? "on" : "off")),
                button -> send("disc blacklist " + (data.blacklistOn ? "off" : "on")))
                .bounds(LEFT, y, 100, 20).build());
        blacklist.active = data.canChange;
        Button changes = addRenderableWidget(Button.builder(
                Component.literal("Changes: " + (data.opOnly ? "operators" : "everyone")),
                button -> send("disc permissions " + (data.opOnly ? "everyone" : "operators")))
                .bounds(LEFT + 106, y, 120, 20).build());
        changes.active = data.isOp;
        Button secret = addRenderableWidget(Button.builder(
                Component.literal("Secret disc: " + percent(data.secret)), button ->
                        startEdit("secret", button.getX(), button.getY() + 1, button.getWidth(), data.secret))
                .bounds(LEFT + 232, y, 150, 20).build());
        secret.active = data.canChange;

        int gap = 4;
        int buttonWidth = Math.max(40, Math.min(90, (width - 2 * LEFT - 7 * gap) / 8));
        int x = (width - (8 * buttonWidth + 7 * gap)) / 2;
        int bottom = height - 26;
        Button undo = addRenderableWidget(Button.builder(Component.literal("Undo"), b -> send("disc undo"))
                .bounds(x, bottom, buttonWidth, 20).build());
        Button chances = addRenderableWidget(Button.builder(Component.literal("Clear %"), b -> send("disc clearodds"))
                .bounds(x + (buttonWidth + gap), bottom, buttonWidth, 20).build());
        Button reset = addRenderableWidget(Button.builder(Component.literal("Reset"), b -> confirmReset(false))
                .bounds(x + 2 * (buttonWidth + gap), bottom, buttonWidth, 20).build());
        Button simple = addRenderableWidget(Button.builder(Component.literal("Reset simple"), b -> confirmReset(true))
                .bounds(x + 3 * (buttonWidth + gap), bottom, buttonWidth, 20).build());
        Button unlock = addRenderableWidget(Button.builder(Component.literal("Unlock all"), b -> send("disc unlock"))
                .bounds(x + 5 * (buttonWidth + gap), bottom, buttonWidth, 20).build());
        Button lock = addRenderableWidget(Button.builder(Component.literal("Lock all"), b -> send("disc lock"))
                .bounds(x + 4 * (buttonWidth + gap), bottom, buttonWidth, 20).build());
        undo.active = chances.active = reset.active = simple.active = unlock.active = lock.active = data.canChange;
        addRenderableWidget(Button.builder(Component.literal("Files..."), b -> minecraft.setScreen(new FilesScreen(this)))
                .bounds(x + 6 * (buttonWidth + gap), bottom, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(x + 7 * (buttonWidth + gap), bottom, buttonWidth, 20).build());

        search.setValue(oldSearch);
        rebuild();
    }

    private Component modeText() {
        return Component.literal("Show: " + MODES[mode]);
    }

    private boolean searching() {
        return search != null && !search.getValue().trim().isEmpty();
    }

    // ---- sending changes ----

    private void send(String command) {
        DiscNetwork.CHANNEL.sendToServer(new CommandMessage(command));
    }

    private void confirmReset(boolean simple) {
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) send(simple ? "disc simple" : "disc reset");
        }, Component.literal(simple ? "Reset to simple mode?" : "Reset all disc settings?"),
                Component.literal("Lists, locks, chances and mod settings go back to the defaults. "
                        + "Undo brings them back.")));
    }

    // ---- chance editing ----

    private void startEdit(String target, int x, int y, int boxWidth, double current) {
        editing = target;
        chanceBox.setX(x);
        chanceBox.setY(y);
        chanceBox.setWidth(Math.max(60, boxWidth));
        chanceBox.setValue(current < 0 ? "" : BigDecimal.valueOf(current).stripTrailingZeros().toPlainString());
        chanceBox.visible = true;
        setFocused(chanceBox);
        chanceBox.setFocused(true);
    }

    private void endEdit() {
        editing = null;
        chanceBox.visible = false;
        chanceBox.setFocused(false);
        setFocused(null);
    }

    /** An empty box means "back to the default". */
    private void commitEdit() {
        String text = chanceBox.getValue().trim();
        if (!text.isEmpty() && !text.matches("\\d*\\.?\\d+|\\d+\\.")) {
            setStatus("That is not a number. Type something like 5 or 0.25.", true);
            return;
        }
        String value = text.isEmpty() ? "clear" : text;
        String target = editing;
        if (target.equals("secret")) send("disc rickroll " + value);
        else if (target.startsWith("mod:")) send("disc mod " + target.substring(4) + " " + value);
        else send("disc " + target.substring(5) + " " + value);
        endEdit();
    }

    // ---- list ----

    private void rebuild() {
        if (chanceBox != null && editing != null) endEdit();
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
        return 82;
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

    private int barHeight() {
        int view = listBottom() - listTop();
        return Math.max(12, (int) (view * (double) view / Math.max(1, rows.size() * ROW)));
    }

    /** Moves the list so the scrollbar's middle follows the mouse. */
    private void dragTo(double y) {
        double track = (listBottom() - listTop()) - barHeight();
        if (track <= 0) return;
        double fraction = (y - listTop() - barHeight() / 2.0) / track;
        scroll = Math.max(0, Math.min(maxScroll(), fraction * maxScroll()));
    }

    // ---- cells ----

    /** Adds a cell ending at xRight, returning where the next cell to its left should end. */
    private int add(List<Cell> cells, int xRight, int minWidth, String text, int color, String tip, CellAction action) {
        int w = Math.max(minWidth, font.width(text) + 10);
        cells.add(new Cell(xRight - w, w, text, color, tip, action));
        return xRight - w - 4;
    }

    /** The clickable boxes of a row, right to left. Empty when the player can't change settings. */
    private List<Cell> cellsFor(Row row) {
        List<Cell> cells = new ArrayList<>();
        if (!data.canChange) return cells;
        int x = listRight() - 6;
        if (row.disc() == null) {
            OpenScreenMessage.Mod mod = row.mod();
            x = add(cells, x, 70, mod.chance() < 0 ? "default" : percent(mod.chance()) + " each", 0x55FFFF,
                    "Chance of each disc from this mod. Click to type one; leave empty for the default.",
                    (cell, y) -> startEdit("mod:" + mod.id(), cell.x(), y + 2, cell.width(), mod.chance()));
            x = add(cells, x, 56, mod.disabled() ? "disabled" : "enabled", mod.disabled() ? 0xFF5555 : 0x55FF55,
                    "Click to " + (mod.disabled() ? "enable" : "disable") + " this mod's discs.",
                    (cell, y) -> send("disc mod " + mod.id() + (mod.disabled() ? " enable" : " disable")));
            x = add(cells, x, 36, "All B", 0xFF5555,
                    "Blacklist every disc of this mod. Locked discs stay.",
                    (cell, y) -> send("disc mod " + mod.id() + " blacklist"));
            x = add(cells, x, 36, "All W", 0x55FF55,
                    "Whitelist every disc of this mod. Locked discs stay.",
                    (cell, y) -> send("disc mod " + mod.id() + " whitelist"));
            List<OpenScreenMessage.Disc> modDiscs = discsByMod.getOrDefault(mod.id(), List.of());
            long lockedCount = modDiscs.stream().filter(OpenScreenMessage.Disc::locked).count();
            if (modDiscs.size() - lockedCount > 0) {
                x = add(cells, x, 36, "Lock", 0xAAAAAA,
                        "Lock the " + (modDiscs.size() - lockedCount) + " unlocked disc(s) of this mod to their lists.",
                        (cell, y) -> send("disc mod " + mod.id() + " lock"));
            }
            if (lockedCount > 0) {
                add(cells, x, 44, "Unlock", 0xFFFFFF,
                        "Unlock the " + lockedCount + " locked disc(s) of this mod.",
                        (cell, y) -> send("disc mod " + mod.id() + " unlock"));
            }
        } else {
            OpenScreenMessage.Disc disc = row.disc();
            String id = disc.id().toString();
            x = add(cells, x, 64, percent(disc.effective()) + (disc.chance() >= 0 ? "*" : ""),
                    disc.chance() >= 0 ? 0xFFFF55 : 0x55FFFF,
                    "Chance per use" + (disc.chance() >= 0 ? " (set by you)" : "")
                            + ". Click to type one; leave empty for the default.",
                    (cell, y) -> startEdit("disc:" + id, cell.x(), y + 2, cell.width(), disc.chance()));
            String list = disc.black() ? "blacklist" : "whitelist";
            x = add(cells, x, 44, disc.locked() ? "locked" : "lock", disc.locked() ? 0xFFFFFF : 0xAAAAAA,
                    "Locked discs stay on their list, even when crafting. Click to "
                            + (disc.locked() ? "unlock." : "lock."),
                    (cell, y) -> send("disc " + list + " " + id + (disc.locked() ? " :flow" : " :stay")));
            add(cells, x, 64, list, disc.black() ? 0xFF5555 : 0x55FF55,
                    "Click to move to the " + (disc.black() ? "whitelist." : "blacklist."),
                    (cell, y) -> send("disc " + (disc.black() ? "whitelist " : "blacklist ") + id));
        }
        return cells;
    }

    // ---- input ----

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (editing != null) endEdit();
        scroll = Math.max(0, Math.min(maxScroll(), scroll - delta * ROW));
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (dragging) {
            dragTo(y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        dragging = false;
        return super.mouseReleased(x, y, button);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (editing != null && chanceBox.isMouseOver(x, y)) return super.mouseClicked(x, y, button);
        if (editing != null) endEdit();
        if (button == 0 && maxScroll() > 0 && x >= listRight() + 1 && x <= listRight() + 13
                && y >= listTop() && y < listBottom()) {
            dragging = true;
            dragTo(y);
            return true;
        }
        if (button == 0 && x >= LEFT && x < listRight() && y >= listTop() && y < listBottom()) {
            int index = (int) ((y - listTop() + scroll) / ROW);
            if (index >= 0 && index < rows.size()) {
                Row row = rows.get(index);
                int rowY = listTop() - (int) scroll + index * ROW;
                for (Cell cell : cellsFor(row)) {
                    if (x >= cell.x() && x < cell.x() + cell.width()) {
                        cell.action().run(cell, rowY);
                        return true;
                    }
                }
                if (row.disc() == null && !searching()) {
                    String id = row.mod().id();
                    if (!expanded.remove(id)) expanded.add(id);
                    rebuild();
                    return true;
                }
            }
        }
        boolean handled = super.mouseClicked(x, y, button);
        // Clicking a button gives it focus, so give it back to the box that button just opened.
        if (editing != null) {
            setFocused(chanceBox);
            chanceBox.setFocused(true);
        }
        return handled;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (editing != null) {
            if (key == 257 || key == 335) {
                commitEdit();
                return true;
            }
            if (key == 256) {
                endEdit();
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- drawing ----

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, data.canChange ? "Disc Settings" : "Disc Settings (view only)",
                width / 2, 8, 0xFFFFFF);
        if (!status.isEmpty() && System.currentTimeMillis() < statusUntil) {
            graphics.drawString(font, font.plainSubstrByWidth(status, width - 2 * LEFT), LEFT, 69,
                    statusError ? 0xFF5555 : 0x55FF55);
        } else {
            graphics.drawString(font, "Simple mode: " + (data.simple ? "on" : "off")
                    + " (turns off when you change settings)    Discs: " + data.discs.size()
                    + "    Click a mod to open it", LEFT, 69, 0xAAAAAA);
        }

        int top = listTop();
        int bottom = listBottom();
        int right = listRight();
        graphics.fill(LEFT - 2, top, right + 2, bottom, 0x80000000);
        graphics.enableScissor(LEFT, top, right, bottom);
        int y = top - (int) scroll;
        Row hovered = null;
        Cell hoveredCell = null;
        for (Row row : rows) {
            if (y + ROW > top && y < bottom) {
                boolean over = mouseX >= LEFT && mouseX < right && mouseY >= Math.max(y, top)
                        && mouseY < Math.min(y + ROW, bottom);
                if (over) {
                    graphics.fill(LEFT, y, right, y + ROW - 2, 0x30FFFFFF);
                    hovered = row;
                }
                List<Cell> cells = cellsFor(row);
                for (Cell cell : cells) {
                    boolean onCell = over && mouseX >= cell.x() && mouseX < cell.x() + cell.width();
                    if (onCell) hoveredCell = cell;
                    graphics.fill(cell.x(), y + 2, cell.x() + cell.width(), y + ROW - 4,
                            onCell ? 0x70FFFFFF : 0x40FFFFFF);
                    graphics.drawString(font, cell.text(), cell.x() + (cell.width() - font.width(cell.text())) / 2,
                            y + 7, cell.color());
                }
                if (row.disc() == null) drawMod(graphics, row, y, cells); else drawDisc(graphics, row.disc(), y, cells);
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
            int barHeight = barHeight();
            int barY = top + (int) ((view - barHeight) * (scroll / max));
            graphics.fill(right + 3, top, right + 10, bottom, 0x60000000);
            graphics.fill(right + 3, barY, right + 10, barY + barHeight, dragging ? 0xFFFFFFFF : 0xFFAAAAAA);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (editing != null) chanceBox.render(graphics, mouseX, mouseY, partialTick);
        if (editing == null) {
            if (hoveredCell != null) {
                graphics.renderTooltip(font, font.split(Component.literal(hoveredCell.tip()), 200), mouseX, mouseY);
            } else if (hovered != null) {
                String id = hovered.disc() == null ? hovered.mod().id() : hovered.disc().id().toString();
                graphics.renderTooltip(font, Component.literal(id), mouseX, mouseY);
            }
        }
    }

    private void drawMod(GuiGraphics graphics, Row row, int y, List<Cell> cells) {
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
        if (cells.isEmpty()) {
            x = right(graphics, mod.chance() < 0 ? "default" : percent(mod.chance()) + " each", 0x55FFFF, x, y);
        } else {
            x = cells.get(cells.size() - 1).x() - 8;
        }
        x = right(graphics, effectiveSummary(mod), 0x88CCCC, x, y);
        if (row.black() > 0) x = right(graphics, "B " + row.black(), 0xFF5555, x, y);
        if (row.white() > 0) x = right(graphics, "W " + row.white(), 0x55FF55, x, y);
        if (cells.isEmpty() && mod.disabled()) x = right(graphics, "disabled", 0xFF5555, x, y);
        graphics.drawString(font, font.plainSubstrByWidth(mod.name(), Math.max(20, x - (LEFT + 38))),
                LEFT + 38, y + 7, mod.disabled() ? 0xAA5555 : 0xFFFF55);
    }

    /** The real chance per disc of a mod: one number if they are all equal, otherwise "mixed". */
    private String effectiveSummary(OpenScreenMessage.Mod mod) {
        if (mod.disabled()) return "0% now";
        Set<String> values = new HashSet<>();
        for (OpenScreenMessage.Disc disc : discsByMod.getOrDefault(mod.id(), List.of())) {
            values.add(percent(disc.effective()));
        }
        return values.size() == 1 ? values.iterator().next() + " now" : "mixed now";
    }

    private void drawDisc(GuiGraphics graphics, OpenScreenMessage.Disc disc, int y, List<Cell> cells) {
        graphics.renderItem(stack(disc), LEFT + 22, y + 2);
        int x = listRight() - 6;
        if (cells.isEmpty()) {
            x = right(graphics, percent(disc.effective()) + (disc.chance() >= 0 ? " (set)" : ""), 0x55FFFF, x, y);
            if (disc.locked()) x = right(graphics, "locked", 0xAAAAAA, x, y);
            x = right(graphics, disc.black() ? "blacklist" : "whitelist", disc.black() ? 0xFF5555 : 0x55FF55, x, y);
        } else {
            x = cells.get(cells.size() - 1).x() - 8;
        }
        graphics.drawString(font, font.plainSubstrByWidth(disc.label(), Math.max(20, x - (LEFT + 44))),
                LEFT + 44, y + 7, 0xFFFFFF);
    }

    /** Draws text ending at xRight and returns where the next piece to its left should end. */
    private int right(GuiGraphics graphics, String text, int color, int xRight, int y) {
        int w = font.width(text);
        graphics.drawString(font, text, xRight - w, y + 7, color);
        return xRight - w - 8;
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
