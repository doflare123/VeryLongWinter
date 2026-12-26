package necrodwarf.verylongwinter.client;

import com.google.gson.JsonParser;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class DialogueText {
    private static volatile Map<String, Map<String, String>> translations = Map.of();

    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) DialogueText::reload);
    }

    private static void reload(ResourceManager resources) {
        Map<String, Map<String, String>> loaded = new HashMap<>();
        resources.listResourceStacks("dialogue", id -> id.getNamespace().equals(VeryLongWinter.MODID)
                && id.getPath().matches("dialogue/[a-z0-9_]+[.]json")).forEach((id, stack) -> {
            String locale = id.getPath().substring("dialogue/".length(), id.getPath().length() - 5);
            Map<String, String> lines = new HashMap<>();
            for (var resource : stack) {
                try (var reader = resource.openAsReader()) {
                    JsonParser.parseReader(reader).getAsJsonObject().entrySet()
                            .forEach(entry -> lines.put(entry.getKey(), entry.getValue().getAsString()));
                } catch (IOException e) {
                    throw new UncheckedIOException(id.toString(), e);
                }
            }
            loaded.put(locale, Map.copyOf(lines));
        });
        translations = Map.copyOf(loaded);
    }

    static String locale() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }

    static String line(String key) {
        // Old saves contain the original sentence instead of a key.
        return translations.getOrDefault(locale(), Map.of()).getOrDefault(key,
                translations.getOrDefault("en_us", Map.of()).getOrDefault(key, translations.getOrDefault("ru_ru", Map.of()).getOrDefault(key,key)));
    }

    static String speaker(CompoundTag page) {
        String name = page.getString("name");
        return !name.isEmpty() || !page.contains("speaker") ? name
                : Component.translatable(page.getString("speaker")).getString();
    }

    static ResourceLocation voice(String key) {
        if (!key.matches("[a-z0-9_]+[.][a-z0-9_]+")) return null;
        String locale = locale();
        if (!locale.matches("[a-z0-9_]+")) return null;
        var exact = findVoice(locale, key);
        if (exact == null && locale.startsWith("en_") && !locale.equals("en_us"))
            return findVoice("en_us", key);
        return exact;
    }

    private static ResourceLocation findVoice(String locale, String key) {
        var id = ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID,
                "voice/" + locale + "/" + key.replace('.', '/'));
        var file = id.withPath("sounds/" + id.getPath() + ".ogg");
        return Minecraft.getInstance().getResourceManager().getResource(file).isPresent() ? id : null;
    }
}
