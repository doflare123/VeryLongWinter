package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.Storm;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.BlockPos;

final class Flake extends TextureSheetParticle {
    private final float phase;
    private final boolean low;

    Flake(ClientLevel level, double x, double y, double z, boolean low, SpriteSet sprites) {
        super(level, x, y, z);
        this.low = low;
        phase = random.nextFloat() * 6.28f;
        lifetime = 34 + random.nextInt(36);
        quadSize = low ? 0.24f : 0.065f + random.nextFloat() * 0.12f;
        setSize(0.035f, 0.035f);
        pickSprite(sprites);
        alpha = 0;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (++age >= lifetime || !WinterClient.active() || onGround) {
            remove();
            return;
        }
        Storm storm = WinterClient.storm();
        double sway = Math.sin(phase + age * 0.19);
        double speed = low ? 1.24 : 0.85 + phase * 0.05;
        move(storm.driftX() * speed, low ? sway * 0.013 : -0.084 + sway * 0.024,
                storm.driftZ() * speed + sway * 0.034);
        BlockPos cell = BlockPos.containing(x, y, z);
        if (!level.canSeeSky(cell) || !level.getFluidState(cell).isEmpty()) {
            remove();
            return;
        }
        alpha = (low ? 0.32f : 0.84f) * Math.min(1f, Math.min(age, lifetime - age) / 8f);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
