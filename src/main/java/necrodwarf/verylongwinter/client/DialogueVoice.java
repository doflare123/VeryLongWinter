package necrodwarf.verylongwinter.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;

/** A single streamed resource, without a separate sounds.json registration per sentence. */
final class DialogueVoice extends AbstractSoundInstance {
    private final int elapsed;
    private volatile boolean cancelled;

    private DialogueVoice(ResourceLocation id, int elapsed) {
        super(id, SoundSource.VOICE, SoundInstance.createUnseededRandom());
        this.elapsed = elapsed;
        relative = true;
        attenuation = Attenuation.NONE;
        sound = new Sound(id, ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, true, false, 16);
    }

    static DialogueVoice play(String key, int elapsed) {
        var id = DialogueText.voice(key);
        if (id == null) return null;
        var voice = new DialogueVoice(id, elapsed);
        Minecraft.getInstance().getSoundManager().play(voice);
        return voice;
    }

    void cancel() {
        cancelled = true;
        Minecraft.getInstance().getSoundManager().stop(this);
    }

    @Override public WeighedSoundEvents resolve(SoundManager manager) {
        var event = new WeighedSoundEvents(location, null);
        event.addSound(sound);
        return event;
    }

    @Override public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound sound, boolean looping) {
        return library.getStream(sound.getPath(), false).thenApplyAsync(stream -> {
            try {
                // Seek in decoded PCM on a worker. Never pause the world's other audio channels.
                var format = stream.getFormat();
                int bytes = Math.round(elapsed * format.getFrameRate() / 20) * format.getFrameSize();
                while (bytes > 0 && !cancelled) {
                    var chunk = stream.read(Math.min(bytes, 32768));
                    if (!chunk.hasRemaining()) break;
                    bytes -= chunk.remaining();
                }
                if (cancelled) {
                    stream.close();
                    throw new java.util.concurrent.CancellationException();
                }
                return stream;
            } catch (IOException error) {
                try { stream.close(); } catch (IOException suppressed) { error.addSuppressed(suppressed); }
                throw new UncheckedIOException(error);
            }
        });
    }
}
