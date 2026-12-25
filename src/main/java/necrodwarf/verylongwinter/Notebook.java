package necrodwarf.verylongwinter;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;

public final class Notebook extends Item {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(VeryLongWinter.MODID);
    public static final Supplier<Notebook> ITEM = ITEMS.register("notebook", Notebook::new);

    static void register(IEventBus bus) {
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) event.accept(ITEM.get());
        });
    }

    private Notebook() {
        super(new Properties().stacksTo(1));
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server) Conversations.readNotebook(server);
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("verylongwinter.notebook.hint").withStyle(ChatFormatting.GRAY));
    }

    // Preserve legacy string values and integer ordinals as already read.
    static void record(CompoundTag journal, String event) {
        if (journal.contains(event)) return;
        var note = new CompoundTag();
        note.putInt("order", journal.size() + 1);
        note.putBoolean("unread", true);
        journal.put(event, note);
    }

    private static int order(CompoundTag journal, String id) {
        return journal.contains(id, Tag.TAG_COMPOUND)
                ? journal.getCompound(id).getInt("order") : journal.getInt(id);
    }

    static int unread(CompoundTag journal) {
        int count = 0;
        for (String id : journal.getAllKeys())
            if (journal.getCompound(id).getBoolean("unread")) count++;
        return count;
    }

    static boolean markRead(CompoundTag journal, int ordinal) {
        for (String id : journal.getAllKeys()) {
            var note = journal.getCompound(id);
            if (note.getInt("order") == ordinal && note.getBoolean("unread")) {
                note.remove("unread");
                return true;
            }
        }
        return false;
    }

    static ListTag entries(CompoundTag journal) {
        var result = new ListTag();
        journal.getAllKeys().stream().sorted(Comparator.comparingInt((String id) -> order(journal, id))
                .thenComparing(Comparator.naturalOrder())).forEach(id -> {
            var entry = new CompoundTag();
            entry.putString("id", id);
            if (journal.getCompound(id).getBoolean("unread")) entry.putInt("unread", order(journal, id));
            entry.putString("text", journal.contains(id, Tag.TAG_STRING) ? journal.getString(id) : id);
            result.add(entry);
        });
        return result;
    }

    static void observe(Player player) {
        var book = Conversations.book(player);
        if (!book.getBoolean("issued") && (player.getInventory().contains(new ItemStack(ITEM.get()))
                || player.addItem(new ItemStack(ITEM.get())))) book.putBoolean("issued", true);

        if (!player.onGround()) return;
        var journal = book.getCompound("journal");
        if (journal.contains("road.ice") && journal.contains("road.gust")) return;
        var level = player.level();
        if (!level.canSeeSky(player.blockPosition().above())) return;
        var snow = SnowWalking.support(player);
        var below = snow == null ? player.getOnPos() : snow.below();
        if (level.getBlockState(below).is(BlockTags.ICE)) record(journal, "road.ice");
        if (snow != null && Storm.at(level.getGameTime()).gust() >= 0.85f) record(journal, "road.gust");
        if (!journal.isEmpty() && !book.contains("journal")) book.put("journal", journal);
    }
}
