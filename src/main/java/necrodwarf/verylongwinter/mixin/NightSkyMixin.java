package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.client.WinterClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LevelTimeAccess;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientLevel.class)
abstract class NightSkyMixin implements LevelTimeAccess {
    // Change the celestial angle only. The server clock, ticks and save remain untouched.
    @Override
    public float getTimeOfDay(float partialTick) {
        return dimensionType().timeOfDay(WinterClient.active() ? 18000L : dayTime());
    }
}
