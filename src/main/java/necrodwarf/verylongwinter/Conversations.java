package necrodwarf.verylongwinter;

import necrodwarf.verylongwinter.client.DialogueClient;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.IdentityHashMap;
import java.util.Map;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
public final class Conversations {
    public enum Op { OPEN, HISTORY, JOURNAL, PAUSE, RESUME, ADVANCE, CLOSE }

    public record Input(Op op, int id, int value) implements CustomPacketPayload {
        static final Type<Input> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "dialogue_input"));
        static final StreamCodec<RegistryFriendlyByteBuf, Input> CODEC = StreamCodec.of(
                (buf, input) -> { buf.writeEnum(input.op); buf.writeInt(input.id); buf.writeInt(input.value); },
                buf -> new Input(buf.readEnum(Op.class), buf.readInt(), buf.readInt()));
        @Override public Type<Input> type() { return TYPE; }
    }

    public record Page(CompoundTag data) implements CustomPacketPayload {
        static final Type<Page> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "dialogue_page"));
        static final StreamCodec<RegistryFriendlyByteBuf, Page> CODEC = StreamCodec.of(
                (buf, page) -> buf.writeNbt(page.data), buf -> new Page(buf.readNbt()));
        @Override public Type<Page> type() { return TYPE; }
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("6")
                .playToServer(Input.TYPE, Input.CODEC, (input, context) -> handle((ServerPlayer) context.player(), input))
                .playToClient(Page.TYPE, Page.CODEC, (page, context) -> DialogueClient.receive(page.data));
    }

    private static final Map<ServerPlayer, Conversations> ACTIVE = new IdentityHashMap<>();
    private static int sequence;
    private final WinterNpc npc;
    private final Dialogue scene;
    private int revision;

    private static CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    private static CompoundTag book(Player player) {
        return child(child(player.getPersistentData(), Player.PERSISTED_NBT_TAG), "verylongwinter_dialogue");
    }

    private Conversations(ServerPlayer player, WinterNpc npc) {
        this.npc = npc;
        var book = book(player);
        var scenes = child(book, "scenes");
        String key = npc.getUUID() + "_" + npc.role();
        if (scenes.getCompound(key).getBoolean("done")) scenes.remove(key);
        var progress = child(scenes, key);
        progress.putString("name", npc.hasCustomName() ? npc.getName().getString() : "");
        progress.putString("speaker", npc.role() == WinterNpc.Role.HUNTER
                ? "entity.verylongwinter.hunter" : "entity.verylongwinter.npc");
        book.putString("recent", key);
        scene = new Dialogue(npc.role(), progress, child(book, "journal"), player.clientInformation().language());
        ACTIVE.put(player, this);
        show(player);
    }

    private void show(ServerPlayer player) {
        boolean continuation = revision != 0;
        revision = ++sequence;
        npc.playScene(player, scene.step().action(), scene.elapsed(), scene.remaining());
        var data = scene.view();
        data.putBoolean("continuation", continuation);
        data.putInt("id", revision);
        data.putInt("npc", npc.getId());
        send(player, data);
    }

    private static void send(ServerPlayer player, CompoundTag data) {
        PacketDistributor.sendToPlayer(player, new Page(data));
    }

    static boolean busy(WinterNpc npc) {
        return ACTIVE.values().stream().anyMatch(session -> session.npc == npc);
    }

    public static boolean canTalk(Player player, WinterNpc npc) {
        return npc.available() && player.distanceToSqr(npc) <= 16 && valid(player, npc);
    }

    static void open(ServerPlayer player, WinterNpc npc) {
        if (!ACTIVE.containsKey(player) && !busy(npc) && canTalk(player, npc)) new Conversations(player, npc);
    }

    private static boolean valid(Player player, WinterNpc npc) {
        return player.isAlive() && !player.isSpectator() && npc.isAlive() && player.level() == npc.level()
                && player.distanceToSqr(npc) <= 36 && player.hasLineOfSight(npc);
    }

    private static void handle(ServerPlayer player, Input input) {
        var session = ACTIVE.get(player);
        if (session == null) {
            if (input.op == Op.OPEN && player.level().getEntity(input.value) instanceof WinterNpc npc) open(player, npc);
            if (input.op == Op.HISTORY || input.op == Op.JOURNAL) {
                var book = book(player);
                var page = new CompoundTag();
                if (input.op == Op.HISTORY) {
                    var recent = book.getCompound("scenes").getCompound(book.getString("recent"));
                    page.putString("name", recent.getString("name"));
                    page.putString("speaker", recent.getString("speaker"));
                    page.put("lines", recent.getList("lines", 8).copy());
                } else {
                    var notes = book.getCompound("journal");
                    var lines = new ListTag();
                    notes.getAllKeys().stream().sorted().forEach(key -> lines.add(StringTag.valueOf("a" + notes.getString(key))));
                    page.put("lines", lines);
                    page.putBoolean("journal", true);
                }
                send(player, page);
            }
            return;
        }
        if (!valid(player, session.npc) || input.op == Op.CLOSE) {
            session.close(player);
            return;
        }
        if (input.id != session.revision) return;
        var scene = session.scene;
        switch (input.op) {
            case PAUSE, RESUME -> {
                scene.paused = input.op == Op.PAUSE;
                session.npc.freezeScene(scene.paused, scene.elapsed());
            }
            case ADVANCE -> {
                if (scene.advance(input.value)) {
                    if (scene.progress.getBoolean("done")) session.close(player);
                    else session.show(player);
                } else if (!scene.paused) {
                    var correction = new CompoundTag();
                    correction.putInt("sync", session.revision);
                    correction.putInt("wait", scene.remaining());
                    send(player, correction);
                }
            }
            default -> {}
        }
    }

    private void close(ServerPlayer player) {
        ACTIVE.remove(player);
        npc.stopTask();
        var end = new CompoundTag();
        end.putInt("close", revision);
        send(player, end);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var session = ACTIVE.get(player);
        if (session == null) return;
        if (!valid(player, session.npc)) {
            session.close(player);
            return;
        }
        var scene = session.scene;
        if (!scene.paused && scene.remaining() > 0) {
            scene.tick();
            if (scene.remaining() == 0) session.npc.playScene(player, WinterNpc.Action.IDLE, 0, 0);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var session = ACTIVE.remove(event.getEntity());
        if (session != null) session.npc.stopTask();
    }
}
