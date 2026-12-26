package necrodwarf.verylongwinter.client;

import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.client.event.RenderHandEvent;

import static necrodwarf.verylongwinter.HouseScene.*;

/** Camera-space gesture, sampled from the paused or live dialogue clock. */
final class KnockHand {
    private static float smooth(float t, float start, float end) {
        float x = Mth.clamp((t-start)/(end-start), 0, 1);
        return x*x*(3-2*x);
    }

    private static float strike(float t, int contact) {
        // Accelerate into the wood, then recoil more slowly.
        float windup = Mth.clamp((t-contact+3)/3, 0, 1);
        return windup*windup*(1-smooth(t, contact, contact+4));
    }

    static void render(RenderHandEvent event, float t) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isInvisible() || event.getHand() != InteractionHand.MAIN_HAND
                || t >= LAST_KNOCK+12 || mc.getCameraEntity() != player
                || !(mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;

        int side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float lift = smooth(t, 0, FIRST_KNOCK-3)*(1-smooth(t, LAST_KNOCK+3, LAST_KNOCK+12));
        float press = strike(t,FIRST_KNOCK) + .89f*strike(t,SECOND_KNOCK) + strike(t,LAST_KNOCK);
        float drift = .018f*Mth.sin(t*.32f);
        var pose = event.getPoseStack();
        pose.pushPose();
        // Pivot at the knuckles. Mirror the whole arc for a left-handed player.
        pose.translate(side*(.48f-.32f*lift-.085f*press+drift),
                -.82f+.89f*lift-.082f*press+drift, -.49f-.11f*lift-.30f*press);
        pose.mulPose(Axis.YP.rotationDegrees(side*(24-8*press)));
        pose.mulPose(Axis.XP.rotationDegrees(-43-21*press));
        pose.mulPose(Axis.YP.rotationDegrees(side*26));
        pose.scale(-.83f,1.32f,-.83f);
        pose.translate(side*6f/16,-10f/16,0);
        int light = event.getPackedLight();
        light = LightTexture.pack(Math.max(7,LightTexture.block(light)),LightTexture.sky(light));
        if (side > 0) renderer.renderRightHand(pose,event.getMultiBufferSource(),light,player);
        else renderer.renderLeftHand(pose,event.getMultiBufferSource(),light,player);
        pose.popPose();
    }
}
