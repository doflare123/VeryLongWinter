package necrodwarf.verylongwinter.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import necrodwarf.verylongwinter.client.SnowGait;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class SnowCameraMixin {
    @Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
    private void verylongwinter$bob(PoseStack stack, float partial, CallbackInfo ci) {
        if (SnowGait.bob(stack, partial)) ci.cancel();
    }
}
