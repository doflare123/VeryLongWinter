package necrodwarf.verylongwinter.client;

import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.forge.event.ForgeVeilPostProcessingEvent;
import necrodwarf.verylongwinter.Snowfall;
import necrodwarf.verylongwinter.SnowWalking;
import necrodwarf.verylongwinter.Storm;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class WinterClient {
    private static final ResourceLocation PASS = ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "winter");
    private static Storm weather = Storm.at(0);
    private static float outside;
    private static float coveredDistance;
    private static LocalPlayer modePlayer;
    private static boolean enabled = true;
    private static volatile boolean running;
    private static WindLoop wind;
    private static final WinterLights LIGHTS = new WinterLights();

    @SubscribeEvent
    public static void captureCamera(RenderLevelStageEvent event) {
        if (running && event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            LIGHTS.capture(event);
        }
    }

    @SubscribeEvent
    public static void lighting(ForgeVeilPostProcessingEvent.Pre event) {
        if (running && PASS.equals(event.getName())) LIGHTS.upload(event.getPipeline(), weather, coveredDistance);
    }

    public static boolean active() { return running; }

    @SubscribeEvent
    public static void snowModels(ModelEvent.ModifyBakingResult event) {
        for (var block : java.util.List.of(Blocks.SNOW, Blocks.SNOW_BLOCK)) {
            for (var state : block.getStateDefinition().getPossibleStates()) {
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                        (key, model) -> new SnowModel(model));
            }
        }
    }
    static Storm storm() { return weather; }
    static float exposure() { return outside; }

    @SubscribeEvent
    public static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(VeryLongWinter.FLAKE.get(), sprites ->
                (type, level, x, y, z, dx, dy, dz) -> new Flake(level, x, y, z, dy > 0, sprites));
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(LiteralArgumentBuilder.<CommandSourceStack>literal("winter").executes(context -> {
            enabled = !enabled;
            context.getSource().sendSuccess(() -> Component.translatable(enabled ? "verylongwinter.on" : "verylongwinter.off"), false);
            return 1;
        }));
    }

    @SubscribeEvent
    public static void unload(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
        if (event.getLevel().isClientSide()) SnowTracks.unload(event.getChunk().getPos());
    }

    @SubscribeEvent
    public static void leave(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) SnowTracks.reset(null);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        boolean next = enabled && level != null && mc.player != null && level.dimension() == Level.OVERWORLD;
        if (modePlayer != mc.player || next != running) {
            modePlayer = mc.player;
            if (modePlayer != null && mc.getConnection() != null) {
                SnowWalking.setWinter(modePlayer, next);
                PacketDistributor.sendToServer(new Snowfall.Mode(next));
            }
        }
        if (next != running) {
            running = next;
            SnowTracks.reset(level);
            var post = VeilRenderSystem.renderer().getPostProcessingManager();
            if (running) {
                post.add(PASS);
            } else {
                post.remove(PASS);
                LIGHTS.clear();

                outside = 0;
                coveredDistance = 0;
                if (wind != null) mc.getSoundManager().stop(wind);
                wind = null;
            }
        }
        if (!running || mc.isPaused()) return;

        for (var player : level.players()) SnowGait.tick(player, player == mc.player);
        weather = Storm.at(level.getGameTime());
        BlockPos eye = BlockPos.containing(mc.player.getEyePosition());
        boolean submerged = mc.gameRenderer.getMainCamera().getFluidInCamera() == FogType.WATER;
        boolean exposed = !submerged && level.canSeeSky(eye);
        outside = Mth.clamp(outside + (exposed ? 0.06f : -0.12f), 0, 1);
        float shelter = exposed || submerged ? 0 : roofRadius(level, eye);
        coveredDistance += (shelter - coveredDistance) * 0.25f;
        if (wind == null || (level.getGameTime() % 40 == 0 && !mc.getSoundManager().isActive(wind))) {
            wind = new WindLoop();
            mc.getSoundManager().play(wind);
        }
        LIGHTS.tick(level, eye, weather);
        if (!submerged) snow(level, eye);
    }

    private static void snow(ClientLevel level, BlockPos eye) {
        var random = level.random;
        for (int i = 0; i < 13 + 36 * weather.gust(); i++) {
            boolean low = i % 5 == 0;
            double radius = i % 3 == 0 ? 6 : 16;
            double x = eye.getX() + (random.nextDouble() * 2 - 1) * radius - weather.driftX() * 14;
            double z = eye.getZ() + (random.nextDouble() * 2 - 1) * radius - weather.driftZ() * 14;
            int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            double y = low ? ground + 0.22 + random.nextDouble() * 0.38 : eye.getY() - 3 + random.nextDouble() * 11;
            if (y < ground || Math.abs(y - eye.getY()) > 9) continue;
            level.addParticle(VeryLongWinter.FLAKE.get(), x, y, z, 0, low ? 1 : 0, 0);
        }
    }

    // Estimate a clear foreground under the roof. Never fade out the storm beyond it.
    private static float roofRadius(ClientLevel level, BlockPos eye) {
        BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
        for (int r = 1; r <= 12; r++) {
            for (var direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                if (level.canSeeSky(probe.setWithOffset(eye, direction.getStepX() * r, 0, direction.getStepZ() * r))) {
                    return r;
                }
            }
        }
        return 12;
    }

    @SubscribeEvent
    public static void waterOverlay(RenderBlockScreenEffectEvent event) {
        if (running && event.getOverlayType() == RenderBlockScreenEffectEvent.OverlayType.WATER) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        if (!running || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        FogType fluid = event.getCamera().getFluidInCamera();
        if (fluid != FogType.NONE && fluid != FogType.WATER) return;
        boolean underwater = fluid == FogType.WATER;
        float end = underwater ? 13f : weather.visibility() + coveredDistance;
        if (event.getFarPlaneDistance() <= end) return;
        event.setNearPlaneDistance(underwater ? 0.3f : 1.6f + coveredDistance);
        event.setFarPlaneDistance(end);
        event.setFogShape(FogShape.SPHERE);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void color(ViewportEvent.ComputeFogColor event) {
        if (!running) return;
        FogType fluid = event.getCamera().getFluidInCamera();
        if (fluid == FogType.WATER) {
            event.setRed(0.027f);
            event.setGreen(0.105f);
            event.setBlue(0.13f);
            return;
        }
        if (fluid != FogType.NONE) return;
        float snow = weather.gust();
        event.setRed(0.115f + 0.085f * snow);
        event.setGreen(0.164f + 0.097f * snow);
        event.setBlue(0.224f + 0.105f * snow);
    }

    @SubscribeEvent
    public static void sway(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (!running || mc.player == null || !mc.options.bobView().get() || !mc.options.getCameraType().isFirstPerson()) return;
        float partial = (float) event.getPartialTick();
        if (SnowGait.moving(mc.player, partial)) return;
        float stride = Mth.lerp(partial, mc.player.walkDistO, mc.player.walkDist) * Mth.PI;
        float strength = Mth.lerp(partial, mc.player.oBob, mc.player.bob);
        event.setRoll(event.getRoll() + 1.8f * strength * Mth.sin(stride));
    }
}

