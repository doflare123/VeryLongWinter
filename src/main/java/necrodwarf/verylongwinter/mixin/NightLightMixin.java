package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.client.WinterClient;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.ModifyArgs;

@Mixin(LightTexture.class)
abstract class NightLightMixin {
    // Lightmap columns are block light, rows are skylight. NativeImage stores ABGR.
    @ModifyArgs(method = "updateLightTexture", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private void verylongwinter$tintLight(Args pixel) {
        if (!WinterClient.active()) return;
        int block = pixel.get(0);
        int sky = pixel.get(1);
        int color = pixel.get(2);
        float fire = Mth.clamp((block - 2) / 11f, 0, 1);
        float moon = sky / 15f * (1 - fire);
        int red = channel(color, 1 + 0.09f * fire - 0.18f * moon);
        int green = channel(color >> 8, 1 - 0.13f * fire + 0.04f * moon);
        int blue = channel(color >> 16, 1 - 0.38f * fire + 0.22f * moon);
        pixel.set(2, 0xff000000 | blue << 16 | green << 8 | red);
    }

    private static int channel(int value, float scale) {
        return Math.min(255, Math.round((value & 255) * scale));
    }
}
