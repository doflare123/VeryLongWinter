package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

final class WindLoop extends AbstractTickableSoundInstance {
    WindLoop() {
        super(VeryLongWinter.WIND.get(), SoundSource.WEATHER, RandomSource.create());
        relative = true;
        attenuation = Attenuation.NONE;
        looping = true;
        volume = 0.01f;
    }

    @Override
    public void tick() {
        if (!WinterClient.active()) {
            stop();
            return;
        }
        float gust = WinterClient.storm().gust();
        float outside = WinterClient.exposure();
        volume += ((0.15f + 0.64f * gust) * (0.12f + 0.88f * outside) - volume) * 0.1f;
        pitch = 0.68f + 0.17f * gust + 0.19f * outside;
    }
}
