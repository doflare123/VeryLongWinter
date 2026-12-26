package necrodwarf.verylongwinter;

import necrodwarf.verylongwinter.client.DialogueClient;
import net.minecraft.nbt.CompoundTag;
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
    public enum Op { OPEN, HISTORY, JOURNAL, PAUSE, RESUME, ADVANCE, CLOSE, READ }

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
        event.registrar("8")
                .playToServer(Input.TYPE, Input.CODEC, (input, context) -> handle((ServerPlayer) context.player(), input))
                .playToClient(Page.TYPE, Page.CODEC, (page, context) -> DialogueClient.receive(page.data));
    }

    private static final Map<ServerPlayer, Conversations> ACTIVE = new IdentityHashMap<>();
    private static int sequence;
    private final WinterNpc npc;
    private final Dialogue scene;
    private final WinterNpc teacher;
    private final String entry;
    private int revision;

    private static CompoundTag child(CompoundTag parent, String key) {
        if (!parent.contains(key)) parent.put(key, new CompoundTag());
        return parent.getCompound(key);
    }

    static CompoundTag book(Player player) {
        return child(child(player.getPersistentData(), Player.PERSISTED_NBT_TAG), "verylongwinter_dialogue");
    }

    private static String sceneKey(WinterNpc npc, String entry) {
        return npc.getUUID() + "_" + npc.role() + (entry == null ? "" : "_" + entry);
    }

    private Conversations(ServerPlayer player, WinterNpc npc, String entry) {
        this.entry = entry;
        this.npc = npc;
        teacher = entry==null ? null : HouseScene.teacher(npc);
        var book = book(player);
        var scenes = child(book, "scenes");
        String key = sceneKey(npc,entry);
        if (scenes.getCompound(key).getBoolean("done")) scenes.remove(key);
        var progress = child(scenes, key);
        progress.putString("name", npc.hasCustomName() ? npc.getName().getString() : "");
        progress.putString("speaker", npc.role() == WinterNpc.Role.HUNTER
                ? "entity.verylongwinter.hunter" : "entity.verylongwinter.npc");
        if (entry!=null) progress.putString("name","Егор Матвеевич");
        book.putString("recent", key);
        boolean fresh = !progress.contains("node");
        scene = new Dialogue(npc.role(), progress, child(book, "journal"), player.clientInformation().language(),entry);
        if (fresh && entry!=null && npc.stage().ordinal()>0) {
            var previous = HouseScene.Stage.values()[npc.stage().ordinal()-1];
            var prior = scenes.getCompound(sceneKey(npc,previous.entry));
            progress.getList("lines",8).addAll(0,prior.getList("lines",8));
        }
        ACTIVE.put(player, this);
        show(player);
    }

    private void show(ServerPlayer player) {
        boolean continuation = revision != 0;
        revision = ++sequence;
        play(player,scene.step().action());
        updateAim();
        var data = scene.view();
        data.putBoolean("continuation", continuation);
        data.putInt("id", revision);
        data.putInt("npc",scene.teacher() && teacher!=null && !entry.equals("shut") ? teacher.getId() : npc.getId());
        data.putBoolean("outside","shut".equals(entry));
        send(player, data);
    }

    private void play(ServerPlayer player, WinterNpc.Action action) {
        var listen = scene.remaining()==0 ? WinterNpc.Action.IDLE : WinterNpc.Action.LISTEN;
        npc.playScene(player,scene.teacher() ? listen : action,scene.elapsed(),scene.remaining());
        if (teacher!=null) teacher.playScene(player,scene.teacher() || scene.step().id().equals("both")
                ? action : listen,scene.elapsed(),scene.remaining());
    }

    private void stop() {
        npc.stopTask();
        if (teacher!=null) teacher.stopTask();
    }

    private void updateAim() {
        if (entry != null) npc.aim(scene.step().id().equals("aim") || scene.step().id().equals("armed") && scene.elapsed()>=12);
    }

    private static void send(ServerPlayer player, CompoundTag data) {
        PacketDistributor.sendToPlayer(player, new Page(data));
    }

    static boolean busy(WinterNpc npc) {
        return ACTIVE.values().stream().anyMatch(session -> session.npc == npc || session.teacher == npc);
    }

    public static boolean canTalk(Player player, WinterNpc npc) {
        return (npc.home()==null || !npc.teacher() && switch (npc.stage()) {
            case ENTER, COAT, EXIT -> true;
            default -> false;
        })
                && npc.available() && player.distanceToSqr(npc) <= 16 && valid(player, npc);
    }

    static void open(ServerPlayer player, WinterNpc npc) {
        if (ACTIVE.containsKey(player) || busy(npc) || !canTalk(player,npc)) return;
        if (npc.home()==null) new Conversations(player,npc,null);
        else approach(player,npc,true);
    }

    static void visit(ServerPlayer player, HouseScene.Target hit) {
        var npc = hit.npc();
        if (ACTIVE.containsKey(player) || busy(npc) || !npc.available() || !player.isAlive() || player.isSpectator()) return;
        if (npc.stage()==HouseScene.Stage.EXIT) {
            approach(player,npc,true);
            return;
        }
        String entry = npc.stage().entry;
        if (Scenario.forRole(npc.role()).get(entry)==null) return;
        if (hit.seat()) {
            if (!HouseScene.sit(player,npc)) return;
            var progress = book(player).getCompound("scenes").getCompound(sceneKey(npc,entry));
            if (progress.getBoolean("done")) return;
        }
        new Conversations(player,npc,entry);
    }

    private static void approach(ServerPlayer player, WinterNpc npc, boolean manual) {
        var stage = npc.stage();
        var door = npc.home();
        if (npc.teacher() || door==null || !npc.available() || busy(npc) || !player.isAlive() || player.isSpectator()) return;
        boolean inside = player.getZ()<door.getZ() && player.getZ()>door.getZ()-8
                && Math.abs(player.getX()-door.getX()-.5)<3.6 && Math.abs(player.getY()-door.getY())<1.6;
        boolean near = door.closerToCenterThan(player.position(),3.2);
        boolean eligible = switch (stage) {
            case ENTER -> inside;
            case COAT -> inside && near;
            case EXIT -> near && player.getZ()>=door.getZ()+1.3;
            case KNOCK -> manual;
            default -> false;
        };
        if (!eligible || Scenario.forRole(npc.role()).get(stage.entry)==null) return;
        var saved = book(player).getCompound("scenes").getCompound(sceneKey(npc,stage.entry));
        if (!manual && saved.contains("node")) return;
        new Conversations(player,npc,stage.entry);
    }

    private void finish(ServerPlayer player) {
        if (entry==null) return;
        if (entry.equals("inspect")) player.stopRiding();
        if (entry.equals("shut")) {
            var book = book(player);
            var prior = book.getCompound("scenes").getCompound(sceneKey(npc,"inspect"));
            HouseScene.remember(child(book,"journal"),prior.getString("opinion"));
        }
        npc.stage(HouseScene.Stage.values()[npc.stage().ordinal()+1]);
    }

    private boolean present(ServerPlayer player) {
        if (entry==null) return valid(player,npc);
        return npc.isAlive() && player.isAlive() && !player.isSpectator() && player.level()==npc.level()
                && (entry.equals("settle") || entry.equals("inspect") ? player.getVehicle() instanceof HouseScene.Seat
                : npc.home().closerToCenterThan(player.position(),10));
    }

    private static boolean valid(Player player, WinterNpc npc) {
        return player.isAlive() && !player.isSpectator() && npc.isAlive() && player.level() == npc.level()
                && player.distanceToSqr(npc) <= 36 && player.hasLineOfSight(npc);
    }

    private static void notifyReader(ServerPlayer player) {
        var data = new CompoundTag();
        data.putInt("unread", Notebook.unread(book(player).getCompound("journal")));
        send(player, data);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) notifyReader(player);
    }

    static void readNotebook(ServerPlayer player) {
        if (ACTIVE.containsKey(player) || !player.isAlive()) return;
        var page = new CompoundTag();
        page.put("entries", Notebook.entries(book(player).getCompound("journal")));
        send(player, page);
    }

    private static void handle(ServerPlayer player, Input input) {
        var session = ACTIVE.get(player);
        if (session == null) {
            if (input.op == Op.OPEN && player.level().getEntity(input.value) instanceof WinterNpc npc) open(player, npc);
            if (input.op == Op.JOURNAL) readNotebook(player);
            if (input.op == Op.READ && Notebook.markRead(book(player).getCompound("journal"), input.value))
                notifyReader(player);
            if (input.op == Op.HISTORY) {
                var book = book(player);
                var page = new CompoundTag();
                var recent = book.getCompound("scenes").getCompound(book.getString("recent"));
                page.putString("name", recent.getString("name"));
                page.putString("speaker", recent.getString("speaker"));
                page.put("lines", recent.getList("lines", 8).copy());
                send(player, page);
            }
            return;
        }
        if (!session.present(player) || input.op == Op.CLOSE) {
            session.close(player);
            return;
        }
        if (input.id != session.revision) return;
        var scene = session.scene;
        switch (input.op) {
            case PAUSE, RESUME -> {
                scene.paused = input.op == Op.PAUSE;
                session.npc.freezeScene(scene.paused, scene.elapsed());
                if (session.teacher!=null) session.teacher.freezeScene(scene.paused,scene.elapsed());
                if (player.getVehicle() instanceof HouseScene.Seat seat) seat.pause(scene.paused);
            }
            case ADVANCE -> {
                if (scene.advance(input.value)) {
                    if (scene.progress.getBoolean("done")) {
                        session.finish(player);
                        session.close(player);
                        notifyReader(player);
                    } else session.show(player);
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
        if (player.getVehicle() instanceof HouseScene.Seat seat) seat.pause(false);
        stop();
        var end = new CompoundTag();
        end.putInt("close", revision);
        send(player, end);
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var session = ACTIVE.get(player);
        if (session == null) {
            if (player.tickCount % 5 == 0) {
                for (var host : player.level().getEntitiesOfClass(WinterNpc.class,player.getBoundingBox().inflate(10))) {
                    approach(player,host,false);
                    if (ACTIVE.containsKey(player)) return;
                }
            }
            if (player.tickCount % 20 == 0 && player.isAlive() && SnowWalking.walking(player)) {
                var book = book(player);
                int before = book.getCompound("journal").size();
                Notebook.observe(player);
                if (before != book.getCompound("journal").size()) notifyReader(player);
            }
            return;
        }
        if (!session.present(player)) {
            session.close(player);
            return;
        }
        var scene = session.scene;
        if (!scene.paused && scene.remaining() > 0) {
            scene.tick();
            if (session.entry!=null) HouseScene.tick(session.npc,scene,player);
            if (scene.remaining() == 0) session.play(player, WinterNpc.Action.IDLE);
            session.updateAim();
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        var session = ACTIVE.remove(event.getEntity());
        if (session != null) session.stop();
    }
}
