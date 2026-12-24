package necrodwarf.verylongwinter;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.List;

import static necrodwarf.verylongwinter.WinterNpc.Action.*;

/** Only the server follows links. The client receives the visible page and current answers. */
public final class Dialogue {
    public enum Shot { NORMAL, CLOSE, WIDE }
    public record Answer(String words, int next) {}
    record Step(String words, WinterNpc.Action action, Shot shot, int duration, int next,
                boolean automatic, List<Answer> answers, String event, String note) {}

    private static Step say(String words, int next) {
        return new Step(words, SPEAK, Shot.CLOSE, Math.clamp(words.length()*2, 48, 150),
                next, false, List.of(), "", "");
    }

    private static Step stage(String words, WinterNpc.Action action, int ticks, int next) {
        return new Step(words, action, Shot.WIDE, ticks, next, true, List.of(), "", "");
    }

    private static Step ask(String words, Answer... answers) {
        return new Step(words, SPEAK, Shot.CLOSE, 60, -1, false, List.of(answers), "", "");
    }

    private static Step end(String words, String event, String note) {
        return new Step(words, SPEAK, Shot.NORMAL, 86, -1, false, List.of(), event, note);
    }

    private static final List<Step> KEEPER = List.of(
            stage("Старик всматривается в моё лицо. Я успеваю заметить иней у него на бровях.", LISTEN, 56, 1),
            say("Поди поближе. Отсюда я тебя за почтальона принял.", 2),
            stage("Он машет рукой, подзывая меня к себе.", WAVE, 34, 3),
            ask("Тебе к кому, мил человек?",
                    new Answer("Пустите переночевать. Дальше я сегодня не дойду.", 4),
                    new Answer("Ищу дорогу к переправе.", 6)),
            say("Ночевать можно. Только у двери сапоги носами к выходу не ставь.", 5),
            end("Старуха моя говорила, так домовой гостя до свету выпроводит. А мне опять тебя искать.",
                    "keeper.boots", "Старик велел повернуть сапоги носами в дом. То ли пошутил, то ли и впрямь за меня тревожится."),
            say("К переправе за часовней сворачивали. Да часовню осенью разобрали.", 7),
            end("Погоди до утра. Я тебе с крыльца покажу, где она стояла.",
                    "keeper.crossing", "Прежде к переправе сворачивали у часовни. Старик говорит, от неё теперь и следа нет.")
    );

    private static final List<Step> HUNTER = List.of(
            stage("Охотник прислушивается. Слышно только, как шуршит по насту снег.", LISTEN, 65, 1),
            say("Нынче я дважды на собственный след вышел. Второй раз и сам себя испугался.", 2),
            stage("Он поднимает руку и смотрит на свою рукавицу.", WAVE, 34, 3),
            ask("Тебя в лесу не водило?",
                    new Answer("А как вы выбрались?", 4),
                    new Answer("Я держался дороги.", 5)),
            end("Поменял рукавицы местами. Матушка учила. А может, просто ветер стих.",
                    "hunter.mittens", "Охотник, заплутав, поменял рукавицы местами. Сам он, кажется, не уверен, что это помогло."),
            end("Вот и держись. У берёз под снегом канава. Я там осенью ногу подвернул.",
                    "hunter.ditch", "У берёз, по словам охотника, под снегом канава. Как бы не оступиться.")
    );

    private final List<Step> script;
    final CompoundTag progress;
    private final CompoundTag journal;
    private final ListTag history;
    private int index;
    private int elapsed;
    boolean paused;

    Dialogue(WinterNpc.Role role, CompoundTag progress, CompoundTag journal) {
        script = role == WinterNpc.Role.HUNTER ? HUNTER : KEEPER;
        this.progress = progress;
        this.journal = journal;
        history = progress.getList("lines", Tag.TAG_STRING);
        progress.put("lines", history);
        index = progress.getInt("step");
        if (history.isEmpty() || index < 0 || index >= script.size()) {
            history.clear();
            enter(0);
        }
        elapsed = Math.clamp(progress.getInt("elapsed"), 0, step().duration);
    }

    Step step() { return script.get(index); }
    int elapsed() { return elapsed; }
    int remaining() { return step().duration - elapsed; }

    private void enter(int next) {
        index = next;
        elapsed = 0;
        progress.putInt("step", index);
        progress.putInt("elapsed", 0);
        history.add(StringTag.valueOf((step().action == SPEAK ? "n" : "a") + step().words));
    }

    void tick() {
        if (!paused && remaining() > 0) progress.putInt("elapsed", ++elapsed);
    }

    // -1 continues, -2 acknowledges an automatic cue. Nothing runs from rendering or scrolling.
    boolean advance(int answer) {
        if (paused || remaining() > 0 || progress.getBoolean("done")) return false;
        Step current = step();
        if (!current.answers.isEmpty()) {
            if (answer < 0 || answer >= current.answers.size()) return false;
            Answer choice = current.answers.get(answer);
            history.add(StringTag.valueOf("p" + choice.words));
            enter(choice.next);
        } else {
            if (answer != (current.automatic ? -2 : -1)) return false;
            if (current.next >= 0) enter(current.next);
            else {
                if (!current.event.isEmpty() && !journal.contains(current.event))
                    journal.putString(current.event, current.note);
                progress.putBoolean("done", true);
            }
        }
        return true;
    }

    CompoundTag view() {
        var page = progress.copy();
        var answers = new ListTag();
        for (var answer : step().answers) answers.add(StringTag.valueOf(answer.words));
        page.put("answers", answers);
        page.putString("shot", step().shot.name());
        page.putBoolean("automatic", step().automatic);
        page.putBoolean("last", step().next < 0 && answers.isEmpty());
        page.putInt("wait", remaining());
        return page;
    }
}
