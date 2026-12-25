package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;
import java.util.Map;

@Mod(VeryLongWinter.MODID)
public final class VeryLongWinter {
    public static final String MODID = "verylongwinter";
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, MODID);
    public static final Supplier<AttachmentType<Boolean>> WINTER =
            ATTACHMENTS.register("winter", () -> AttachmentType.builder(() -> false).build());
    public static final Supplier<AttachmentType<Map<BlockPos, Integer>>> ACCUMULATION =
            ATTACHMENTS.register("snow_accumulation", Snowfall::accumulation);
    public static final Supplier<AttachmentType<SnowDepth.Tracks>> TRACKS =
            ATTACHMENTS.register("snow_tracks", SnowDepth::attachment);
    public static final Supplier<AttachmentType<SnowWalking.Pocket>> POCKET =
            ATTACHMENTS.register("snow_pocket", () -> AttachmentType.<SnowWalking.Pocket>builder(
                    () -> { throw new IllegalStateException("Snow pocket requires a landing"); }).build());
    private static final DeferredRegister<net.minecraft.core.particles.ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MODID);
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, MODID);
    public static final Supplier<SimpleParticleType> FLAKE = PARTICLES.register("flake", () -> new SimpleParticleType(false));
    public static final Supplier<SoundEvent> WIND = SOUNDS.register("wind",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MODID, "wind")));

    public VeryLongWinter(IEventBus bus) {
        OilLamp.register(bus);
        Notebook.register(bus);
        WinterNpc.register(bus);
        HouseScene.BLOCKS.register(bus);
        HouseScene.TYPES.register(bus);
        ATTACHMENTS.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("5")
                .playToServer(Snowfall.Mode.TYPE, Snowfall.Mode.STREAM, (mode, context) ->
                        SnowWalking.setWinter(context.player(), mode.active()))
                .playToServer(SnowDepth.Step.TYPE, SnowDepth.Step.STREAM, (step, context) ->
                        step.apply((ServerPlayer) context.player())));
        PARTICLES.register(bus);
        SOUNDS.register(bus);
    }
}

