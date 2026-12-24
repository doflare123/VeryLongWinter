package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.client.SnowEscape;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Camera.class)
abstract class SnowEyeMixin {
    @ModifyArg(method = "setup", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"), index = 1)
    private double verylongwinter$lowerEyes(double y) {
        return y - SnowEscape.cameraDrop(((Camera) (Object) this).getPartialTickTime());
    }
}
