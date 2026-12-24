package necrodwarf.verylongwinter.client;

import com.mojang.math.Axis;
import necrodwarf.verylongwinter.OilLamp;
import necrodwarf.verylongwinter.SnowDepth;
import necrodwarf.verylongwinter.SnowWalking;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static necrodwarf.verylongwinter.SnowClimb.ease;

// A visual prop only. The original stack continues to burn in its own slot.
record SnowLamp(InteractionHand hand, int side, Vec3 base, Quaternionf rotation) {
    static boolean lamp(ItemStack stack) {
        return stack.is(Items.LANTERN) || stack.is(OilLamp.LAMP.get());
    }

    static SnowLamp place(LocalPlayer player, SnowWalking.Pocket pocket, InteractionHand hand) {
        if (!lamp(player.getItemInHand(hand))) return null;
        int side = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1 : -1;
        float yaw = player.getYRot();
        Vec3 forward = Vec3.directionFromRotation(0, yaw);
        Vec3 right = new Vec3(-forward.z, 0, forward.x);
        var world = player.level();
        double top = pocket.pos().getY() + SnowDepth.layers(pocket.snow()) / 8.0;
        Quaternionf rotation = Axis.YP.rotationDegrees(180 - yaw + side * 24);
        for (double distance : new double[]{1, .78, .55, .35}) {
            Vec3 spot = player.position().add(forward.scale(.90 * distance)).add(right.scale(side * .62 * distance));
            BlockPos column = BlockPos.containing(spot.x, top - .001, spot.z);
            for (int dy = 1; dy >= -1; dy--) {
                BlockPos pos = column.above(dy);
                var state = world.getBlockState(pos);
                int layers = SnowDepth.layers(state);
                if (layers == 0 && !state.isSolidRender(world, pos)) continue;
                double surface = pos.getY() + (layers == 0 ? 1 : layers / 8.0);
                if (Math.abs(surface - top) > .45) break;
                Vec3 base = new Vec3(spot.x, surface, spot.z);
                if (world.noCollision(new AABB(base, base.add(0, .45, 0)).inflate(.12, 0, .12))) {
                    return new SnowLamp(hand, side, base, rotation);
                }
                break;
            }
        }
        return new SnowLamp(hand, side, pocket.pos().getCenter().with(Direction.Axis.Y, top), rotation);
    }

    static float grip(float age, float climb) {
        return 1 - ease(age, 9, 16) * (1 - ease(climb, 1, 9));
    }

    static float grounded(float age, float climb) {
        return ease(age, 0, 9) * (1 - ease(climb, 9, 20));
    }

    void renderWorld(RenderLevelStageEvent event, ItemStack stack) {
        Vec3 offset = base.subtract(event.getCamera().getPosition());
        var pose = event.getPoseStack();
        var mc = Minecraft.getInstance();
        var buffers = mc.renderBuffers().bufferSource();
        pose.pushPose();
        pose.translate(offset.x, offset.y + .3, offset.z);
        pose.mulPose(rotation);
        pose.scale(.6f, .6f, .6f);
        LampHands.drawItem(stack, pose, buffers, LevelRenderer.getLightColor(mc.level, BlockPos.containing(base)));
        pose.popPose();
    }

    // Match the world model at contact and the ordinary first-person grip at both ends.
    Vec3 animate(RenderHandEvent event, ItemStack stack, float age, float climb, Vec3 brace, float projection) {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Quaternionf inverse = new Quaternionf(camera.rotation()).conjugate();
        Vector3f local = inverse.transform(base.add(0, .3, 0).subtract(camera.getPosition()).toVector3f());
        // After a turn the handle may be behind the eye. Reach in from off screen
        // instead of dragging the model through the near clipping plane.
        if (local.z > -.32f) {
            local.x = Math.copySign(Math.max(.95f, Math.abs(local.x)), local.x);
            local.z = -.32f;
        }
        float ground = grounded(age, climb);
        float low = ease(climb, 9, 19) * (1 - ease(climb, 20, 36));
        Vec3 held = new Vec3(side * (.435 + .09 * low), -.172 - .06 * low, -1.035 + .06 * low);
        Vec3 center = held.lerp(new Vec3(local.x * projection, local.y * projection, local.z), ground);
        center = center.add(0, .055 * Math.sin(Math.PI * ground), 0);
        Quaternionf orientation = Axis.YP.rotationDegrees(side * 24).slerp(inverse.mul(rotation), ground);
        if (ground < 1) {
            var pose = event.getPoseStack();
            pose.pushPose();
            pose.translate(center.x, center.y, center.z);
            float scale = .6f * (1 + ground * (projection - 1));
            pose.scale(scale, scale, .6f);
            pose.mulPose(orientation);
            LampHands.drawItem(stack, pose, event.getMultiBufferSource(), event.getPackedLight());
            pose.popPose();
        }
        float release = 1 - grip(age, climb);
        Vector3f handle = orientation.transform(new Vector3f(0, .14f, 0));
        Vec3 grip = center.add(side * .075, .102, .095)
                .lerp(center.add(handle.x + side * .06, handle.y, handle.z + .08), ground);
        return grip.lerp(brace, release);
    }
}
