package necrodwarf.verylongwinter;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Supplier;

public final class OilLamp extends Item {
    public static final int POUR = 60;
    public static final int CAPACITY = 600;
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VeryLongWinter.MODID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, VeryLongWinter.MODID);
    // Seconds remaining. A negative value means the wick is out.
    private static final Supplier<DataComponentType<Integer>> FUEL = COMPONENTS.register("kerosene_seconds",
            () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(-CAPACITY, CAPACITY))
                    .networkSynchronized(ByteBufCodecs.INT).build());
    public static final Supplier<OilLamp> LAMP = ITEMS.register("oil_lamp", OilLamp::new);
    public static final Supplier<Item> FLASK = ITEMS.registerSimpleItem("kerosene_flask", new Properties().stacksTo(8));

    static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                event.accept(LAMP.get());
                event.accept(FLASK.get());
            }
        });
    }

    private OilLamp() {
        super(new Properties().stacksTo(1));
    }

    static int fuel(ItemStack stack) {
        return stack.getOrDefault(FUEL.get(), CAPACITY);
    }

    public static boolean lit(ItemStack stack) {
        return stack.is(Items.LANTERN) || stack.is(LAMP.get()) && fuel(stack) > 0;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof Player player) || player.tickCount % 20 != 0
                || (player.getMainHandItem() != stack && player.getOffhandItem() != stack)) return;
        int remaining = fuel(stack);
        if (remaining > 0) stack.set(FUEL.get(), remaining - 1);
    }

    private static ItemStack other(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? player.getOffhandItem() : player.getMainHandItem();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack lamp = player.getItemInHand(hand);
        int remaining = fuel(lamp);
        if (!player.isShiftKeyDown() && other(player, hand).is(FLASK.get()) && Math.abs(remaining) < CAPACITY) {
            if (!level.isClientSide && remaining > 0) lamp.set(FUEL.get(), -remaining);
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(lamp);
        }
        if (remaining == 0) {
            player.displayClientMessage(Component.translatable("verylongwinter.empty"), true);
            return InteractionResultHolder.fail(lamp);
        }
        if (!level.isClientSide) {
            lamp.set(FUEL.get(), -remaining);
            level.playSound(null, player.blockPosition(), remaining > 0 ? SoundEvents.CANDLE_EXTINGUISH :
                    SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, .45f, .9f);
            player.getCooldowns().addCooldown(this, 10);
        }
        return InteractionResultHolder.sidedSuccess(lamp, level.isClientSide);
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) { return POUR; }

    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int left) {
        if (!level.isClientSide && entity instanceof Player player) {
            if (!other(player, player.getUsedItemHand()).is(FLASK.get())) player.stopUsingItem();
            else if (left == 38) level.playSound(null, player.blockPosition(), SoundEvents.BOTTLE_FILL,
                    SoundSource.PLAYERS, .55f, .72f);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide && entity instanceof Player player) {
            ItemStack flask = other(player, player.getUsedItemHand());
            if (flask.is(FLASK.get()) && Math.abs(fuel(stack)) < CAPACITY) {
                flask.consume(1, player);
                stack.set(FUEL.get(), CAPACITY);
                player.getCooldowns().addCooldown(this, 15);
                level.playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, .5f, 1);
            }
        }
        return stack;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack old, ItemStack next, boolean changed) {
        return changed || !next.is(this);
    }

    @Override public boolean isBarVisible(ItemStack stack) { return true; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * Math.abs(fuel(stack)) / CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xe9a64a; }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        int seconds = Math.abs(fuel(stack));
        lines.add(Component.translatable("verylongwinter.lamp.description").withStyle(ChatFormatting.GRAY));
        String state = seconds == 0 ? "empty" : lit(stack) ? "burning" : "unlit";
        lines.add(Component.translatable("verylongwinter." + state)
                .withStyle(seconds == 0 ? ChatFormatting.RED : ChatFormatting.GOLD));
        if (seconds > 0) lines.add(Component.translatable("verylongwinter.fuel", seconds / 60, seconds % 60));
    }
}
