package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(VeryLongWinter.MODID)
@PrefixGameTestTemplate(false)
public final class NpcTests {
    private static final BlockPos BASE = new BlockPos(2, 1, 2);

    @GameTest(template = "snow_walk")
    public static void pocketNotebook(GameTestHelper test) {
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        var journal = new CompoundTag();
        journal.putString("keeper.boots", "Старая запись");
        Conversations.book(player).put("journal", journal);
        test.setBlock(BASE, Blocks.ICE);
        var pos = test.absolutePos(BASE);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        player.setOnGround(true);
        Notebook.observe(player);
        Notebook.observe(player);
        test.assertTrue(player.getInventory().countItem(Notebook.ITEM.get()) == 1, "duplicate notebook");
        test.assertTrue(journal.contains("road.ice"), "missing ice observation");
        var saved = journal.copy();
        Notebook.record(saved, "hunter.ditch");
        Notebook.record(saved, "road.ice");
        var entries = Notebook.entries(saved);
        test.assertTrue(entries.size() == 3 && entries.equals(Notebook.entries(saved)), "reread changed journal");
        test.assertTrue(entries.getCompound(0).getString("text").equals("Старая запись"), "legacy text lost");
        test.assertTrue(entries.getCompound(1).getString("text").equals("road.ice"), "wrong order");
        test.assertTrue(entries.getCompound(2).getString("text").equals("hunter.ditch"), "last entry lost");
        test.assertTrue(Notebook.unread(saved) == 2, "old notes should start read");
        test.assertTrue(Notebook.markRead(saved, entries.getCompound(2).getInt("unread")), "read failed");
        var reload = saved.copy();
        Notebook.record(reload, "hunter.ditch");
        test.assertTrue(!Notebook.markRead(reload, 3) && Notebook.unread(reload) == 1, "read marker lost");
        test.assertTrue(Notebook.markRead(reload, 2) && Notebook.unread(reload) == 0, "badge stuck");
        test.succeed();
    }

