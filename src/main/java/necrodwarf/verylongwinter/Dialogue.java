package necrodwarf.verylongwinter;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** Only the server follows links. The client receives localization keys and the active cue. */
public final class Dialogue {
    public enum Shot { NORMAL, CLOSE, WIDE }
    private final Scenario script;
    private final String language;
    final CompoundTag progress;
    private final CompoundTag journal;
    private final ListTag history;
    private Scenario.Step current;
    private int elapsed;
    boolean paused;

    Dialogue(WinterNpc.Role role, CompoundTag progress, CompoundTag journal) {
        this(role, progress, journal, "en_us");
    }

    Dialogue(WinterNpc.Role role, CompoundTag progress, CompoundTag journal, String language) {
        this(role,progress,journal,language,null);
    }

    Dialogue(WinterNpc.Role role, CompoundTag progress, CompoundTag journal, String language, String entry) {
        this.language = language;
        script = Scenario.forRole(role);
        this.progress = progress;
        this.journal = journal;
        history = progress.getList("lines", Tag.TAG_STRING);
        progress.put("lines", history);
        String saved = progress.contains("node") ? progress.getString("node") : script.legacy(progress.getInt("step"));
        current = script.get(saved);
        if (history.isEmpty() || current == null) {
            history.clear();
            enter(entry == null ? script.start : entry);
        }
        progress.putString("node", current.id());
        progress.remove("step");
        elapsed = Math.clamp(progress.getInt("elapsed"), 0, duration());
    }

    Scenario.Step step() { return current; }
    int elapsed() { return elapsed; }
    private int duration() { return current.duration(language); }
    int remaining() { return duration() - elapsed; }

    private void enter(String next) {
        current = script.get(next);
        elapsed = 0;
        progress.putString("node", next);
        progress.putInt("elapsed", 0);
        String mark = "PLAYER".equals(current.speaker()) ? "p" :
                current.action()!=WinterNpc.Action.SPEAK ? "a" : teacher() ? "t" : "n";
        history.add(StringTag.valueOf(mark + script.key(next)));
    }

    boolean teacher() { return "ALEXEY".equals(current.speaker()); }

    void tick() {
        if (!paused && remaining() > 0) progress.putInt("elapsed", ++elapsed);
    }

    // -1 continues, -2 acknowledges an automatic cue. Nothing runs from rendering or scrolling.
    boolean advance(int answer) {
        if (paused || remaining() > 0 || progress.getBoolean("done")) return false;

        if (!current.answers().isEmpty()) {
            if (answer < 0 || answer >= current.answers().size()) return false;
            var choice = current.answers().get(answer);
            history.add(StringTag.valueOf("p" + script.key(choice.id())));
            if (current.id().equals("opinion")) progress.putString("opinion", choice.id());
            enter(choice.next());
        } else {
            if (answer != (current.automatic() ? -2 : -1)) return false;
            if (current.next() != null) enter(current.next());
            else {
                if (current.event() != null) {
                    String event = script.key(current.event());
                    Notebook.record(journal, event);
                }
                progress.putBoolean("done", true);
            }
        }
        return true;
    }

    CompoundTag view() {
        var page = progress.copy();
        var answers = new ListTag();
        for (var answer : step().answers()) answers.add(StringTag.valueOf(script.key(answer.id())));
        page.put("answers", answers);
        page.putBoolean("teacher",teacher());
        page.putString("shot", current.shot().name());
        page.putBoolean("automatic", current.automatic());
        page.putBoolean("last", current.next() == null && answers.isEmpty());
        page.putInt("wait", remaining());
        if (current.action() == WinterNpc.Action.SPEAK) page.putString("voice", script.key(current.id()));
        return page;
    }
}
