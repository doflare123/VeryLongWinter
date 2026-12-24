package necrodwarf.verylongwinter.mixin;

import necrodwarf.verylongwinter.client.WinterClient;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.BitSet;

@Mixin(ModelBlockRenderer.class)
abstract class SnowLightMixin {
    @Inject(method = "calculateShape", at = @At("RETURN"))
    private void verylongwinter$lightSnowSurface(BlockAndTintGetter level, BlockState state, BlockPos pos,
                                                int[] vertices, Direction face, float[] shape, BitSet flags,
                                                CallbackInfo ci) {
        // Vanilla only samples above a full cube when all four Y coordinates match.
        // Keep the bevel's geometry and AO interpolation, but use the same light
        // neighborhood as the flat rim and floor of the footprint.
        if (face == Direction.UP && !flags.get(0) && state.is(Blocks.SNOW_BLOCK) && WinterClient.active()) {
            flags.set(0);
        }
    }
}
