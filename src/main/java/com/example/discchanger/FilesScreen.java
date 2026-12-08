package com.example.discchanger;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Client only: save settings to a file, and load one back. Works through the same /disc commands. */
final class FilesScreen extends Screen {
    private static final int ROW = 14;

    private final DiscScreen parent;
    private EditBox name;
    private String typed = "";
    private double scroll;
    private String status = "";
    private boolean statusError;
    private long statusUntil;

    FilesScreen(DiscScreen parent) {
        super(Component.literal("Export and Import"));
        this.parent = parent;
    }

    private List<String> files() {
        return parent.data().files;
    }

    /** New data from the server after a command. */
    void update(OpenScreenMessage message) {
        parent.update(message);
        status = message.status;
        statusError = message.error;
        statusUntil = System.currentTimeMillis() + (message.error ? 7000 : 5000);
    }

    @Override
    protected void init() {
        typed = name == null ? typed : name.getValue();
        int center = width / 2;
        name = new EditBox(font, center - 120, 26, 240, 18, Component.literal("File name"));
        name.setHint(Component.literal("File name, such as mysettings"));
        name.setMaxLength(40);
        name.setFilter(text -> text.matches("[A-Za-z0-9_.+-]*"));
        name.setValue(typed);
        addRenderableWidget(name);

        boolean can = parent.data().canChange;
        Button exportAll = addRenderableWidget(Button.builder(Component.literal("Export settings"),
                b -> export(false)).bounds(center - 120, 50, 118, 20).build());
        Button exportNames = addRenderableWidget(Button.builder(Component.literal("Export names only"),
                b -> export(true)).bounds(center + 2, 50, 118, 20).build());
        Button importIt = addRenderableWidget(Button.builder(Component.literal("Import"),
                b -> importFile(false)).bounds(center - 120, height - 50, 118, 20).build());
        Button importStatic = addRenderableWidget(Button.builder(Component.literal("Import as static"),
                b -> importFile(true)).bounds(center + 2, height - 50, 118, 20).build());
        exportAll.active = exportNames.active = importIt.active = importStatic.active = can;
        addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
                .bounds(center - 50, height - 26, 100, 20).build());
    }

    private String fileName() {
        return name.getValue().trim();
    }

    private boolean needName() {
        if (!fileName().isEmpty()) return false;
        status = "Type a file name first, or click one in the list.";
        statusError = true;
        statusUntil = System.currentTimeMillis() + 5000;
        return true;
    }

    private void export(boolean namesOnly) {
        if (needName()) return;
        String file = fileName();
        String command = "disc export " + (namesOnly ? "names " : "") + file;
        if (!files().contains(file)) {
            send(command);
            return;
        }
        typed = file;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) send(command);
        }, Component.literal("Replace " + file + ".txt?"),
                Component.literal("A file with that name already exists and will be overwritten.")));
    }

    private void importFile(boolean makeStatic) {
        if (needName()) return;
        String file = fileName();
        typed = file;
        minecraft.setScreen(new ConfirmScreen(yes -> {
            minecraft.setScreen(this);
            if (yes) send("disc import " + file + (makeStatic ? " static" : ""));
        }, Component.literal("Import " + file + ".txt?"),
                Component.literal("This replaces all current disc settings"
                        + (makeStatic ? " and locks every disc in the file to its list" : "")
                        + ". Undo brings them back.")));
    }

    private void send(String command) {
        DiscNetwork.CHANNEL.sendToServer(new CommandMessage(command));
    }

    private int listTop() {
        return 94;
    }

    private int listBottom() {
        return height - 66;
    }

    private double maxScroll() {
        return Math.max(0, files().size() * ROW - (listBottom() - listTop()));
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll - delta * ROW));
        return true;
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        int left = width / 2 - 120;
        if (button == 0 && x >= left && x < left + 240 && y >= listTop() && y < listBottom()) {
            int index = (int) ((y - listTop() + scroll) / ROW);
            if (index >= 0 && index < files().size()) {
                name.setValue(files().get(index));
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        int left = width / 2 - 120;
        graphics.drawString(font, "Saved files (config/discchanger/lists). Click one to pick it:", left,
                listTop() - 11, 0xAAAAAA);
        graphics.fill(left - 2, listTop(), left + 242, listBottom(), 0x80000000);
        graphics.enableScissor(left, listTop(), left + 240, listBottom());
        int y = listTop() - (int) scroll;
        for (String file : files()) {
            if (y + ROW > listTop() && y < listBottom()) {
                boolean over = mouseX >= left && mouseX < left + 240 && mouseY >= Math.max(y, listTop())
                        && mouseY < Math.min(y + ROW, listBottom());
                if (over) graphics.fill(left, y, left + 240, y + ROW, 0x30FFFFFF);
                graphics.drawString(font, file + ".txt", left + 4, y + 3,
                        file.equals(name.getValue().trim()) ? 0xFFFF55 : 0xFFFFFF);
            }
            y += ROW;
        }
        graphics.disableScissor();
        if (files().isEmpty()) {
            graphics.drawCenteredString(font, "No files yet. Export to make one.", width / 2,
                    listTop() + 10, 0x999999);
        }
        if (!status.isEmpty() && System.currentTimeMillis() < statusUntil) {
            graphics.drawCenteredString(font, font.plainSubstrByWidth(status, width - 20), width / 2,
                    listBottom() + 4, statusError ? 0xFF5555 : 0x55FF55);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
