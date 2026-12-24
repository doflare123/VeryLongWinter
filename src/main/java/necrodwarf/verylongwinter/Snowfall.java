package necrodwarf.verylongwinter;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
public final class Snowfall {
    private static final int RADIUS = 4;
    private static final int INTERVAL = 100;
    // Each column is visited once per 16 pulses (80 seconds). At average
    // snowfall about 30 visits are needed to grow one vanilla layer.
    private static final int LAYER_COST = 1800;
    static final Codec<Map<BlockPos, Integer>> PROGRESS =
            Codec.mapPair(BlockPos.CODEC.fieldOf("pos"), Codec.INT.fieldOf("amount")).codec().listOf().xmap(entries -> {
                Map<BlockPos, Integer> map = new HashMap<>();
                for (var entry : entries) map.put(entry.getFirst(), entry.getSecond());
                return map;
            }, map -> map.entrySet().stream().map(e -> Pair.of(e.getKey(), e.getValue())).toList());

    static AttachmentType<Map<BlockPos, Integer>> accumulation() {
        return AttachmentType.<Map<BlockPos, Integer>>builder(() -> new HashMap<>())
                .serialize(PROGRESS, map -> !map.isEmpty()).build();
    }

    public record Mode(boolean active) implements CustomPacketPayload {
        public static final Type<Mode> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "winter_mode"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Mode> STREAM = StreamCodec.of(
                (buf, mode) -> buf.writeBoolean(mode.active), buf -> new Mode(buf.readBoolean()));
        @Override public Type<Mode> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        long time = level.getGameTime();
        if (time % INTERVAL != 0 || !level.tickRateManager().runsNormally()) return;
        var storm = Storm.at(time);
        // Share the pulse across chunk borders so a split footprint fades together.
        float pulse = RandomSource.create(level.getSeed() ^ Mth.murmurHash3Mixer((int) (time / INTERVAL))).nextFloat();
        var visited = new HashSet<Long>();
        for (var player : level.players()) {
            if (!player.getData(VeryLongWinter.WINTER) || player.isSpectator()) continue;
            ChunkPos center = player.chunkPosition();
            for (int x = center.x - RADIUS; x <= center.x + RADIUS; x++) {
                for (int z = center.z - RADIUS; z <= center.z + RADIUS; z++) {
                    if (!visited.add(ChunkPos.asLong(x, z))) continue;
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                    if (chunk == null) continue;
                    fade(level, chunk, storm, pulse);
                    int phase = (int) (time / INTERVAL + x * 7 + z * 13) & 15;
                    for (int i = 0; i < 16; i++) {
                        int column = ((i * 16 + phase) * 157) & 255;
                        column ^= column >> 4;
                        accumulate(level, chunk, column & 15, column >> 4, storm);
                    }
                }
            }
        }
    }

    static void fade(ServerLevel level, LevelChunk chunk, Storm storm, float pulse) {
        var tracks = chunk.getExistingDataOrNull(VeryLongWinter.TRACKS);
        float rate = 0.12f + 0.8f * storm.gust();
        if (tracks == null || tracks.tiles().isEmpty() || pulse >= rate) return;
        Map<BlockPos, SnowDepth.Tile> next = new HashMap<>(tracks.tiles());
        var changed = new ArrayList<BlockPos>();
        boolean alongX = Math.abs(storm.driftX()) > Math.abs(storm.driftZ());
        int windX = alongX ? -Mth.sign(storm.driftX()) : 0;
        int windZ = alongX ? 0 : -Mth.sign(storm.driftZ());
        for (var tile : tracks.tiles().values()) {
            BlockPos pos = tile.pos();
            if (chunk.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) != pos.getY()) continue;
            BlockPos upwind = pos.offset(windX, 1, windZ);
            if (pulse >= rate * 0.4f && level.isLoaded(upwind) && level.getBlockState(upwind).isSolidRender(level, upwind)) continue;
            byte[] depths = tile.depths().clone();
            byte[] packed = tile.packed().clone();
            boolean remains = false;
            for (int i = 0; i < depths.length; i++) {
                if (depths[i] > 0) depths[i]--;
                if (packed[i] > 0) packed[i]--;
                remains |= depths[i] > 0 || packed[i] > 0;
            }
            if (remains) next.put(pos, new SnowDepth.Tile(pos, tile.layers(), depths, packed));
            else next.remove(pos);
            changed.add(pos);
        }
        if (!changed.isEmpty()) chunk.setData(VeryLongWinter.TRACKS,
                new SnowDepth.Tracks(Map.copyOf(next), List.copyOf(changed)));
    }

    static void accumulate(ServerLevel level, LevelChunk chunk, int x, int z, Storm storm) {
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight() - 1) return;
        BlockPos top = chunk.getPos().getBlockAt(x, y, z);
        var state = chunk.getBlockState(top);
        int layers = SnowDepth.layers(state);
        if (layers == 0 || (state.is(Blocks.SNOW) && layers == 8)) return;
        BlockPos target = state.is(Blocks.SNOW_BLOCK) ? top.above() : top;
        if (level.getBrightness(LightLayer.BLOCK, target) > 11) return;
        var tracks = chunk.getExistingDataOrNull(VeryLongWinter.TRACKS);
        if (tracks != null && tracks.tiles().containsKey(top)) return;

        var progress = chunk.getData(VeryLongWinter.ACCUMULATION);
        int amount = progress.getOrDefault(top, 0) + Math.round(30 + 65 * storm.gust());
        // Vary the threshold by column to avoid raising the terrain in strips.
        int cost = LAYER_COST + Math.floorMod(Mth.murmurHash3Mixer(top.hashCode()), 721) - 360;
        if (amount < cost) {
            progress.put(top, amount);
            chunk.setUnsaved(true);
            return;
        }
        int count = state.is(Blocks.SNOW_BLOCK) ? 1 : layers + 1;
        var snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, count);
        if (!snow.canSurvive(level, target) || !level.getEntities(null, new AABB(target).inflate(0.01)).isEmpty()) return;
        if (level.setBlockAndUpdate(target, snow)) {
            progress.remove(top);
            chunk.setUnsaved(true);
        }
    }

    public static void clear(LevelChunk chunk, BlockPos pos) {
        var progress = chunk.getExistingDataOrNull(VeryLongWinter.ACCUMULATION);
        if (progress != null && progress.remove(pos) != null) chunk.setUnsaved(true);
    }
}
