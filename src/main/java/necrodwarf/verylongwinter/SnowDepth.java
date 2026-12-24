package necrodwarf.verylongwinter;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import necrodwarf.verylongwinter.client.SnowTracks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentSyncHandler;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.attachment.IAttachmentHolder;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SnowDepth {
    public static final int GRID = 16;
    public static final int UNITS = 4; // Quarter pixels let shallow prints fade in several stages.
    private static final int RADIUS = 5;
    public static final int PACK_LIMIT = 48;
    private static final int PACK_STEP = 16;

    public static int layers(BlockState state) {
        if (state.is(Blocks.SNOW_BLOCK)) return 8;
        return state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
    }

    public record Tile(BlockPos pos, int layers, byte[] depths, byte[] packed) {
        private static final Codec<Tile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Tile::pos),
                Codec.intRange(1, 8).fieldOf("layers").forGetter(Tile::layers),
                Codec.BYTE_BUFFER.fieldOf("depths").forGetter(t -> ByteBuffer.wrap(t.depths)),
                Codec.BOOL.optionalFieldOf("quarterPixels", false).forGetter(t -> true),
                Codec.BYTE_BUFFER.optionalFieldOf("packed").forGetter(t -> java.util.Optional.of(ByteBuffer.wrap(t.packed)))
        ).apply(instance, (pos, layers, bytes, quarterPixels, savedPack) -> {
            byte[] data = new byte[GRID * GRID];
            bytes.get(data);
            if (!quarterPixels) {
                for (int i = 0; i < data.length; i++) data[i] *= UNITS;
            }
            byte[] packed = new byte[data.length];
            if (savedPack.isPresent()) savedPack.get().get(packed);
            else for (int i = 0; i < data.length; i++) packed[i] = (byte) Math.min(PACK_STEP, data[i]);
            return new Tile(pos, layers, data, packed);
        }));

        public int depth(int x, int z) {
            return depths[z * GRID + x];
        }
    }

    // Immutable snapshots for saving and rendering. Only the changed tile travels on a step.
    public record Tracks(Map<BlockPos, Tile> tiles, List<BlockPos> changed) {
        Tracks update(BlockPos pos, Tile tile) {
            var next = new HashMap<>(tiles);
            if (tile == null) next.remove(pos);
            else next.put(pos, tile);
            return new Tracks(Map.copyOf(next), List.of(pos));
        }
    }

    private static final Tracks EMPTY = new Tracks(Map.of(), null);
    static final Codec<Tracks> CODEC = Tile.CODEC.listOf().xmap(list -> {
        Map<BlockPos, Tile> map = new HashMap<>();
        for (Tile tile : list) map.put(tile.pos, tile);
        return new Tracks(Map.copyOf(map), null);
    }, tracks -> java.util.List.copyOf(tracks.tiles.values()));

    public static AttachmentType<Tracks> attachment() {
        return AttachmentType.builder(() -> EMPTY).serialize(CODEC, tracks -> !tracks.tiles.isEmpty())
                .sync(new Sync()).build();
    }

    private static final class Sync implements AttachmentSyncHandler<Tracks> {
        @Override
        public void write(RegistryFriendlyByteBuf buf, Tracks value, boolean initialSync) {
            boolean full = initialSync || value.changed == null;
            buf.writeBoolean(full);
            if (full) {
                buf.writeVarInt(value.tiles.size());
                for (Tile tile : value.tiles.values()) writeTile(buf, tile.pos, tile);
            } else {
                buf.writeVarInt(value.changed.size());
                for (BlockPos pos : value.changed) writeTile(buf, pos, value.tiles.get(pos));
            }
        }

        private void writeTile(RegistryFriendlyByteBuf buf, BlockPos pos, Tile tile) {
            buf.writeBlockPos(pos);
            buf.writeByte(tile == null ? 0 : tile.layers);
            if (tile != null) buf.writeBytes(tile.depths).writeBytes(tile.packed);
        }

        @Override
        public Tracks read(IAttachmentHolder holder, RegistryFriendlyByteBuf buf, Tracks previous) {
            boolean full = buf.readBoolean();
            int count = buf.readVarInt();
            var tiles = new HashMap<BlockPos, Tile>();
            if (!full && previous != null) tiles.putAll(previous.tiles);
            var changed = new java.util.ArrayList<BlockPos>();
            for (int i = 0; i < count; i++) {
                BlockPos pos = buf.readBlockPos();
                if (!full) changed.add(pos);
                int layers = buf.readUnsignedByte();
                if (layers == 0) tiles.remove(pos);
                else {
                    byte[] data = new byte[GRID * GRID];
                    buf.readBytes(data);
                    byte[] packed = new byte[GRID * GRID];
                    buf.readBytes(packed);
                    tiles.put(pos, new Tile(pos, layers, data, packed));
                }
            }
            Tracks result = new Tracks(Map.copyOf(tiles), full ? null : List.copyOf(changed));
            SnowTracks.receive((LevelChunk) holder, result);
            return result;
        }
    }

    public static void clear(LevelChunk chunk, BlockPos pos) {
        Tracks tracks = chunk.getExistingDataOrNull(VeryLongWinter.TRACKS);
        if (tracks != null && tracks.tiles.containsKey(pos)) {
            chunk.setData(VeryLongWinter.TRACKS, tracks.update(pos.immutable(), null));
        }
    }

    static void land(Player player, BlockPos center, int impact) {
        double angle = -Math.toRadians(player.getYRot());
        double dx = Math.sin(angle), dz = Math.cos(angle);
        int height = layers(player.level().getBlockState(center));
        Step step = Step.at(center, player.getX(), player.getZ(), angle);
        for (int side : new int[]{-1, 1}) {
            step.stamp(player, height, step.x + (int) Math.round(side * 2.5 * dz),
                    step.z - (int) Math.round(side * 2.5 * dx), dx, dz, impact);
        }
    }

    public record Step(BlockPos center, int x, int z, byte heading) implements CustomPacketPayload {
        public static final Type<Step> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "step"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Step> STREAM = StreamCodec.of(
                (buf, step) -> {
                    buf.writeBlockPos(step.center);
                    buf.writeInt(step.x);
                    buf.writeInt(step.z);
                    buf.writeByte(step.heading);
                }, buf -> new Step(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readByte()));

        public static Step at(BlockPos pos, double x, double z, double angle) {
            return new Step(pos, (int) Math.round(x * GRID), (int) Math.round(z * GRID),
                    (byte) Math.round(angle * 128 / Math.PI));
        }

        @Override
        public Type<Step> type() { return TYPE; }

        public void apply(ServerPlayer player) {
            var level = player.serverLevel();
            if (level.dimension() != Level.OVERWORLD || player.isSpectator() || player.isPassenger()
                    || player.getAbilities().flying || !center.closerToCenterThan(player.position(), 2)
                    || Math.abs(x - center.getX() * (double) GRID - 8) > 8
                    || Math.abs(z - center.getZ() * (double) GRID - 8) > 8) return;
            BlockState state = level.getBlockState(center);
            int height = layers(state);
            double feet = center.getY() + height / 8.0 - (state.is(Blocks.SNOW) ? 0.125 : 0);
            if (height == 0 || Math.abs(player.getY() - feet) > 0.65) return;
            double dx = Math.sin(heading * Math.PI / 128);
            double dz = Math.cos(heading * Math.PI / 128);
            stamp(player, height, x, z, dx, dz, 0);
        }

        private void stamp(Player player, int height, int cx, int cz, double dx, double dz, int impact) {
            var level = player.level();
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos((cx - RADIUS) >> 4, center.getY(), (cz - RADIUS) >> 4),
                    new BlockPos((cx + RADIUS - 1) >> 4, center.getY(), (cz + RADIUS - 1) >> 4))) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
                if (chunk == null || layers(chunk.getBlockState(pos)) != height) continue;
                Tracks tracks = chunk.getExistingDataOrNull(VeryLongWinter.TRACKS);
                if (tracks == null) tracks = EMPTY;
                Tile old = tracks.tiles.get(pos);
                byte[] depths = old == null ? new byte[GRID * GRID] : old.depths.clone();
                byte[] packed = old == null ? new byte[GRID * GRID] : old.packed.clone();
                int thickness = SnowWalking.thickness(chunk, pos, height);
                int target = SnowWalking.landingUnits(chunk.getBlockState(pos), thickness, impact);
                int limit = impact >= 2 ? target : Math.min(8 * UNITS, Math.min(thickness * 2 * UNITS - 1, target + 6));
                if (imprint(depths, packed, cx - pos.getX() * GRID, cz - pos.getZ() * GRID,
                        dx, dz, target, limit, impact >= 2)) {
                    BlockPos key = pos.immutable();
                    chunk.setData(VeryLongWinter.TRACKS, tracks.update(key, new Tile(key, height, depths, packed)));
                }
            }
        }
    }

    // Seven pixels long, with a clipped toe, a narrower arch and a squared heel.
    static boolean imprint(byte[] depths, byte[] packed, int cx, int cz, double dx, double dz,
                           int target, int limit, boolean landing) {
        boolean changed = false;
        for (int z = Math.max(0, cz - RADIUS); z < Math.min(GRID, cz + RADIUS); z++) {
            for (int x = Math.max(0, cx - RADIUS); x < Math.min(GRID, cx + RADIUS); x++) {
                double rx = x + 0.5 - cx;
                double rz = z + 0.5 - cz;
                double along = rx * dx + rz * dz;
                double across = Math.abs(rx * dz - rz * dx);
                double width = along > 2.8 ? 1.45 : along > 0 ? 2.2 : along > -1.6 ? 1.35 : 1.85;
                if (along < -3.2 || along > 3.8 || across > width) continue;
                int i = z * GRID + x;
                // Fresh powder gives way at once. Each pass over a packed heel
                // adds only a half or quarter pixel, even after drifting snow.
                int increment = packed[i] >= PACK_STEP * 2 ? 1 : 2;
                int fresh = landing ? target : Math.round(target * (1 - 0.8f * packed[i] / PACK_LIMIT));
                int next = Math.min(limit, Math.max(fresh, depths[i] + increment));
                int density = Math.min(PACK_LIMIT, packed[i] + PACK_STEP);
                if (next <= depths[i] && packed[i] == density) continue;
                depths[i] = (byte) Math.max(depths[i], next);
                packed[i] = (byte) density;
                changed = true;
            }
        }
        return changed;
    }
}
