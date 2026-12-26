package necrodwarf.verylongwinter.client;

import com.mojang.blaze3d.platform.InputConstants;
import necrodwarf.verylongwinter.Conversations;
import necrodwarf.verylongwinter.Conversations.Input;
import necrodwarf.verylongwinter.Conversations.Op;
import necrodwarf.verylongwinter.VeryLongWinter;
import necrodwarf.verylongwinter.WinterNpc;
import necrodwarf.verylongwinter.HouseScene;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class DialogueClient {
    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.verylongwinter." + name, KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, code, "key.categories.verylongwinter");
    }
    static final KeyMapping TALK = key("talk", GLFW.GLFW_KEY_F);
    static final KeyMapping HISTORY = key("history", GLFW.GLFW_KEY_H);
    static final KeyMapping JOURNAL = key("journal", GLFW.GLFW_KEY_J);

    @SubscribeEvent public static void register(RegisterKeyMappingsEvent event) {
        event.register(TALK);
        event.register(HISTORY);
        event.register(JOURNAL);
    }

    static void send(Op op, int id, int value) {
        if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new Input(op, id, value));
    }

    private static WinterNpc target;
    private static HouseScene.Target house;

    private static WinterNpc findTarget(Minecraft mc) {
        var player = mc.player;
        if (player == null || mc.screen != null || SnowEscape.locked() || mc.getCameraEntity() != player) return null;
        if (mc.hitResult instanceof EntityHitResult hit) {
            return hit.getEntity() instanceof WinterNpc npc && Conversations.canTalk(player, npc) ? npc : null;
        }
        if (TALK.isUnbound()) return null;
        var look = player.getLookAngle();
        var eye = player.getEyePosition();
        WinterNpc best = null;
        double alignment = .95;
        for (var npc : player.level().getEntitiesOfClass(WinterNpc.class, player.getBoundingBox().inflate(4))) {
            double score = Math.max(look.dot(npc.getEyePosition().subtract(eye).normalize()),
                    look.dot(npc.getBoundingBox().getCenter().subtract(eye).normalize()));
            if (score > alignment && Conversations.canTalk(player, npc)) {
                best = npc;
                alignment = score;
            }
        }
        return best;
    }

    @SubscribeEvent public static void input(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        house = mc.player != null && mc.screen == null && !SnowEscape.locked()
                && mc.hitResult instanceof BlockHitResult block && block.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
                ? HouseScene.target(mc.player,block.getBlockPos()) : null;
        target = house == null ? findTarget(mc) : house.npc();
        if (mc.player == null || mc.screen != null || SnowEscape.locked()) return;
        if (TALK.consumeClick() && target != null && house == null) {
            if (TALK.getKey().equals(mc.options.keySwapOffhand.getKey())) {
                while (mc.options.keySwapOffhand.consumeClick()) { /* owned by this interaction */ }
            }
            send(Op.OPEN, 0, target.getId());
        } else if (HISTORY.consumeClick()) send(Op.HISTORY, 0, 0);
        else if (JOURNAL.consumeClick()) send(Op.JOURNAL, 0, 0);
    }

    private static Component talkKey() {
        if (TALK.isUnbound()) return Component.translatable("verylongwinter.right_click");
        var binding = TALK.getKey();
        int code = binding.getValue();
        if (binding.getType() == InputConstants.Type.KEYSYM && code >= GLFW.GLFW_KEY_A && code <= GLFW.GLFW_KEY_Z)
            return Component.literal(Character.toString(code));
        return TALK.getTranslatedKeyMessage();
    }

    @SubscribeEvent public static void hint(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (target == null || target.level() != mc.level || !target.isAlive() || mc.screen != null
                || mc.options.hideGui || mc.getOverlay() != null) return;
        var g = event.getGuiGraphics();
        var font = mc.font;
        var label = Component.translatable(house==null ? "verylongwinter.talk_hint"
                : house.seat() ? (house.npc().stage()==HouseScene.Stage.TABLE ? "verylongwinter.inspect" : "verylongwinter.sit")
                : house.npc().stage()==HouseScene.Stage.EXIT ? "verylongwinter.listen" : "verylongwinter.knock");
        var key = house==null ? talkKey() : Component.translatable("verylongwinter.right_click");
        int width = Math.max(17, font.width(key) + 10);
        int total = width + 6 + font.width(label);
        int x = (g.guiWidth() - total) / 2;
        int y = g.guiHeight() / 2 + 23;
        int right = x + width;
        // Stepped corners and a raised key face, drawn on the GUI pixel grid.
        g.fill(x + 2, y + 1, x + total + 5, y + 16, 0x990f141a);
        g.fill(x + total + 5, y + 3, x + total + 7, y + 14, 0x990f141a);
        g.fill(x + 1, y, right - 1, y + 18, 0xff241f1b);
        g.fill(x, y + 1, right, y + 17, 0xff241f1b);
        g.fill(x + 1, y + 2, right - 1, y + 16, 0xff917758);
        g.fill(x + 2, y + 1, right - 2, y + 14, 0xfffff1cf);
        g.fill(x + 2, y + 3, right - 2, y + 14, 0xffe6cfa4);
        g.drawString(font, key, x + (width - font.width(key)) / 2, y + 4, 0xff30251b, false);
        g.drawString(font, label, right + 6, y + 5, 0xffffeed2, true);
    }

    public static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        if (data.contains("unread")) {
            NotebookBadge.update(data.getInt("unread"));
            return;
        }
        if (data.contains("close") || data.contains("sync")) {
            if (mc.screen instanceof DialogueScreen screen) screen.control(data);
            return;
        }
        if (data.contains("id") && data.getBoolean("continuation")) {
            if (mc.screen instanceof DialogueScreen screen && screen.live()) screen.update(data);
            else send(Op.CLOSE, data.getInt("id"), 0);
        } else if (mc.screen == null && mc.player != null && mc.player.isAlive()) {
            mc.setScreen(data.contains("entries") ? new NotebookScreen(data.getList("entries", 10)) : new DialogueScreen(data));
        } else if (data.contains("id")) send(Op.CLOSE, data.getInt("id"), 0);
    }

    // Framing is purely visual. Keep player rotation, collision and first-person camera ownership intact.
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof DialogueScreen screen) || !screen.live() || mc.level == null
                || !(mc.level.getEntity(screen.npc()) instanceof WinterNpc npc)) return;
        var camera = event.getCamera();
        var point = (screen.knocking() || screen.outside()) && npc.home() != null
                ? net.minecraft.world.phys.Vec3.atBottomCenterOf(npc.home()).add(0, 1.65, .4)
                : npc.getEyePosition(camera.getPartialTickTime());
        if (npc.home()!=null) {
            var origin = net.minecraft.world.phys.Vec3.atBottomCenterOf(npc.home());
            point = switch (screen.node()) {
                case "boots_turn","turn","undress","dress" -> origin.add(1,.36,-1);
                case "sign" -> origin.add(2.4,1.8,-6.2);
                case "both" -> origin.add(1.5,1.25,-5);
                case "inspect","close_book" -> origin.add(1,1.22,-4);
                case "soup","finish_food" -> origin.add(2,1.3,-4);
                case "icon" -> origin.add(3,2.4,-7);
                case "stove","fire" -> origin.add(-2,1,-2);
                default -> point;
            };
        }
        var delta = point.subtract(camera.getPosition());
        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));
        float blend = screen.focus();
        event.setYaw(Mth.rotLerp(blend, event.getYaw(), yaw));
        event.setPitch(Mth.lerp(blend, event.getPitch(), pitch + 8));
    }

    @SubscribeEvent public static void lens(ViewportEvent.ComputeFov event) {
        if (event.usedConfiguredFov() && Minecraft.getInstance().screen instanceof DialogueScreen screen && screen.live()) {
            event.setFOV(Mth.clamp(event.getFOV() * screen.zoom(), 30, 110));
        }
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void hands(RenderHandEvent event) {
        if (!(Minecraft.getInstance().screen instanceof DialogueScreen screen) || !screen.live()) return;
        event.setCanceled(true);
        if (screen.knocking()) KnockHand.render(event, screen.cueTime(event.getPartialTick()));
    }

    @SubscribeEvent public static void hud(RenderGuiLayerEvent.Pre event) {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof DialogueScreen || screen instanceof NotebookScreen) event.setCanceled(true);
    }
}
