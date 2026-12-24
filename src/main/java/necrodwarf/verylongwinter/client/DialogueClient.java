package necrodwarf.verylongwinter.client;

import com.mojang.blaze3d.platform.InputConstants;
import necrodwarf.verylongwinter.Conversations.Input;
import necrodwarf.verylongwinter.Conversations.Op;
import necrodwarf.verylongwinter.VeryLongWinter;
import necrodwarf.verylongwinter.WinterNpc;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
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

    @SubscribeEvent public static void input(ClientTickEvent.Pre event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || SnowEscape.locked()) return;
        if (TALK.consumeClick() && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof WinterNpc npc) {
            if (TALK.getKey().equals(mc.options.keySwapOffhand.getKey())) {
                while (mc.options.keySwapOffhand.consumeClick()) { /* owned by this interaction */ }
            }
            send(Op.OPEN, 0, npc.getId());
        } else if (HISTORY.consumeClick()) send(Op.HISTORY, 0, 0);
        else if (JOURNAL.consumeClick()) send(Op.JOURNAL, 0, 0);
    }

    public static void receive(CompoundTag data) {
        var mc = Minecraft.getInstance();
        if (data.contains("close") || data.contains("sync")) {
            if (mc.screen instanceof DialogueScreen screen) screen.control(data);
            return;
        }
        if (data.contains("id") && data.getBoolean("continuation")) {
            if (mc.screen instanceof DialogueScreen screen && screen.live()) screen.update(data);
            else send(Op.CLOSE, data.getInt("id"), 0);
        } else if (mc.screen == null && mc.player != null && mc.player.isAlive()) {
            mc.setScreen(new DialogueScreen(data));
        } else if (data.contains("id")) send(Op.CLOSE, data.getInt("id"), 0);
    }

    // Framing is purely visual. Keep player rotation, collision and first-person camera ownership intact.
    @SubscribeEvent public static void camera(ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof DialogueScreen screen) || !screen.live() || mc.level == null
                || !(mc.level.getEntity(screen.npc()) instanceof WinterNpc npc)) return;
        var camera = event.getCamera();
        var delta = npc.getEyePosition(camera.getPartialTickTime()).subtract(camera.getPosition());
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

    @SubscribeEvent public static void hands(RenderHandEvent event) {
        if (Minecraft.getInstance().screen instanceof DialogueScreen screen && screen.live()) event.setCanceled(true);
    }

    @SubscribeEvent public static void hud(RenderGuiLayerEvent.Pre event) {
        if (Minecraft.getInstance().screen instanceof DialogueScreen) event.setCanceled(true);
    }
}
