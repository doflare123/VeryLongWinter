package necrodwarf.verylongwinter.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import necrodwarf.verylongwinter.SnowClimb;
import necrodwarf.verylongwinter.OilLamp;
import necrodwarf.verylongwinter.SnowDepth;
import necrodwarf.verylongwinter.SnowWalking;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.lwjgl.glfw.GLFW;

import static necrodwarf.verylongwinter.SnowClimb.ease;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class SnowEscape {
    private static LocalPlayer owner;
    private static SnowWalking.Pocket pocket;
    private static SnowClimb.Path path;
    private static SnowLamp mainLamp, offLamp;
    private static float worldProjection;
    private static int age, hits, climb, feedback;
    private static boolean held, suppressJump;
    private static float pressedAt = -1;

    static void reset() {
        mainLamp = offLamp = null;
        owner = null;
        pocket = null;
        path = null;
        age = hits = climb = feedback = 0;
        pressedAt = -1;
    }

    private static boolean locked() {
        var player = Minecraft.getInstance().player;
        return player != null && player.isAlive() && (owner == player || player.hasData(VeryLongWinter.POCKET));
    }

    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (locked()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (!locked()) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private static void discard(KeyMapping key) {
        while (key.consumeClick()) {
            // Do not queue an item change for the first free tick.
        }
    }

    @SubscribeEvent
    public static void lockSlots(ClientTickEvent.Pre event) {
        if (!locked()) return;
        var options = Minecraft.getInstance().options;
        for (var key : options.keyHotbarSlots) discard(key);
        discard(options.keySwapOffhand);
        discard(options.keyDrop);
        discard(options.keyInventory);
        discard(options.keyPickItem);
    }

    static Vec3 lampLight(boolean main, float partial, Vec3 camera, Vec3 held) {
        SnowLamp lamp = main ? mainLamp : offLamp;
        if (lamp == null) return held;
        return held.lerp(lamp.base().add(0, .21, 0).subtract(camera), SnowLamp.grounded(age + partial, climb + partial));
    }

    @SubscribeEvent
    public static void placedLamps(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || owner == null
                || owner != Minecraft.getInstance().player || (mainLamp == null && offLamp == null)) return;
        worldProjection = event.getProjectionMatrix().m11();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (SnowLamp.grounded(age + partial, climb + partial) < 1) return;
        if (mainLamp != null && SnowLamp.lamp(owner.getMainHandItem())) mainLamp.renderWorld(event, owner.getMainHandItem());
        if (offLamp != null && SnowLamp.lamp(owner.getOffhandItem())) offLamp.renderWorld(event, owner.getOffhandItem());
    }

    // Keep fast taps between input ticks and ignore keyboard repeat.
    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (owner != null && path == null && mc.screen == null && event.getAction() == GLFW.GLFW_PRESS
                && mc.options.keyJump.matches(event.getKey(), event.getScanCode())) {
            pressedAt = age + mc.getTimer().getGameTimeDeltaPartialTick(false);
        }
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player != event.getEntity()) return;
        var input = event.getInput();
        boolean down = mc.options.keyJump.isDown();
        boolean tap = down && !held;
        if (!down) suppressJump = false;
        if (suppressJump) input.jumping = false;
        held = down;
        var current = player.getExistingDataOrNull(VeryLongWinter.POCKET);
        if (!SnowWalking.walking(player) || !player.isAlive()) {
            reset();
            return;
        }
        if (owner == null && current == null) return;
        if (owner != player || (path == null && pocket != current) || (current != null && current != pocket)) {
            reset();
            if (current == null) return;
            owner = player;
            pocket = current;
            mainLamp = SnowLamp.place(player, pocket, InteractionHand.MAIN_HAND);
            offLamp = SnowLamp.place(player, pocket, InteractionHand.OFF_HAND);
        }
        suppressJump = down;
        input.jumping = false;
        input.forwardImpulse = input.leftImpulse = 0;
        if (feedback > 0) feedback--;
        if (path == null && (tap || pressedAt >= 0) && player.onGround() && mc.screen == null) {
            hits = SnowClimb.press(hits, pressedAt >= 0 ? pressedAt : age);
            feedback = 10;
            if (hits == 2) path = SnowClimb.plan(player, pocket);
        }
        pressedAt = -1;
        age++;
        if (path == null) return;

        // Feed normal travel so collisions and movement packets still apply.
        if (climb >= SnowClimb.DURATION || player.position().distanceToSqr(path.at(climb)) > .25) {
            reset();
            return;
        }
        Vec3 step = path.at(++climb).subtract(player.position());
        player.setDeltaMovement(step);
        player.fallDistance = 0;
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (owner == null || owner != mc.player || path != null || mc.options.hideGui || mc.screen != null) return;
        var gui = event.getGuiGraphics();
        int width = Math.min(148, gui.guiWidth() - 24);
        int x = (gui.guiWidth() - width) / 2;
        int y = Math.max(6, gui.guiHeight() / 2 - 38);
        float time = age + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        int cursor = x + Math.round(width * SnowClimb.cursor(time));
        int zone = x + Math.round(width * SnowClimb.target(hits));
        int half = Math.round(width * SnowClimb.HALF_ZONE);
        int ink = feedback > 4 ? (hits == 0 ? 0xffff9785 : 0xffaeefbc) : 0xffedf5fc;
        gui.fill(x - 2, y - 2, x + width + 2, y + 7, 0xd0111923);
        gui.fill(x, y, x + width, y + 5, 0xff566775);
        gui.fill(zone - half, y, zone + half, y + 5, 0xff62bc79);
        gui.fill(cursor - 2, y - 3, cursor + 2, y + 8, 0xff19222b);
        gui.fill(cursor - 1, y - 3, cursor + 1, y + 8, ink);
        var label = mc.options.keyJump.getTranslatedKeyMessage().copy().append("   " + hits + "/2");
        int center = x + width / 2;
        int pad = mc.font.width(label) / 2 + 5;
        gui.fill(center - pad, y + 7, center + pad, y + 22, 0xb0111923);
        gui.drawCenteredString(mc.font, label, center, y + 11, ink);
    }

    private static float push(float partial) {
        if (hits == 0) return 0;
        float t = 10 - feedback + partial;
        return ease(t, 0, 3) * (1 - ease(t, 3, 10));
    }

    private static float lean(float partial) {
        return ease(age + partial, 0, 9) * (1 - ease(climb + partial, 19, SnowClimb.DURATION));
    }

    public static float cameraDrop(float partial) {
        if (owner == null || Minecraft.getInstance().getCameraEntity() != owner) return 0;
        float drop = .58f;
        if (mainLamp != null || offLamp != null) {
            double surface = pocket.pos().getY() + SnowDepth.layers(pocket.snow()) / 8.0;
            drop = Mth.clamp((float) (owner.getEyeHeight() + pocket.floor() - surface - .80), .08f, drop);
        }
        return lean(partial) * (drop - .12f * push(partial) - .1f * ease(climb + partial, 4, 17));
    }

    @SubscribeEvent
    public static void angle(ViewportEvent.ComputeCameraAngles event) {
        if (owner == null || event.getCamera().getEntity() != owner) return;
        float partial = (float) event.getPartialTick();
        boolean lamp = mainLamp != null || offLamp != null;
        event.setPitch(Mth.lerp((lamp ? .94f : .82f) * lean(partial), event.getPitch(), (lamp ? 39 : 54) - 6 * push(partial)));
    }

    static boolean renderHands(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (owner == null || owner != mc.player) return false;
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND || owner.isInvisible()
                || !(mc.getEntityRenderDispatcher().getRenderer(owner) instanceof PlayerRenderer renderer)) return true;
        float partial = event.getPartialTick();
        float push = push(partial);
        float pull = ease(climb + partial, 6, 24);
        var pose = event.getPoseStack();
        for (int side = -1; side <= 1; side += 2) {
            float reach = ease(age + partial, side + 1, side + 9);
            Vec3 wrist = new Vec3(side * (.34f + .08f * pull), -.31f - .53f * (1 - reach) - .12f * push - .52f * pull,
                    -.94f + .19f * pull - .09f * push);
            SnowLamp lamp = mainLamp != null && mainLamp.side() == side ? mainLamp : offLamp;
            float grip = 0;
            int light = event.getPackedLight();
            if (lamp != null && lamp.side() == side && SnowLamp.lamp(owner.getItemInHand(lamp.hand()))) {
                var stack = owner.getItemInHand(lamp.hand());
                float projection = worldProjection / RenderSystem.getProjectionMatrix().m11();
                wrist = lamp.animate(event, stack, age + partial, climb + partial, wrist, projection);
                grip = SnowLamp.grip(age + partial, climb + partial);
                if (OilLamp.lit(stack)) {
                    light = LightTexture.pack(14, LightTexture.sky(light));
                }
            }
            pose.pushPose();
            pose.translate(wrist.x, wrist.y, wrist.z);
            pose.mulPose(Axis.YP.rotationDegrees(side * Mth.lerp(grip, 16, 9)));
            pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(grip, -65 - 14 * push - 11 * pull, -67)));
            float width = Mth.lerp(grip, .82f, .8f);
            pose.scale(-width, 1.32f, -width);
            pose.translate(side * 6f / 16, -10f / 16, 0);
            if (side > 0) renderer.renderRightHand(pose, event.getMultiBufferSource(), light, owner);
            else renderer.renderLeftHand(pose, event.getMultiBufferSource(), light, owner);
            pose.popPose();
        }
        return true;
    }
}
