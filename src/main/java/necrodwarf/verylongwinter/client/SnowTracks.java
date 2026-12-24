package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.VeryLongWinter;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.concurrent.ConcurrentHashMap;

import static necrodwarf.verylongwinter.SnowDepth.*;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class SnowTracks {
    private static boolean released;
    private static boolean escaping;

    @SubscribeEvent
    public static void jump(LivingEvent.LivingJumpEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (event.getEntity() != player || !WinterClient.active()) return;
        // Holding the escape key must not immediately launch another jump.
        escaping = player.hasData(VeryLongWinter.POCKET);
        released = false;
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        var player = event.getEntity();
        var input = event.getInput();
        if (!input.jumping) {
            released = true;
            escaping = false;
        }
        if (escaping) input.jumping = false;
        if (player.hasData(VeryLongWinter.POCKET)) {
            input.forwardImpulse = input.leftImpulse = 0;
            input.jumping &= released && player.onGround();
        }
    }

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
        escaping = false;
        SnowGait.clear();
        if (level == null) chunks.clear();
        else chunks.values().forEach(tracks -> tracks.tiles().keySet().forEach(SnowTracks::dirty));
    }

}
