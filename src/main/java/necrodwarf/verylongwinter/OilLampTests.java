package necrodwarf.verylongwinter;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(VeryLongWinter.MODID)
@PrefixGameTestTemplate(false)
public final class OilLampTests {
    @GameTest(template = "snow_walk")
    public static void lampCycle(GameTestHelper test) {
        var world = test.getLevel();
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var item = OilLamp.LAMP.get();
        var lamp = new ItemStack(item);
        var flask = new ItemStack(OilLamp.FLASK.get(), 2);
        var hand = InteractionHand.OFF_HAND;
        player.setItemInHand(hand, lamp);
        player.tickCount = 20;
        item.inventoryTick(lamp, world, player, 0, false);
        test.assertTrue(OilLamp.fuel(lamp) == 599, "offhand burn");
        item.use(world, player, hand);
        item.inventoryTick(lamp, world, player, 0, false);
        test.assertTrue(OilLamp.fuel(lamp) == -599, "extinguished");
        var saved = lamp.save(world.registryAccess());
        var restored = ItemStack.parseOptional(world.registryAccess(), (net.minecraft.nbt.CompoundTag) saved);
        test.assertTrue(OilLamp.fuel(restored) == -599, "fuel and wick state after loading");
        item.use(world, player, hand);
        for (int i = 0; i < 601; i++) item.inventoryTick(lamp, world, player, 0, false);
        test.assertTrue(!OilLamp.lit(lamp) && OilLamp.fuel(lamp) == 0, "burnout");
        player.setItemInHand(InteractionHand.MAIN_HAND, flask);
        item.use(world, player, hand);
        test.assertTrue(player.isUsingItem(), "pour started");
        player.releaseUsingItem();
        test.assertTrue(!player.isUsingItem(), "use stopped");
        test.assertTrue(!OilLamp.lit(lamp) && flask.getCount() == 2, "cancel");
        item.use(world, player, hand);
        item.finishUsingItem(lamp, world, player);
        test.assertTrue(OilLamp.fuel(lamp) == 600 && flask.getCount() == 1, "refilled once");
        test.succeed();
    }
}
