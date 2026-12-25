package necrodwarf.verylongwinter.client;

import necrodwarf.verylongwinter.Notebook;
import necrodwarf.verylongwinter.VeryLongWinter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = VeryLongWinter.MODID, value = Dist.CLIENT)
public final class NotebookBadge {
    private static int unread;
    private static long changed;

    static void update(int count) {
        if (count > unread) changed = net.minecraft.Util.getMillis();
        unread = count;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        unread = 0;
    }

    static void ribbon(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + 7, y + 8, 0xff441719);
        g.fill(x, y + 8, x + 2, y + 9, 0xff441719);
        g.fill(x + 5, y + 8, x + 7, y + 9, 0xff441719);
        g.fill(x + 1, y + 1, x + 6, y + 7, 0xffc5392d);
        g.fill(x + 1, y + 1, x + 6, y + 2, 0xffffbc70);
        g.fill(x + 3, y + 3, x + 4, y + 6, 0xffffedbd);
    }

    @SubscribeEvent public static void register(RegisterItemDecorationsEvent event) {
        event.register(Notebook.ITEM.get(), (g, font, stack, x, y) -> {
            if (unread == 0) return false;
            g.pose().pushPose();
            g.pose().translate(0, 0, 210);
            long age = net.minecraft.Util.getMillis() - changed;
            if (age < 2400) {
                int alpha = (int) (90 + 60 * Math.cos(age * Math.PI / 400));
                g.renderOutline(x, y, 16, 16, (alpha << 24) | 0xffcf79);
            }
            ribbon(g, x + 10, y - 1);
            g.pose().popPose();
            return true;
        });
    }

    // Keep the reminder visible even if the notebook was put away or lost.
    @SubscribeEvent public static void hotbar(RenderGuiLayerEvent.Post event) {
        if (unread == 0 || !event.getName().equals(VanillaGuiLayers.HOTBAR)) return;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || player.isSpectator() || mc.options.hideGui || mc.screen != null) return;
        var item = Notebook.ITEM.get();
        if (player.getOffhandItem().is(item)) return;
        for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).is(item)) return;
        var g = event.getGuiGraphics();
        int x = g.guiWidth() / 2 + 124, y = g.guiHeight() - 19;
        var stack = new ItemStack(item);
        g.renderItem(stack, x, y);
        g.renderItemDecorations(mc.font, stack, x, y);
    }
}
