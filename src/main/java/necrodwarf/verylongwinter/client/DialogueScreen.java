package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.Conversations.Op;
import necrodwarf.verylongwinter.Dialogue.Shot;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static necrodwarf.verylongwinter.client.DialogueClient.*;

final class DialogueScreen extends Screen {
    private static final int INK = 0xff32251e, RUST = 0xff793921, BLUE = 0xff293f50, FAINT = 0xff67523d;
    private static final int LINE = 11;
    private record Row(FormattedCharSequence text, int color, int indent) {}
    private record Reply(List<FormattedCharSequence> lines, int top, int height) {}
    private final List<Row> rows = new ArrayList<>();
    private final List<Reply> replies = new ArrayList<>();
    private final Set<Integer> held = new HashSet<>();
    private CompoundTag page;
    private int x, y, w, bottom, textTop, textBottom, scroll, maxScroll, wait, selected;
    private boolean reading, pending, closed;
    private float focus, zoom = 1, targetZoom = 1;

    private DialogueVoice voice;
    private int duration;

    private static String ui(String key) {
        return Component.translatable("verylongwinter.dialogue." + key).getString();
    }

    private void stopVoice() {
        if (voice != null) voice.cancel();
        voice = null;
    }

    private void playVoice() {
        if (live() && !reading && wait > 0 && page.contains("voice"))
            voice = DialogueVoice.play(page.getString("voice"), Math.max(0, duration - wait));
    }

    DialogueScreen(CompoundTag data) {
        super(Component.literal(ui("title")));
        update(data);
    }

    boolean live() { return page.contains("id"); }
    String node() { return page.getString("node"); }
    boolean outside() { return page.getBoolean("outside"); }
    boolean knocking() { return live() && page.getString("node").equals("knock"); }
    float cueTime(float partial) { return duration - wait + (reading || wait == 0 ? 0 : partial); }

    int npc() { return page.getInt("npc"); }
    float focus() { return focus; }
    float zoom() { return zoom; }
    private int id() { return page.getInt("id"); }

    void update(CompoundTag data) {
        stopVoice();
        page = data;
        wait = data.getInt("wait");
        duration = wait + page.getInt("elapsed");
        pending = false;
        selected = scroll = 0;
        if (live()) {
            targetZoom = switch (Shot.valueOf(data.getString("shot"))) {
                case CLOSE -> .73F;
                case WIDE -> 1.17F;
                case NORMAL -> 1;
            };
            if (reading) send(Op.PAUSE, id(), 0);
        }
        if (font != null) init();
        playVoice();
    }

