package necrodwarf.verylongwinter.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import necrodwarf.verylongwinter.SnowDepth;
import necrodwarf.verylongwinter.SnowWalking;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

/** One distance clock per player. Only the tick can plant a foot. */
public final class SnowGait {
    private static final Map<Player, SnowGait> GAITS = new WeakHashMap<>();
    private static final double STEP = 0.72;
    private static final float REACH = (float) STEP / 2;
    private Vec3 last;
    private double phase, previousPhase;
    private float weight, previousWeight;
    private float forward, lateral;
    private float lift, previousLift, pressure, previousPressure;

    static void clear() {
        GAITS.clear();
    }

    static void tick(Player player, boolean local) {
        SnowGait gait = GAITS.computeIfAbsent(player, key -> new SnowGait());
        gait.advance(player, local);
    }

    private void advance(Player player, boolean local) {
        Vec3 now = player.position();
        Vec3 from = last;
        last = now;
        previousPhase = phase;
        previousWeight = weight;
        previousLift = lift;
        previousPressure = pressure;
        if (from == null || from.distanceToSqr(now) > 2.25 || !player.onGround()
                || player.isPassenger() || player.isSpectator() || player.getAbilities().flying
                || player.isInWaterOrBubble() || player.isInLava() || player.onClimbable()
                || player.isFallFlying() || player.hasData(VeryLongWinter.POCKET)) {
            phase = previousPhase = 0.5;
            weight = previousWeight = 0;
            return;
        }
        double dx = now.x - from.x;
        double dz = now.z - from.z;
        double length = Math.hypot(dx, dz);
        BlockPos ground = SnowWalking.support(player, now.x, now.z, true);
        if (length < 0.0001) {
            weight = Math.max(0, weight - 0.2f);
            return;
        }
        SnowWalking.Effort effort = ground == null ? SnowWalking.FIRM : SnowWalking.underfoot(player, ground);
        if (weight == 0) {
            lift = previousLift = effort.lift();
            pressure = previousPressure = effort.pressure();
        }
        lift = Mth.lerp(0.35f, lift, effort.lift());
        pressure = Mth.lerp(0.35f, pressure, effort.pressure());
        dx /= length;
        dz /= length;
        float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
        float leftX = Mth.cos(yaw);
        float leftZ = Mth.sin(yaw);
        forward = (float) (dz * leftX - dx * leftZ);
        lateral = (float) (dx * leftX + dz * leftZ);
        weight = Math.min(1, weight + 0.3f);
        phase += length / STEP;
        if (!local || ground == null) return;
        for (long contact = (long) previousPhase + 1; contact <= phase; contact++) {
            double ahead = REACH - (phase - contact) * STEP;
            double offset = (contact & 1) == 0 ? 0.12 : -0.12;
            double x = now.x + ahead * dx + offset * leftX;
            double z = now.z + ahead * dz + offset * leftZ;
            BlockPos pos = SnowWalking.support(player, x, z, true);
            if (pos != null) {
                PacketDistributor.sendToServer(SnowDepth.Step.at(pos, x, z,
                        Math.atan2(-leftZ, leftX)));
            }
        }
    }

    record Pose(float stride, float swing, float weight, float step, float lift, float pressure) {}

    static Pose poseAt(double phase, float weight, float lift, float pressure) {
        double angle = phase * Math.PI;
        return new Pose((float) Math.cos(angle), (float) Math.sin(angle), weight, (float) (phase % 2), lift, pressure);
    }

    static Pose sample(Player player, float partial) {
        var gait = GAITS.get(player);
        if (!WinterClient.active() || gait == null || !player.onGround()) return null;
        float strength = Mth.lerp(partial, gait.previousWeight, gait.weight);
        if (strength <= 0) return null;
        return poseAt(Mth.lerp(partial, gait.previousPhase, gait.phase), strength,
                Mth.lerp(partial, gait.previousLift, gait.lift),
                Mth.lerp(partial, gait.previousPressure, gait.pressure));
    }

    public static void animate(PlayerModel<?> model, Player player, float partial) {
        Pose pose = sample(player, partial);
        if (pose == null) return;
        SnowGait gait = GAITS.get(player);
        leg(model.leftLeg, pose, 1, gait.forward, gait.lateral);
        leg(model.rightLeg, pose, -1, gait.forward, gait.lateral);
        if (!player.swinging && !player.isUsingItem()) {
            float turn = pose.stride * pose.weight * gait.forward;
            model.body.yRot += turn * 0.09f;
            if (player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
                model.leftArm.xRot = Mth.lerp(pose.weight, model.leftArm.xRot, 0.32f * pose.stride * gait.forward);
                model.rightArm.xRot = Mth.lerp(pose.weight, model.rightArm.xRot, -0.32f * pose.stride * gait.forward);
            }
        }
        if (!player.isCrouching()) model.body.xRot += 0.075f * pose.weight;
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.jacket.copyFrom(model.body);
    }

    static void leg(ModelPart leg, Pose pose, int side, float forward, float lateral) {
        // Linear travel cancels body motion during stance. Ease forward on the return.
        float progress = (pose.step + (side < 0 ? 1 : 0)) % 2;
        float lift = Math.max(0, -side * pose.swing);
        float reach = (progress < 1 ? 1 - 2 * progress : side * pose.stride) * REACH * 16;
        float pitch = -(float) Math.asin(reach * forward / 12);
        float roll = -(float) Math.asin(reach * lateral / 12);
        leg.xRot = Mth.lerp(pose.weight, leg.xRot, pitch);
        leg.zRot = Mth.lerp(pose.weight, leg.zRot, roll);
        leg.y += pose.weight * (12 * (1 - Mth.cos(pitch) * Mth.cos(roll)) - pose.lift * lift * lift);
    }

    public static boolean bob(PoseStack stack, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || !(mc.getCameraEntity() instanceof Player player)) return false;
        Pose pose = sample(player, partial);
        if (pose == null) return false;
        float transfer = pose.swing * pose.weight * pose.pressure;
        // Short dip at contact, slower recovery as weight shifts to the other foot.
        float contact = Math.max(0, Math.abs(pose.stride) - .55f) / .45f;
        float pressure = contact * contact * pose.weight * pose.pressure;
        stack.translate(0.026f * transfer, 0.052f * pressure, 0);
        stack.mulPose(Axis.ZP.rotationDegrees(0.85f * transfer));
        stack.mulPose(Axis.XP.rotationDegrees(0.42f * pressure));
        return true;
    }

    static boolean moving(Player player, float partial) {
        return sample(player, partial) != null;
    }
}
