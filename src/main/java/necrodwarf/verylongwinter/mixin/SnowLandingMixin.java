package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.SnowWalking;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class SnowLandingMixin {
    @Unique private boolean verylongwinter$jump;
    @Unique private boolean verylongwinter$escape;

    @Inject(method = "jumpFromGround", at = @At("HEAD"))
    private void verylongwinter$takeOff(CallbackInfo ci) {
        if ((Object) this instanceof Player player && SnowWalking.walking(player)) {
            verylongwinter$jump = true;
            verylongwinter$escape = player.hasData(VeryLongWinter.POCKET);
        }
    }

    // ServerPlayer calls this through doCheckFallDamage after accepting movement.
    // Vanilla hasn't included the last piece of the descent or reset fallDistance yet.
    @Inject(method = "checkFallDamage", at = @At("HEAD"))
    private void verylongwinter$touchDown(double dy, boolean grounded, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (!grounded || !((Object) this instanceof Player player)) return;
        boolean jumped = verylongwinter$jump;
        boolean escaped = verylongwinter$escape;
        verylongwinter$jump = false;
        verylongwinter$escape = false;
        if (dy > 0 || !SnowWalking.walking(player) || player.hasData(VeryLongWinter.POCKET)
                || player.isInWaterOrBubble() || player.isInLava() || player.onClimbable()) return;
        double distance = player.fallDistance - dy;
        if (distance < 0.75) return;
        SnowWalking.land(player, distance, jumped, escaped);
    }
}
