package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.client.SnowGait;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
abstract class SnowPoseMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void verylongwinter$walk(LivingEntity entity, float limb, float speed, float age,
                                     float yaw, float pitch, CallbackInfo ci) {
        if (entity instanceof Player player && age > 0) {
            SnowGait.animate((PlayerModel<?>) (Object) this, player, Mth.clamp(age - player.tickCount, 0, 1));
        }
    }
}
