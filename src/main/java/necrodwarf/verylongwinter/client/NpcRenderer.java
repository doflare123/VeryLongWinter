package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.VeryLongWinter;
import necrodwarf.verylongwinter.WinterNpc;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class NpcRenderer extends MobRenderer<WinterNpc, NpcRenderer.Model> {
    private static final ResourceLocation TEACHER = texture("teacher");
    private static final ResourceLocation KEEPER = texture("keeper");
    private static final ResourceLocation HUNTER = texture("hunter");

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "textures/entity/" + name + ".png");
    }

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(necrodwarf.verylongwinter.HouseScene.SEAT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        event.registerEntityRenderer(WinterNpc.TYPE.get(), NpcRenderer::new);
    }

    private final Model usual = model;
    private final Model teacher = new Model(true);

    @Override public void render(WinterNpc npc, float yaw, float partial, com.mojang.blaze3d.vertex.PoseStack pose,
                                 net.minecraft.client.renderer.MultiBufferSource buffers, int light) {
        model = npc.teacher() ? teacher : usual;
        super.render(npc,yaw,partial,pose,buffers,light);
    }

    private NpcRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(false), .4F);
    }

    @Override protected int getBlockLightLevel(WinterNpc npc, net.minecraft.core.BlockPos pos) {
        int light = super.getBlockLightLevel(npc,pos);
        // Keep the face readable against the backlight at the threshold.
        if (npc.home()!=null && npc.level().getBlockState(npc.home().offset(3,1,-4)).is(net.minecraft.world.level.block.Blocks.LANTERN)
                && npc.home().closerToCenterThan(npc.position(), 8)) return Math.max(light,11);
        return light;
    }

    @Override public ResourceLocation getTextureLocation(WinterNpc npc) {
        return npc.teacher() ? TEACHER : npc.role() == WinterNpc.Role.HUNTER ? HUNTER : KEEPER;
    }

    static final class Model extends HierarchicalModel<WinterNpc> {
        private final ModelPart root, head, rifle, jaw, body, right, left, rightLeg, leftLeg, work, loaf;
        Model(boolean teacher) {
            root = (teacher ? TeacherGeometry.layer() : NpcGeometry.layer()).bakeRoot();
            head = root.getChild("head");
            rifle = root.getChild("rifle");
            jaw = root.getChild("jaw");
            body = root.getChild("body");
            right = root.getChild("rightArm");
            left = root.getChild("leftArm");
            rightLeg = root.getChild("rightLeg");
            leftLeg = root.getChild("leftLeg");
            work = root.getChild("work");
            loaf = root.getChild("loaf");
        }

        @Override public ModelPart root() { return root; }

        private static float pulse(float t, float length) {
            return Mth.sin(Mth.PI * Mth.clamp(t / length, 0, 1));
        }

        @Override public void setupAnim(WinterNpc npc, float stride, float speed, float age, float yaw, float pitch) {
            root.getAllParts().forEach(ModelPart::resetPose);
            float t = npc.frozen() >= 0 ? npc.frozen() : Math.max(0, npc.level().getGameTime() - npc.started() + age - npc.tickCount);
            rifle.visible = npc.aiming();
            work.visible = npc.home()!=null && !npc.onTask() && (npc.teacher()
                    || npc.stage()==necrodwarf.verylongwinter.HouseScene.Stage.KNOCK
                    || npc.stage()==necrodwarf.verylongwinter.HouseScene.Stage.DONE);
            loaf.visible = npc.action()==WinterNpc.Action.BREAD || npc.action()==WinterNpc.Action.SERVE && t>26;
            boolean hunter = npc.role() == WinterNpc.Role.HUNTER;
            float breath = Mth.sin((age + npc.getId() * 7) * (hunter ? .085F : .065F));
            float step = Mth.cos(stride * .6662F) * speed;
            head.yRot = Mth.clamp(yaw, -65, 65) * Mth.DEG_TO_RAD;
            head.xRot = Mth.clamp(pitch, -40, 45) * Mth.DEG_TO_RAD + breath * .018F;
            rightLeg.xRot = step * 1.3F;
            leftLeg.xRot = -rightLeg.xRot;
            right.xRot = -step;
            left.xRot = step;
            right.zRot = .07F + .025F * breath;
            left.zRot = -right.zRot;
            body.xRot = (hunter ? .015F : .09F) + breath * .012F;
            if (npc.stance() == WinterNpc.Stance.SIT) {
                float sit = npc.home()!=null && npc.action()==WinterNpc.Action.WALK
                        ? Mth.clamp((t-44)/16,0,1) : 1;
                if (npc.action()==WinterNpc.Action.RISE) sit=1-Mth.clamp(t/30,0,1);
                sit = sit*sit*(3-2*sit);
                root.y = 10*sit;
                body.xRot += .35F*Mth.sin(sit*Mth.PI);
                rightLeg.xRot = leftLeg.xRot = -1.48F*sit;
                rightLeg.yRot = .16F;
                leftLeg.yRot = -.16F;
                right.xRot = left.xRot = -.5F;
            } else if (npc.stance() == WinterNpc.Stance.BOW) {
                body.xRot += .7F;
                head.xRot += .48F;
            }
            if (work.visible) {
                float stitch = Mth.sin(age*(npc.teacher()?.38F:.2F));
                body.xRot = .19F;
                head.xRot = .46F + .025F*breath;
                right.xRot = (npc.teacher() ? -.86F : -1.14F)+stitch*.075F;
                right.yRot = -.39F;
                left.xRot = -1.05F;
                left.yRot = .43F;
                work.x = npc.teacher() ? -2+stitch*1.1F : 0;
                work.y = npc.teacher() ? 9.5F+.25F*stitch : 6+stitch*.5F;
                work.z = npc.teacher() ? -10 : -11;
                work.zRot = .2F+stitch*.08F;
            }
            switch (npc.action()) {
                case CROSS -> {
                    float lift = Mth.clamp(Math.min(t,46-t)/6,0,1);
                    float across = pulse(t-21,10)-pulse(t-31,10);
                    right.xRot = Mth.lerp(lift,right.xRot,-1.06F-.95F*pulse(t,17)-.34F*pulse(t-19,23));
                    right.yRot = lift*(-.57F + .48F*across);
                    body.xRot += .28F*pulse(t-34,12);
                    head.xRot += .28F*pulse(t-30,16);
                }
                case SMILE -> {
                    head.zRot += pulse(t,32)*.14F;
                    body.xRot += pulse(t,32)*(.05F+.045F*Mth.sin(t*.8F));
                }
                case SERVE, BREAD -> {
                    float reach = pulse(t,npc.action()==WinterNpc.Action.BREAD ? 55 : 48);
                    body.xRot += .3F*reach;
                    right.xRot -= 1.05F*reach;
                    left.xRot -= 1.12F*reach;
                    right.yRot = -.42F*reach;
                    left.yRot = .42F*reach;
                    loaf.z = -7-5*reach;
                    loaf.y = 11-7*reach;
                    head.xRot += .4F*reach;
                }
                case LOOK -> head.yRot += 1.1F*pulse(t,42);

                case LISTEN -> {
                    head.zRot = (hunter ? -.12F : .1F) + breath * .02F;
                    head.xRot += .18F * pulse(t-3, 12);
                    body.xRot += .08F;
                }
                case SPEAK -> {
                    float gesture = pulse(t-3, hunter ? 18 : 30);
                    head.xRot += .11F * pulse(t, 13) - gesture * .06F + .13F * pulse(t-54, 22);
                    body.xRot += .085F * pulse(t-45, 37);
                    if (hunter) {
                        right.xRot -= gesture * 1.1F;
                        right.zRot += gesture * .23F;
                    } else {
                        body.xRot += gesture * .14F;
                        left.xRot -= gesture * .52F;
                    }
                }
                case WAVE -> {
                    float lift = Mth.clamp(Math.min(t, 34-t) / 8, 0, 1);
                    right.xRot = Mth.lerp(lift, right.xRot, -2.72F);
                    right.zRot -= (.42F + .28F * Mth.sin(t * .55F)) * lift;
                }
                case REACH -> {
                    float reach = pulse(t, 24);
                    body.xRot += reach * .24F;
                    right.xRot -= reach * (1.55F - head.xRot);
                    right.yRot = reach * (head.yRot - .27F);
                }
                default -> {}
            }
            if (rifle.visible) {
                float lift = npc.action()==WinterNpc.Action.REACH ? Mth.clamp((t-12)/12,0,1) : 1;
                rifle.yRot = head.yRot-.14F;
                rifle.xRot = head.xRot - (1-lift)*.94F;
                rifle.y += 3*(1-lift);
                right.xRot = rifle.xRot-1.42F;
                left.xRot = rifle.xRot-1.47F;
                right.yRot = rifle.yRot-.18F;
                left.yRot = rifle.yRot+.65F;
            }
            // Torso pivots at the hips. Move shoulders and neck with it, keeping gaze independent.
            head.z = -12 * Mth.sin(body.xRot);
            head.y = 12 * (1 - Mth.cos(body.xRot));
            right.z = left.z = head.z * 5 / 6;
            right.y = left.y = 2 + head.y * 5 / 6;
            jaw.copyFrom(head);
            if (npc.action()==WinterNpc.Action.SMILE) {
                jaw.xScale=1+.38F*pulse(t,32);
                jaw.y-=.35F*pulse(t,32);
            }
            if (npc.action() == WinterNpc.Action.SPEAK) {
                jaw.y += Math.max(0, .8F * Mth.sin(t * 1.23F) + .23F * Mth.sin(t * .46F));
            }
        }
    }
}
