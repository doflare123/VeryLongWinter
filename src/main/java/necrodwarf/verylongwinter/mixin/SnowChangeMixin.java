package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.SnowDepth;
import necrodwarf.verylongwinter.Snowfall;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
abstract class SnowChangeMixin {
    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void verylongwinter$clearTracks(BlockPos pos, BlockState state, boolean moving,
                                            CallbackInfoReturnable<BlockState> result) {
        LevelChunk chunk = (LevelChunk) (Object) this;
        BlockState old = result.getReturnValue();
        if (chunk.getLevel().isClientSide || old == null || old == state || SnowDepth.layers(old) == 0) return;
        Snowfall.clear(chunk, pos);
        SnowDepth.clear(chunk, pos);
        SnowDepth.clear(chunk, pos.above());
    }
}
