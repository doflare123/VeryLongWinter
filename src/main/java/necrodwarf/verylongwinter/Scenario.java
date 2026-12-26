package necrodwarf.verylongwinter;

import com.google.gson.Gson;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
final class Scenario {
    record Answer(String id, String next) {}
    record Step(String id, WinterNpc.Action action, Dialogue.Shot shot, int ticks,
                Map<String, Integer> localeTicks, boolean automatic, String next, List<Answer> answers, String event, String speaker) {
        Step {
            answers = answers == null ? List.of() : List.copyOf(answers);
            localeTicks = localeTicks == null ? Map.of() : Map.copyOf(localeTicks);
        }

        int duration(String locale) {
            return localeTicks.getOrDefault(locale, ticks);
        }
    }

    private record File(String start, List<Step> steps) {}
    private static volatile Map<WinterNpc.Role, Scenario> scripts = Map.of();
    final String start;
    private final String prefix;
    private final Map<String, Step> nodes = new LinkedHashMap<>();

    static Scenario forRole(WinterNpc.Role role) {
        return Objects.requireNonNull(scripts.get(role), "Missing scenario for " + role);
    }

    @SubscribeEvent
    public static void register(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) resources -> {
            var loaded = new EnumMap<WinterNpc.Role, Scenario>(WinterNpc.Role.class);
            for (var role : WinterNpc.Role.values()) {
                String name = role.name().toLowerCase(Locale.ROOT);
                var path = ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "dialogue/" + name + ".json");
                try (var reader = resources.openAsReader(path)) {
                    loaded.put(role, new Scenario(name, new Gson().fromJson(reader, File.class)));
                } catch (IOException e) {
                    throw new UncheckedIOException(path.toString(), e);
                }
            }
            scripts = Map.copyOf(loaded);
        });
    }

    private Scenario(String name, File file) {
        prefix = name + ".";
        start = file.start;
        for (Step s : file.steps) {
            if (!valid(s.id) || nodes.put(s.id, s) != null || s.action == null || s.shot == null
                    || s.ticks < 1 || s.ticks > 1200 || s.localeTicks.values().stream().anyMatch(t -> t < 1 || t > 1200)
                    || s.answers.size() == 1 || s.answers.size() > 4 || !s.answers.isEmpty() && (s.next != null || s.automatic)
                    || s.event != null && (!valid(s.event) || s.next != null || !s.answers.isEmpty()))
                throw new IllegalArgumentException("Invalid step " + prefix + s.id);
        }
        var done = new HashSet<String>();
        checkPath(start, new HashSet<>(), done);
        for (String id : nodes.keySet()) checkPath(id, new HashSet<>(), done);
    }

    private static boolean valid(String key) {
        return key != null && key.matches("[a-z0-9_]+");
    }

    private void checkPath(String id, Set<String> visiting, Set<String> done) {
        if (done.contains(id)) return;
        if (!nodes.containsKey(id) || !visiting.add(id))
            throw new IllegalArgumentException("Missing or cyclic dialogue link " + prefix + id);
        var step = nodes.get(id);
        if (step.next != null) checkPath(step.next, visiting, done);
        for (var answer : step.answers) {
            if (!valid(answer.id)) throw new IllegalArgumentException("Invalid answer in " + prefix + id);
            checkPath(answer.next, visiting, done);
        }
        visiting.remove(id);
        done.add(id);
    }

    String key(String id) { return prefix + id; }
    Step get(String id) { return nodes.get(id); }

    String legacy(int index) {
        return index >= 0 && index < nodes.size() ? List.copyOf(nodes.keySet()).get(index) : "";
    }
}
