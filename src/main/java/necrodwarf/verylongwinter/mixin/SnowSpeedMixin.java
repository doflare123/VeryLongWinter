package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.SnowWalking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class SnowSpeedMixin {
    // Scale ground acceleration after Minecraft has processed sprint and diagonal input.
    @Inject(method = "getFrictionInfluencedSpeed", at = @At("RETURN"), cancellable = true)
    private void verylongwinter$snowResistance(float friction, CallbackInfoReturnable<Float> result) {
        if (!((Object) this instanceof Player player) || !player.onGround() || !SnowWalking.walking(player)) return;
        BlockPos ground = SnowWalking.support(player);
        if (player.isInWaterOrBubble() || player.isInLava() || player.onClimbable()) return;
        var effort = ground == null ? SnowWalking.FIRM : SnowWalking.underfoot(player, ground);
        result.setReturnValue(result.getReturnValueF() * effort.speed());
    }
}
