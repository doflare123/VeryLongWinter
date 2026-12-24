package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.SnowWalking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class SnowCollisionMixin {
    @Inject(method = "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            at = @At("HEAD"), cancellable = true)
    private void verylongwinter$sink(BlockGetter world, BlockPos pos, CollisionContext context,
                                     CallbackInfoReturnable<VoxelShape> result) {
        if (!(context instanceof EntityCollisionContext entity) || !(entity.getEntity() instanceof Player player)) return;
        BlockState state = (BlockState) (Object) this;
        if (!state.is(Blocks.SNOW_BLOCK) && !state.is(Blocks.SNOW)) return;
        VoxelShape shape = SnowWalking.collision(player, pos, state);
        if (shape != null) result.setReturnValue(shape);
    }
}
