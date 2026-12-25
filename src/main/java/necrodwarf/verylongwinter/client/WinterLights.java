package necrodwarf.verylongwinter.client;

import foundry.veil.api.client.render.post.PostPipeline;
import necrodwarf.verylongwinter.Storm;
import necrodwarf.verylongwinter.HouseScene;
import necrodwarf.verylongwinter.OilLamp;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.ClipContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.joml.Vector4i;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

final class WinterLights {
    private enum Kind {
        LAMP(1.0f, .73f, .34f, 6.2f, .32f),
        WINDOW(1.0f, .58f, .19f, 3.2f, .72f),
        TORCH(1.0f, .45f, .11f, 4.8f, .21f),
        FIRE(1.0f, .23f, .045f, 7.4f, .68f),
        SOUL(.15f, .82f, 1.0f, 5.2f, .29f);

        final float red, green, blue, radius, halo;

        Kind(float red, float green, float blue, float radius, float halo) {
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.radius = radius;
            this.halo = halo;
        }

        static Kind of(BlockState state) {
            if (state.is(Blocks.LANTERN) || state.is(Blocks.REDSTONE_LAMP)) return LAMP;
            if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)) return TORCH;
            if (state.is(Blocks.CAMPFIRE) || state.is(Blocks.FIRE)) return FIRE;
            if (state.is(Blocks.SOUL_LANTERN) || state.is(Blocks.SOUL_CAMPFIRE)
                    || state.is(Blocks.SOUL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH)
                    || state.is(Blocks.SOUL_FIRE)) return SOUL;
            return null;
        }

        float intensity(double t) {
            return switch (this) {
                case LAMP -> .94f;
                case WINDOW -> .34f;
                case FIRE -> (float) (1.55 + .26 * Math.sin(t * 3.4) + .1 * Math.sin(t * 8.7) + .065 * Math.sin(t * 17));
                case TORCH -> (float) (.97 + .13 * Math.sin(t * 11) + .095 * Math.sin(t * 18.3) + .055 * Math.sin(t * 26.1));
                case SOUL -> (float) (.86 + .07 * Math.sin(t * 4.1));
            };
        }
    }

    private record Source(BlockPos block, BlockState state, Vec3 center, Kind kind, double phase) {
        static Source at(BlockPos pos, BlockState state, Kind kind) {
            Vec3 center = Vec3.atCenterOf(pos);
            if (state.is(Blocks.WALL_TORCH) || state.is(Blocks.SOUL_WALL_TORCH)) {
                Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                center = center.add(-.27 * facing.getStepX(), .2, -.27 * facing.getStepZ());
            } else if (state.is(Blocks.LANTERN) || state.is(Blocks.SOUL_LANTERN)) {
                // The hanging lantern body spans model pixels 1..8.
                if (state.getValue(BlockStateProperties.HANGING)) {
                    center = Vec3.atBottomCenterOf(pos).add(0, 4.5 / 16, 0);
                } else {
                    center = center.add(0, -.19, 0);
                }
            } else if (state.is(Blocks.TORCH) || state.is(Blocks.SOUL_TORCH)) {
                center = center.add(0, .17, 0);
            }
            return new Source(pos.immutable(), state, center, kind, (pos.hashCode() & 1023) * .137);
        }
    }

    // One bit per cell in a 32 x 16 x 32 volume. Four X rows per uniform.
    private final Vector4i[] solids = new Vector4i[128];
    private final RiverSurface river = new RiverSurface();
    // Far emitters need only a halo, not the local shadow volume.
    private static final int GLOW_RADIUS = 32;
    private final Vector4f[] positions = new Vector4f[24];
    private final Vector4f[] colors = new Vector4f[positions.length];
    private final List<Source> nearby = new ArrayList<>();
    private BlockPos origin = BlockPos.ZERO;
    private ClientLevel world;
    private long lastScan;
    private final Matrix4f clipToLocal = new Matrix4f();
    private Vec3 camera;
    private boolean submerged;
    private double driftX, driftZ;

    // Capture the exact terrain projection (including walking bob and FOV) and eye together.
    void capture(RenderLevelStageEvent frame) {
        clipToLocal.set(frame.getProjectionMatrix()).mul(frame.getModelViewMatrix()).invert();
        camera = frame.getCamera().getPosition();
        submerged = frame.getCamera().getFluidInCamera() == FogType.WATER;
    }

    WinterLights() {
        Arrays.setAll(solids, i -> new Vector4i());
        Arrays.setAll(positions, i -> new Vector4f());
        Arrays.setAll(colors, i -> new Vector4f());
    }

    void clear() {
        world = null;
        camera = null;
        nearby.clear();
    }

    void tick(ClientLevel level, BlockPos eye, Storm weather) {
        driftX += weather.driftX();
        driftZ += weather.driftZ();
        if (world == level && level.getGameTime() - lastScan < 4 && eye.distManhattan(origin.offset(16, 8, 16)) < 4) return;
        lastScan = level.getGameTime();
        world = level;
        origin = eye.offset(-16, -8, -16);
        nearby.clear();
        river.reset();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int row = 0; row < 512; row++) {
            int mask = 0;
            for (int x = 0; x < 32; x++) {
                pos.setWithOffset(origin, x, row >> 5, row & 31);
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) continue;
                river.record(x, row, state);
                if (state.isSolidRender(level, pos) || state.is(Blocks.TINTED_GLASS)) mask |= 1 << x;
            }
            solids[row >> 2].setComponent(row & 3, mask);
        }
        // Search only loaded chunks. findBlocks skips sections without matching palette entries.
        for (int x = (eye.getX() - GLOW_RADIUS) >> 4; x <= (eye.getX() + GLOW_RADIUS) >> 4; x++) {
            for (int z = (eye.getZ() - GLOW_RADIUS) >> 4; z <= (eye.getZ() + GLOW_RADIUS) >> 4; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.findBlocks(state -> Kind.of(state) != null, (block, state) -> {
                    if (block.closerThan(eye, GLOW_RADIUS) && state.getLightEmission(level, block) > 0) {
                        Source source = Source.at(block, state, Kind.of(state));
                        nearby.add(source);
                        if (state.is(Blocks.LANTERN) && HouseScene.isTable(level.getBlockState(block.below())))
                            windowLight(source);
                    }
                });
            }
        }
        Vec3 center = Vec3.atCenterOf(eye);
        nearby.sort(Comparator.comparingDouble(s -> s.center.distanceToSqr(center)));
    }

    // Diffusion in the two front windows. Both lamp-to-pane and pane-to-eye rays
    // must be clear. A boarded window or extinguished lamp contributes nothing.
    private void windowLight(Source lamp) {
        for (int dx : new int[]{-1,-5}) {
            BlockPos pane = lamp.block.offset(dx,0,4);
            var glass = world.getBlockState(pane);
            if (!glass.is(Blocks.YELLOW_STAINED_GLASS)) continue;
            var center = Vec3.atCenterOf(pane).add(0,.35,.36);
            var window = new Source(pane,glass,center,Kind.WINDOW,0);
            if (halo(lamp.center,window)!=0) nearby.add(window);
        }
    }

    private static final class Transmission { boolean glass; }

    // Sign encodes diffusion through glass. Only the visible emitter needs this test,
    // reflected light on nearby surfaces is occluded separately in the shader.
    private float halo(Vec3 eye, Source source) {
        BlockPos lamp = source.block;
        return BlockGetter.traverseBlocks(eye, source.center, new Transmission(), (ray, pos) -> {
            if (pos.equals(lamp)) return null;
            BlockState block = world.getBlockState(pos);
            if (block.isSolidRender(world, pos) || block.is(Blocks.TINTED_GLASS)) return 0f;
            if (block.is(Blocks.GLASS) || block.is(Blocks.GLASS_PANE)
                    || block.getBlock() instanceof StainedGlassBlock || block.getBlock() instanceof StainedGlassPaneBlock) {
                ray.glass = true;
            }
            return null;
        }, ray -> ray.glass ? -source.kind.halo : source.kind.halo);
    }

    void upload(PostPipeline pass, Storm weather, float coveredDistance) {
        Minecraft mc = Minecraft.getInstance();
        if (camera == null || world == null || world != mc.level) {
            pass.getUniformSafe("Submerged").setInt(0);
            pass.getUniformSafe("HasRiver").setInt(0);
            pass.getUniformSafe("LightCount").setInt(0);
            return;
        }
        int count = 0;
        double time = (world.getGameTime() + mc.getTimer().getGameTimeDeltaPartialTick(false)) / 20.0;
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        for (var player : world.players()) {
            if (count == positions.length) break;
            if (player.isSpectator() || player.position().distanceToSqr(camera) > 256) continue;
            boolean main = OilLamp.lit(player.getMainHandItem());
            if (!main && !OilLamp.lit(player.getOffhandItem())) continue;
            var arm = main ? player.getMainArm() : player.getMainArm().getOpposite();
            Vec3 eye = player.getEyePosition(partial);
            Vec3 forward = player.getViewVector(partial);
            Vec3 right = forward.cross(player.getUpVector(partial));
            Vec3 target = eye.add(forward.scale(.76)).add(right.scale(arm == HumanoidArm.RIGHT ? .32 : -.32))
                    .subtract(0, .34, 0);
            // Keep the flame on the player's side of a wall.
            Vec3 hit = world.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player)).getLocation();
            Vec3 offset = hit.lerp(eye, .08).subtract(camera);
            if (player == mc.player) offset = SnowEscape.lampLight(main, partial, camera, offset);
            Kind lamp = Kind.LAMP;
            positions[count].set((float) offset.x, (float) offset.y, (float) offset.z, lamp.radius);
            colors[count++].set(lamp.red * 1.45f, lamp.green * 1.45f, lamp.blue * 1.45f, 0);
        }
        for (Source light : nearby) {
            if (count == positions.length) break;
            // Do not wait for the next volume scan when a block disappears or goes out.
            if (world.getBlockState(light.block) != light.state) continue;
            if (light.kind==Kind.WINDOW && camera.z < light.center.z) continue;
            Vec3 offset = light.center.subtract(camera);
            float size = halo(camera, light);
            if (size == 0 && offset.lengthSqr() >= 225) continue;
            Kind kind = light.kind;
            float power = kind.intensity(time + light.phase);
            int i = count++;
            positions[i].set((float) offset.x, (float) offset.y, (float) offset.z, kind.radius);
            colors[i].set(kind.red * power, kind.green * power, kind.blue * power, size);
        }
        pass.getUniformSafe("LightCount").setInt(count);
        pass.getUniformSafe("Submerged").setInt(submerged ? 1 : 0);
        river.upload(pass, camera, time, weather.gust());
        if (count > 0) {
            pass.getUniformSafe("SnowOffset").setVector((float) (camera.x - driftX - partial * weather.driftX()),
                    (float) (camera.z - driftZ - partial * weather.driftZ()));
            pass.getUniformSafe("LampPos").setVectors(positions);
            pass.getUniformSafe("LampColor").setVectors(colors);
            pass.getUniformSafe("SolidRows").setIVectors(solids);
        }
        pass.getUniformSafe("GridEye").setVector((float) (camera.x - origin.getX()),
                (float) (camera.y - origin.getY()), (float) (camera.z - origin.getZ()));
        pass.getUniformSafe("ClipToLocal").setMatrix(clipToLocal);
        pass.getUniformSafe("FogBounds").setVector(submerged ? 0.3f : 1.6f + coveredDistance,
                submerged ? 13f : weather.visibility() + coveredDistance);
    }
}