    private static WinterNpc setup(GameTestHelper test) {
        test.setBlock(BASE, Blocks.STONE);
        test.setBlock(BASE.east(), Blocks.STONE);
        test.setBlock(BASE.east().above(), Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
        return test.spawn(WinterNpc.TYPE.get(), BASE.above());
    }

    @GameTest(template = "snow_walk")
    public static void walkToLever(GameTestHelper test) {
        for (int x = 1; x <= 5; x++) test.setBlock(new BlockPos(x, 1, 2), Blocks.STONE);
        var pos = new BlockPos(5, 2, 2);
        test.setBlock(pos, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
        var npc = test.spawn(WinterNpc.TYPE.get(), new BlockPos(1, 2, 2));
        npc.pose(WinterNpc.Stance.SIT);
        npc.travel(test.absolutePos(pos), true);
        test.succeedWhen(() -> {
            test.assertTrue(npc.stance() == WinterNpc.Stance.STAND, "still seated");
            test.assertTrue(test.getBlockState(pos).getValue(LeverBlock.POWERED), "failed to approach lever");
        });
    }

    @GameTest(template = "snow_walk")
    public static void talkAvailability(GameTestHelper test) {
        var npc = setup(test);
        var player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(npc.position().add(0, 0, 2));
        test.assertTrue(Conversations.canTalk(player, npc), "nearby NPC unavailable");
        npc.playScene(player, WinterNpc.Action.IDLE, 0, 0);
        test.assertTrue(!Conversations.canTalk(player, npc), "NPC waiting for a reply looks free");
        npc.stopTask();
        player.setPos(npc.position().add(0, 0, 5));
        test.assertTrue(!Conversations.canTalk(player, npc), "distant NPC available");
        player.setPos(npc.position().add(0, 0, 2));
        test.setBlock(BASE.south().above(2), Blocks.STONE);
        test.assertTrue(!Conversations.canTalk(player, npc), "NPC visible through wall");
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void localizedDialogue(GameTestHelper test) {
        var saved = new CompoundTag();
        var oldLines = new net.minecraft.nbt.ListTag();
        oldLines.add(net.minecraft.nbt.StringTag.valueOf("nСтарая запись"));
        saved.put("lines", oldLines);
        saved.putInt("step", 3);
        saved.putInt("elapsed", 15);
        var ru = new Dialogue(WinterNpc.Role.KEEPER, saved, new CompoundTag(), "ru_ru");
        var en = new Dialogue(WinterNpc.Role.KEEPER, saved.copy(), new CompoundTag(), "en_us");
        test.assertTrue(saved.getString("node").equals("question") && !saved.contains("step"), "legacy migration");
        test.assertTrue(ru.remaining() == 45 && en.remaining() == 55, "localized speech length");
        test.assertTrue(en.view().getString("voice").equals("keeper.question"), "wrong voice key");
        test.assertTrue(ru.view().getList("lines", 8).size() == 1, "repeated on load");
        while (ru.remaining() > 0) ru.tick();
        test.assertTrue(ru.advance(1) && ru.step().id().equals("chapel"), "lost branch");
        var lines = ru.view().getList("lines", 8);
        test.assertTrue(lines.getString(1).equals("pkeeper.ask_road") && lines.getString(2).equals("nkeeper.chapel"),
                "non-localizable history");
        var hunter = new Dialogue(WinterNpc.Role.HUNTER, new CompoundTag(), new CompoundTag(), "en_us");
        test.assertTrue(!hunter.view().contains("voice"), "narration must be silent");
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void dialoguePause(GameTestHelper test) {
        var journal = new CompoundTag();
        var story = new Dialogue(WinterNpc.Role.KEEPER, new CompoundTag(), journal);
        for (int i = 0; i < 55; i++) story.tick();
        story.paused = true;
        for (int i = 0; i < 100; i++) story.tick();
        test.assertTrue(story.remaining() == 1 && !story.advance(-2), "timer ran while reading");
        story.paused = false;
        story.tick();
        test.assertTrue(story.advance(-2) && !story.advance(-2), "automatic cue repeated");
        while (story.remaining() > 0) story.tick();
        test.assertTrue(story.advance(-1) && story.step().action() == WinterNpc.Action.WAVE, "gesture");
        while (story.remaining() > 0) story.tick();
        test.assertTrue(story.advance(-2), "gesture did not finish");
        while (story.remaining() > 0) story.tick();
        story.paused = true;
        test.assertTrue(!story.advance(0), "reply while reading");
        var saved = story.progress.copy();
        for (int answer = 0; answer < 2; answer++) {
            var notes = new CompoundTag();
            var restored = new Dialogue(WinterNpc.Role.KEEPER, saved.copy(), notes);
            test.assertTrue(restored.step().answers().size() == 2 && !restored.advance(-1), "choice lost");
            test.assertTrue(restored.advance(answer), "choice rejected");
            while (!restored.progress.getBoolean("done")) {
                while (restored.remaining() > 0) restored.tick();
                test.assertTrue(restored.advance(-1), "branch blocked");
            }
            var loaded = new Dialogue(WinterNpc.Role.KEEPER, restored.progress.copy(), notes);
            test.assertTrue(!loaded.advance(-1) && notes.size() == 1, "duplicate note");
            test.assertTrue(notes.contains(answer == 0 ? "keeper.boots" : "keeper.crossing"), "wrong branch");
        }
        test.succeed();
    }
    @GameTest(template = "snow_walk")
    public static void operateLever(GameTestHelper test) {
        var npc = setup(test);
        var pos = BASE.east().above();
        test.assertTrue(npc.travel(test.absolutePos(pos), true), "lever rejected");
        test.runAfterDelay(6, () -> {
            test.assertTrue(npc.action() == WinterNpc.Action.REACH, "no reach");
            test.assertTrue(!test.getBlockState(pos).getValue(LeverBlock.POWERED), "too early");
        });
        test.runAfterDelay(35, () -> {
            test.assertTrue(test.getBlockState(pos).getValue(LeverBlock.POWERED), "lever not powered");
            test.assertTrue(npc.action() == WinterNpc.Action.IDLE, "no recovery");
            test.succeed();
        });
    }

    @GameTest(template = "snow_walk")
    public static void changedLever(GameTestHelper test) {
        var npc = setup(test);
        var pos = BASE.east().above();
        npc.travel(test.absolutePos(pos), true);
        test.runAfterDelay(6, () -> test.setBlock(pos, test.getBlockState(pos).cycle(LeverBlock.POWERED)));
        test.runAfterDelay(25, () -> {
            test.assertTrue(test.getBlockState(pos).getValue(LeverBlock.POWERED), "player change undone");
            test.assertTrue(npc.action() == WinterNpc.Action.IDLE, "task still running");
            test.succeed();
        });
    }

    @GameTest(template = "snow_walk")
    public static void conversation(GameTestHelper test) {
        var speaker = setup(test);
        test.setBlock(BASE.west(), Blocks.STONE);
        var listener = test.spawn(WinterNpc.TYPE.get(), BASE.west().above());
        listener.pose(WinterNpc.Stance.SIT);
        CompoundTag tag = new CompoundTag();
        listener.addAdditionalSaveData(tag);
        listener.pose(WinterNpc.Stance.STAND);
        listener.readAdditionalSaveData(tag);
        test.assertTrue(listener.stance() == WinterNpc.Stance.SIT && listener.getBbHeight() < 1.5, "lost seat");
        speaker.speak(Component.literal("Добрый вечер."), listener);
        test.assertTrue(listener.action() == WinterNpc.Action.LISTEN && speaker.action() == WinterNpc.Action.SPEAK, "roles");
        test.runAfterDelay(55, () -> {
            test.assertTrue(listener.action() == WinterNpc.Action.IDLE && speaker.action() == WinterNpc.Action.IDLE, "speech stuck");
            test.succeed();
        });
    }
}
