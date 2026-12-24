package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;

@GameTestHolder(VeryLongWinter.MODID)
@PrefixGameTestTemplate(false)
public final class SnowfallTests {
    private static final Storm GALE = new Storm(1, 0.4f, 0.1f, 7);

    @GameTest(template = "snow_walk", skyAccess = true)
    public static void driftingSnow(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var chunk = level.getChunkAt(pos);
        level.setBlockAndUpdate(pos, Blocks.SNOW_BLOCK.defaultBlockState());
        byte[] depths = new byte[256];
        byte[] packed = new byte[256];
        SnowDepth.imprint(depths, packed, 8, 8, 0, 1, 12, 20, false);
        var tile = new SnowDepth.Tile(pos, 8, depths, packed);
        var tracks = new SnowDepth.Tracks(Map.of(pos, tile), null);
        chunk.setData(VeryLongWinter.TRACKS, tracks);
        level.setBlockAndUpdate(pos.above(2), Blocks.GLASS.defaultBlockState());
        Snowfall.fade(level, chunk, GALE, 0);
        level.removeBlock(pos.above(2), false);
        Snowfall.fade(level, chunk, new Storm(0.12f, 0.1f, 0, 50), 0.5f);
        level.setBlockAndUpdate(pos.west().above(), Blocks.STONE.defaultBlockState());
        Snowfall.fade(level, chunk, GALE, 0.5f);
        test.assertTrue(chunk.getData(VeryLongWinter.TRACKS) == tracks, "Roof, lull or windbreak failed");
        level.removeBlock(pos.west().above(), false);
        Snowfall.fade(level, chunk, GALE, 0.5f);
        var faded = chunk.getData(VeryLongWinter.TRACKS);
        test.assertTrue(faded.tiles().get(pos).depth(8, 8) == 11, "Expected 2.75 pixels");
        // Original saves stored pixels directly and carried no unit marker.
        var legacy = (ListTag) SnowDepth.CODEC.encodeStart(NbtOps.INSTANCE, tracks).getOrThrow();
        legacy.getCompound(0).remove("quarterPixels");
        legacy.getCompound(0).remove("packed");
        var oldDepths = new byte[256];
        oldDepths[136] = 3;
        legacy.getCompound(0).putByteArray("depths", oldDepths);
        var migrated = SnowDepth.CODEC.parse(NbtOps.INSTANCE, legacy).getOrThrow();
        test.assertTrue(migrated.tiles().get(pos).depth(8, 8) == 12, "Legacy print changed size");
        var tag = SnowDepth.CODEC.encodeStart(NbtOps.INSTANCE, faded).getOrThrow();
        var loaded = SnowDepth.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        test.assertTrue(loaded.tiles().get(pos).depth(8, 8) == 11, "Lost partial depth");
        byte[] stepped = loaded.tiles().get(pos).depths().clone();
        byte[] savedPack = loaded.tiles().get(pos).packed().clone();
        test.assertTrue(savedPack[136] == 15, "Lost compaction after reload");
        SnowDepth.imprint(stepped, savedPack, 8, 8, 0, 1, 12, 20, false);
        test.assertTrue(stepped[136] == 13, "Repeat step lost its fractional depth");
        for (int i = 0; i < 11; i++) Snowfall.fade(level, chunk, GALE, 0);
        var covered = chunk.getData(VeryLongWinter.TRACKS).tiles().get(pos);
        test.assertTrue(covered.depth(8, 8) == 0 && covered.packed()[136] > 0, "Wind erased the trail too soon");
        for (int i = 0; i < 4; i++) Snowfall.fade(level, chunk, GALE, 0);
        test.assertTrue(!chunk.getData(VeryLongWinter.TRACKS).tiles().containsKey(pos), "Fully covered tile retained");
        test.succeed();
    }

    @GameTest(template = "snow_walk", skyAccess = true)
    public static void slowLayer(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var chunk = level.getChunkAt(pos);
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        level.setBlockAndUpdate(pos, Blocks.SNOW_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(pos.above(2), Blocks.GLASS.defaultBlockState());
        for (int i = 0; i < 40; i++) Snowfall.accumulate(level, chunk, x, z, GALE);
        test.assertTrue(level.isEmptyBlock(pos.above()), "Snow grew under glass");
        level.removeBlock(pos.above(2), false);
        for (int i = 0; i < 12; i++) Snowfall.accumulate(level, chunk, x, z, GALE);
        test.assertTrue(level.isEmptyBlock(pos.above()), "Layer formed too soon");
        var progress = chunk.getData(VeryLongWinter.ACCUMULATION);
        var tag = Snowfall.PROGRESS.encodeStart(NbtOps.INSTANCE, progress).getOrThrow();
        var saved = Snowfall.PROGRESS.parse(NbtOps.INSTANCE, tag).getOrThrow();
        test.assertTrue(saved.equals(progress) && saved.containsKey(pos), "Accumulation did not persist");
        chunk.setData(VeryLongWinter.ACCUMULATION, saved);
        for (int i = 0; i < 12; i++) Snowfall.accumulate(level, chunk, x, z, GALE);
        test.assertTrue(SnowDepth.layers(level.getBlockState(pos.above())) == 1, "Missing first layer");
        for (int i = 0; i < 24; i++) Snowfall.accumulate(level, chunk, x, z, GALE);
        test.assertTrue(SnowDepth.layers(level.getBlockState(pos.above())) == 2, "Layer did not thicken");
        for (int i = 0; i < 200; i++) Snowfall.accumulate(level, chunk, x, z, GALE);
        test.assertTrue(SnowDepth.layers(level.getBlockState(pos.above())) == 8
                && level.isEmptyBlock(pos.above(2)), "Growth must stop at eight layers");
        test.succeed();
    }
}
