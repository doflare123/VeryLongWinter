package necrodwarf.verylongwinter.client;

import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import necrodwarf.verylongwinter.OilLamp;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class LampHands {
    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ItemProperties.register(OilLamp.LAMP.get(),
                ResourceLocation.fromNamespaceAndPath(VeryLongWinter.MODID, "out"),
                (stack, level, player, seed) -> OilLamp.lit(stack) ? 0 : 1));
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        boolean flask = stack.is(OilLamp.FLASK.get());
        if (!flask && !stack.is(OilLamp.LAMP.get())) return;
        var lines = event.getToolTip();
        var options = Minecraft.getInstance().options;
        var use = options.keyUse.getTranslatedKeyMessage();
        if (flask) {
            lines.add(Component.translatable("verylongwinter.flask.description").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("verylongwinter.flask.capacity", OilLamp.CAPACITY / 60)
                    .withStyle(ChatFormatting.GOLD));
        } else {
            lines.add(Component.translatable("verylongwinter.toggle", options.keyShift.getTranslatedKeyMessage(), use)
                    .withStyle(ChatFormatting.AQUA));
        }
        lines.add(Component.translatable("verylongwinter.pair").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("verylongwinter.refill", use, OilLamp.POUR / 20)
                .withStyle(ChatFormatting.AQUA));
    }

    private static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    @SubscribeEvent
    public static void render(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        if (SnowEscape.renderHands(event)) return;
        var stack = event.getItemStack();
        boolean flask = stack.is(OilLamp.FLASK.get());
        if (player == null || !(flask || stack.is(OilLamp.LAMP.get()) || stack.is(Items.LANTERN))) return;
        event.setCanceled(true);
        var pose = event.getPoseStack();
        var buffers = event.getMultiBufferSource();
        float partial = event.getPartialTick();
        boolean right = (event.getHand() == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        int side = right ? 1 : -1;
        float t = player.isUsingItem() && player.getUseItem().is(OilLamp.LAMP.get())
                ? player.getTicksUsingItem() + partial : 0;
        float raise = ease(t, 0, 17) * (1 - ease(t, OilLamp.POUR - 16, OilLamp.POUR));
        float tilt = ease(t, 15, 29) * (1 - ease(t, 36, 47));
        var gait = SnowGait.sample(player, partial);
        float sway = gait == null ? 0 : gait.swing() * gait.weight();
        float breath = Mth.sin((player.tickCount + partial) * .095f);
        float swing = Mth.sin(event.getSwingProgress() * Mth.PI);
        float x = flask ? .47f - .36f * raise : .51f - .30f * raise;
        float y = flask ? -.37f + .49f * raise : -.07f - .045f * raise;
        float z = flask ? -.76f - .17f * raise : -.94f + .01f * raise;
        pose.pushPose();
        pose.translate(side * x + .019f * sway, y + breath * .008f - event.getEquipProgress() * .65f
                - swing * .07f, z - swing * .13f);
        boolean lit = OilLamp.lit(stack);
        int light = lit ? LightTexture.pack(14, LightTexture.sky(event.getPackedLight())) : event.getPackedLight();
        if (!player.isInvisible() && mc.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
            pose.pushPose();
            // The skin's wrist is at y=10, with the right arm on negative model X.
            pose.mulPose(Axis.YP.rotationDegrees(side * (9 + 17 * raise)));
            pose.mulPose(Axis.XP.rotationDegrees(flask ? -56 + 8 * raise : -67));
            pose.scale(-.80f, 1.32f, -.80f);
            pose.translate(side * 6f / 16, -10f / 16, 0);
            if (right) renderer.renderRightHand(pose, buffers, light, player);
            else renderer.renderLeftHand(pose, buffers, light, player);
            pose.popPose();
        }
        if (flask) {
            pose.translate(-side * .045f, .025f, -.09f);
            pose.mulPose(Axis.ZP.rotationDegrees(side * (7 + 118 * tilt)));
            pose.scale(.57f, .57f, .57f);
        } else {
            pose.translate(-side * .075f, -.027f, -.095f);
            pose.mulPose(Axis.ZP.rotationDegrees(-6 * sway + side * (breath * 1.4f + swing * 14)));
            pose.mulPose(Axis.YP.rotationDegrees(side * 24));
            pose.scale(.60f, .60f, .60f);
            pose.translate(0, -2f / 16, 0);
        }
        drawItem(stack, pose, buffers, event.getPackedLight());
        pose.popPose();
    }

    static void drawItem(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        Minecraft mc = Minecraft.getInstance();
        if (stack.is(Items.LANTERN)) {
            pose.translate(-.5f, -.5f, -.5f);
            mc.getBlockRenderer().renderSingleBlock(Blocks.LANTERN.defaultBlockState(), pose, buffers,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } else {
            mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, OilLamp.lit(stack) ? LightTexture.FULL_BRIGHT : light,
                    OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
        }
    }
}
