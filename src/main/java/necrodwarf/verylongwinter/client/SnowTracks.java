package necrodwarf.verylongwinter.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.concurrent.ConcurrentHashMap;

import static necrodwarf.verylongwinter.SnowDepth.*;

public final class SnowTracks {
    private static final ConcurrentHashMap<Long, Tracks> chunks = new ConcurrentHashMap<>();

    public static void receive(LevelChunk chunk, Tracks tracks) {
        if (Minecraft.getInstance().level != chunk.getLevel()) return;
        Tracks old = chunks.put(chunk.getPos().toLong(), tracks);
        if (tracks.changed() != null) tracks.changed().forEach(SnowTracks::dirty);
        else {
            if (old != null) old.tiles().keySet().forEach(SnowTracks::dirty);
            tracks.tiles().keySet().forEach(SnowTracks::dirty);
        }
    }

    private static void dirty(BlockPos pos) {
        Minecraft.getInstance().levelRenderer.setBlocksDirty(pos.getX(), pos.getY(), pos.getZ(),
                pos.getX(), pos.getY(), pos.getZ());
    }

    static void unload(ChunkPos pos) {
        chunks.remove(pos.toLong());
    }

    static Tile get(BlockPos pos) {
        if (!WinterClient.active()) return null;
        Tracks tracks = chunks.get(ChunkPos.asLong(pos));
        return tracks == null ? null : tracks.tiles().get(pos);
    }

    static void reset(ClientLevel level) {
        SnowEscape.reset();
        SnowGait.clear();
        if (level == null) chunks.clear();
        else chunks.values().forEach(tracks -> tracks.tiles().keySet().forEach(SnowTracks::dirty));
    }

}