    void control(CompoundTag data) {
        if (data.contains("close") && live()) {
            closed = true;
            onClose();
        } else if (data.getInt("sync") == id() && live()) {
            wait = data.getInt("wait");
            pending = false;
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}

    @Override public void removed() {
        stopVoice();
        if (live() && !closed) send(Op.CLOSE, id(), 0);
        closed = true;
    }

    @Override public void tick() {
        if (!live() || reading) return;
        focus += (1 - focus) * .19F;
        zoom += (targetZoom - zoom) * .16F;
        if (wait > 0) --wait;
        if (wait == 0 && page.getBoolean("automatic")) advance(-2);
    }

    private void advance(int answer) {
        if (!live() || reading || pending || wait > 0 || closed) return;
        pending = true;
        send(Op.ADVANCE, id(), answer);
    }

    @Override protected void init() {
        w = Math.min(436, width - 18);
        x = (width - w) / 2;
        bottom = height - 9;
        rows.clear();
        replies.clear();
        String name = DialogueText.speaker(page);
        var lines = page.getList("lines", Tag.TAG_STRING);
        for (int i = 0; i < lines.size(); i++) {
            String entry = lines.getString(i);
            if (entry.isEmpty()) continue;
            boolean action = entry.startsWith("a"), mine = entry.startsWith("p");
            if (!rows.isEmpty()) rows.add(new Row(null, 0, 0));
            int indent = mine ? 14 : 0;
            if (!action) rows.add(new Row(Component.literal(mine ? ui("me") : entry.startsWith("t") ? DialogueText.line("keeper.alexey") : name).withStyle(ChatFormatting.BOLD)
                    .getVisualOrderText(), mine ? BLUE : RUST, indent));
            var words = Component.literal((action ? "" : "— ") + DialogueText.line(entry.substring(1)));
            if (action) words.withStyle(ChatFormatting.ITALIC);
            for (var line : font.split(words, w - 35 - indent))
                rows.add(new Row(line, action ? FAINT : mine ? BLUE : INK, indent));
        }
        if (rows.isEmpty()) rows.add(new Row(Component.literal(ui("empty")).getVisualOrderText(), FAINT, 0));
        int cursor = bottom - 21;
        var answers = page.getList("answers", Tag.TAG_STRING);
        for (int i = answers.size()-1; i >= 0; i--) {
            var answer = font.split(Component.literal(DialogueText.line(answers.getString(i))), w - 49);
            int size = answer.size() * LINE + 6;
            cursor -= size;
            replies.addFirst(new Reply(answer, cursor, size));
        }
        textBottom = cursor - 4;
        y = live() ? Math.max(6, textBottom - Math.clamp(height / 5, 42, 75) - 25) : Math.max(9, height / 9);
        textTop = y + 23;
        textTop += (textBottom - textTop) % LINE;
        maxScroll = Math.max(0, rows.size() * LINE - (textBottom - textTop));
        scroll = Math.min(maxScroll, scroll);
    }

    private void read(int offset, boolean force) {
        if (pending) return;
        scroll = Mth.clamp(offset, 0, maxScroll);
        boolean pause = scroll > 0 || force;
        if (reading == pause) return;
        reading = pause;
        if (live()) {
            send(pause ? Op.PAUSE : Op.RESUME, id(), 0);
            if (pause) stopVoice();
            else playVoice();
        }
    }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy != 0) read(scroll + (dy > 0 ? 1 : -1) * LINE * 2, false);
        return true;
    }

    private boolean inside(double mx, double my, int top, int size) {
        return mx >= x + 8 && mx < x + w - 8 && my >= top && my < top + size;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return true;
        if (inside(mx, my, bottom-20, 20)) {
            if (!live()) onClose();
            else if (reading) read(0, false);
            else if (replies.isEmpty() && !page.getBoolean("automatic")) advance(-1);
        } else if (live() && !reading) {
            for (int i = 0; i < replies.size(); i++) {
                var reply = replies.get(i);
                if (inside(mx, my, reply.top, reply.height)) advance(i);
            }
        }
        return true;
    }

    @Override public boolean keyReleased(int key, int scan, int mods) {
        held.remove(key);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (key == GLFW.GLFW_KEY_PAGE_UP) { read(scroll + 3*LINE, false); return true; }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) { read(scroll - 3*LINE, false); return true; }
        if (key == GLFW.GLFW_KEY_END) { read(0, false); return true; }
        if (!held.add(key)) return true;
        if (HISTORY.matches(key, scan) || (!live() && JOURNAL.matches(key, scan))) {
            if (live()) read(reading ? 0 : maxScroll, !reading);
            else onClose();
            return true;
        }
        if (reading || !live() || pending || wait > 0) return true;
        if (!replies.isEmpty()) {
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN)
                selected = Math.floorMod(selected + (key == GLFW.GLFW_KEY_UP ? -1 : 1), replies.size());
            if (key >= GLFW.GLFW_KEY_1 && key < GLFW.GLFW_KEY_1 + replies.size()) advance(key - GLFW.GLFW_KEY_1);
            if (key == GLFW.GLFW_KEY_ENTER) advance(selected);
        } else if (!page.getBoolean("automatic") && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE
                || TALK.matches(key, scan))) advance(-1);
        return true;
    }

    private void label(GuiGraphics g, String text, int px, int py, int color) {
        g.drawString(font, text, px, py, color, false);
    }

    private void paper(GuiGraphics g) {
        int right = x+w;
        g.fill(x-2, y-2, right+3, bottom+4, 0x660d0907);
        g.fillGradient(x, y, right, bottom, 0xffe6d3ac, 0xffcfb587);
        g.fillGradient(x+3, y+2, right-3, bottom-3, 0xfff0e2c4, 0xffe4cda6);
        for (int i = 0; i < 460; i++) {
            int px = x+4+Math.floorMod(i*7919 ^ i*i, w-15);
            int py = y+3+Math.floorMod(i*131 ^ i*i*7, bottom-y-7);
            g.fill(px, py, px+1+i%6, py+1, 0x0b70451e);
        }
        g.fill(x+8, y+5, x+9, bottom-5, 0x66904b30);
        g.fill(x+12, y+17, right-10, y+18, 0x99755233);
        g.fill(x+12, bottom-19, right-10, bottom-18, 0x99755233);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        if (!reading && live() && page.getBoolean("automatic") && switch (node()) {
            case "knock","both","corner","sign","boots_turn","soup","settle","rise","rise_short",
                    "quiet","wait","silence","mum","fire","icon","stove","serious","loss","hesitate",
                    "wrap","leave","shut","invite","open","armed","close_book","bread" -> true;
            default -> false;
        }) return;
        if (!live()) g.fill(0, 0, width, height, 0x880e1218);
        paper(g);
        String heading = live() ? ui("talk") : ui("recent");
        String name = page.getBoolean("teacher") ? DialogueText.line("keeper.alexey") : DialogueText.speaker(page);
        if (!name.isEmpty()) heading += "   /   " + name;
        label(g, font.plainSubstrByWidth(heading, w-100), x+15, y+6, RUST);
        String mark = live() ? (reading ? ui("pause") : HISTORY.getTranslatedKeyMessage().getString()+"  "+ui("history")) : ui("archive");
        label(g, mark, x+w-13-font.width(mark), y+6, FAINT);
        g.enableScissor(x+10, textTop, x+w-10, textBottom);
        int py = textTop - maxScroll + scroll;
        for (var row : rows) {
            if (row.text != null && py+LINE > textTop && py < textBottom)
                g.drawString(font, row.text, x+15+row.indent, py, row.color, false);
            py += LINE;
        }
        g.disableScissor();
        if (maxScroll > 0) {
            int track = textBottom-textTop;
            int thumb = Math.max(5, track*track/(maxScroll+track));
            int top = textTop + (track-thumb)*(maxScroll-scroll)/maxScroll;
            g.fill(x+w-9, textTop, x+w-8, textBottom, 0x44654a30);
            g.fill(x+w-10, top, x+w-7, top+thumb, 0xbb784722);
        }
        if (!reading) {
            for (int i = 0; i < replies.size(); i++) {
                var r = replies.get(i);
                boolean hot = inside(mx, my, r.top, r.height);
                if (hot || i == selected) g.fill(x+12, r.top, x+w-10, r.top+r.height, hot ? 0x367a4422 : 0x1a77401c);
                label(g, (i+1)+".", x+16, r.top+3, RUST);
                int ty = r.top+3;
                for (var line : r.lines) {
                    g.drawString(font, line, x+31, ty, wait > 0 ? FAINT : BLUE, false);
                    ty += LINE;
                }
            }
        } else if (!replies.isEmpty()) {
            label(g, ui("back"), x+15, textBottom+7, FAINT);
        }
        String hint = !live() ? ui("close") : reading ? ui("end") :
                pending || wait > 0 || page.getBoolean("automatic") ? "…" :
                !replies.isEmpty() ? ui("choose") + (replies.size()==4 ? " / 3 / 4" : replies.size()==3 ? " / 3" : "") :
                page.getBoolean("last") ? ui("finish") : ui("next");
        label(g, hint, x+w-14-font.width(hint), bottom-13, RUST);
        label(g, "Esc", x+15, bottom-13, FAINT);
    }
}

