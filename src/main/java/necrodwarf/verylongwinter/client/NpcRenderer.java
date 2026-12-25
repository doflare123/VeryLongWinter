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

    private NpcRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .4F);
    }

    @Override protected int getBlockLightLevel(WinterNpc npc, net.minecraft.core.BlockPos pos) {
        int light = super.getBlockLightLevel(npc,pos);
        // Keep the face readable against the backlight at the threshold.
        if (npc.home()!=null && npc.level().getBlockState(npc.home().offset(3,1,-4)).is(net.minecraft.world.level.block.Blocks.LANTERN)
                && npc.home().closerToCenterThan(npc.position(), 6)) return Math.max(light,11);
        return light;
    }

    @Override public ResourceLocation getTextureLocation(WinterNpc npc) {
        return npc.role() == WinterNpc.Role.HUNTER ? HUNTER : KEEPER;
    }

    static final class Model extends HierarchicalModel<WinterNpc> {
        private final ModelPart root = NpcGeometry.layer().bakeRoot();
        private final ModelPart head = root.getChild("head");
        private final ModelPart rifle = root.getChild("rifle");
        private final ModelPart jaw = root.getChild("jaw");
        private final ModelPart body = root.getChild("body");
        private final ModelPart right = root.getChild("rightArm");
        private final ModelPart left = root.getChild("leftArm");
        private final ModelPart rightLeg = root.getChild("rightLeg");
        private final ModelPart leftLeg = root.getChild("leftLeg");

        @Override public ModelPart root() { return root; }

        private static float pulse(float t, float length) {
            return Mth.sin(Mth.PI * Mth.clamp(t / length, 0, 1));
        }

        @Override public void setupAnim(WinterNpc npc, float stride, float speed, float age, float yaw, float pitch) {
            root.getAllParts().forEach(ModelPart::resetPose);
            float t = npc.frozen() >= 0 ? npc.frozen() : Math.max(0, npc.level().getGameTime() - npc.started() + age - npc.tickCount);
            rifle.visible = npc.aiming();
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
                        ? Mth.clamp((t-82)/16,0,1) : 1;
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
            switch (npc.action()) {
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
            if (npc.action() == WinterNpc.Action.SPEAK) {
                jaw.y += Math.max(0, .8F * Mth.sin(t * 1.23F) + .23F * Mth.sin(t * .46F));
            }
        }
    }
}
