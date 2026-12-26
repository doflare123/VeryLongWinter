package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.Conversations;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

final class NotebookScreen extends Screen {
    private static final int INK = 0xff37291e, RED = 0xff87382b, ROWS = 7;
    private record Leaf(int entry, String title, List<FormattedCharSequence> lines) {}
    private final ListTag entries;
    private final List<Leaf> pages = new ArrayList<>();
    private int page, w, x, y;

    NotebookScreen(ListTag entries) {
        super(Component.translatable("item.verylongwinter.notebook"));
        this.entries = entries;
    }

    @Override protected void init() {
        w = Math.min(184, width / 2 - 14);
        x = width / 2;
        y = height / 2 - 96;
        boolean first = pages.isEmpty();
        pages.clear();
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            String key = entry.getString("id") + ".title";
            String heading = DialogueText.line(key);
            if (heading.equals(key)) heading = Component.translatable("verylongwinter.notebook.entry", i + 1).getString();
            var lines = font.split(Component.literal(DialogueText.line(entry.getString("text"))), w - 28);
            for (int start = 0; start < lines.size(); start += 10)
                pages.add(new Leaf(i, heading, lines.subList(start, Math.min(start + 10, lines.size()))));
        }
        page = Math.max(0, Math.min(page,pages.size()-1));
        if (first && !pages.isEmpty()) {
            int initial = entries.size()-1;
            for (int i=0;i<entries.size();i++) {
                if (entries.getCompound(i).contains("unread")) { initial=i; break; }
            }
            page = startOf(initial);
        }
        readCurrent();
    }

    private void readCurrent() {
        if (pages.isEmpty()) return;
        var entry = entries.getCompound(pages.get(page).entry);
        if (entry.contains("unread")) {
            DialogueClient.send(Conversations.Op.READ, 0, entry.getInt("unread"));
            entry.remove("unread");
        }
    }

    private void turn(int to) {
        if (to < 0 || to >= pages.size() || to == page) return;
        page = to;
        readCurrent();
        minecraft.player.playSound(SoundEvents.BOOK_PAGE_TURN, .55f, 1f);
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (DialogueClient.JOURNAL.matches(key, scan)) onClose();
        else switch (key) {
            case GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_PAGE_UP -> turn(page - 1);
            case GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_PAGE_DOWN -> turn(page + 1);
            case GLFW.GLFW_KEY_HOME -> turn(0);
            case GLFW.GLFW_KEY_END -> turn(pages.size() - 1);
            default -> { return super.keyPressed(key, scan, mods); }
        }
        return true;
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        turn(page - (int) Math.signum(dy));
        return true;
    }

    private int startOf(int entry) {
        for (int i=0;i<pages.size();i++) if (pages.get(i).entry==entry) return i;
        return -1;
    }

    private int hovered(double mx, double my) {
        if (mx >= x - w + 9 && mx < x - 10 && my >= y + 36 && my < y + 36 + ROWS * 18)
            return startOf(pages.get(page).entry / ROWS * ROWS + (int) ((my - y - 36) / 18));
        if (my >= y + 166 && my < y + 191) {
            if (mx >= x + 5 && mx < x + 37) return page - 1;
            if (mx >= x + w - 37 && mx < x + w - 5) return page + 1;
        }
        return -1;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        if (mx >= x + w - 23 && mx < x + w && my >= y && my < y + 28) onClose();
        else turn(hovered(mx, my));
        return true;
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        int l = x - w, r = x + w, b = y + 192;
        g.fill(l - 7, y - 6, r + 8, b + 10, 0x880e0906);
        g.fill(l - 6, y - 6, r + 6, b + 6, 0xff42221a);
        g.fill(l - 4, y - 4, r + 4, b + 4, 0xff854933);
        g.fill(l, y, r, b + 2, 0xffaa8961);
        g.fillGradient(l, y, x, b, 0xffeddbb4, 0xffddc79e);
        g.fillGradient(x, y, r, b, 0xfff8eaca, 0xffe9d4a9);
        for (int i = 0; i < 10; i++)
            g.fill(x - i - 1, y, x + i + 1, b, 0x0c442209);
        g.fill(x - 1, y, x + 1, b, 0x60553214);
        g.fill(l + 12, y + 28, x - 14, y + 29, 0x88783b23);
        g.fill(x + 14, y + 28, r - 12, y + 29, 0x88783b23);
        g.drawString(font, Component.translatable("verylongwinter.dialogue.journal"), l + 14, y + 13, RED, false);
        g.drawString(font, "×", r - 16, y + 12, RED, false);
        for (int i = 0; i < 10; i++)
            g.fill(x + 13, y + 47 + i * 13, r - 13, y + 48 + i * 13, 0x25445e64);
        if (pages.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("verylongwinter.dialogue.empty"), x + 14, y + 38, w - 28, INK);
            return;
        }
        int hover = hovered(mx, my);
        int active = pages.get(page).entry;
        for (int i = active / ROWS * ROWS; i < entries.size() && i / ROWS == active / ROWS; i++) {
            int first = startOf(i);
            if (first<0) continue;
            int top = y + 36 + i % ROWS * 18;
            if (i == active || first == hover) g.fill(l + 9, top, x - 10, top + 18, 0x2087382b);
            if (i == active) g.fill(l + 9, top, l + 11, top + 18, RED);
            if (entries.getCompound(i).contains("unread"))
                NotebookBadge.ribbon(g, x - 19, top + 4);
            String label = (i + 1) + ". " + pages.get(first).title;
            g.drawString(font, font.plainSubstrByWidth(label, w - 36), l + 15, top + 5, i == active ? RED : INK, false);
        }
        var leaf = pages.get(page);
        g.drawString(font, font.plainSubstrByWidth(leaf.title, w - 40), x + 14, y + 13, RED, false);
        for (int i = 0; i < leaf.lines.size(); i++)
            g.drawString(font, leaf.lines.get(i), x + 14, y + 38 + i * 13, INK, false);
        String count = (page + 1) + " / " + pages.size();
        g.drawString(font, count, x + (w - font.width(count)) / 2, b - 17, RED, false);
        if (page > 0) g.drawString(font, "←", x + 14, b - 17, hover == page - 1 ? RED : INK, false);
        if (page + 1 < pages.size()) g.drawString(font, "→", r - 22, b - 17, hover == page + 1 ? RED : INK, false);
    }
}
