package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(VeryLongWinter.MODID)
@PrefixGameTestTemplate(false)
public final class SnowWalkingTests {
    @GameTest(template = "snow_walk")
    public static void climbOut(GameTestHelper test) {
        int hits = SnowClimb.press(0, 23);
        test.assertTrue(hits == 1 && SnowClimb.press(hits, 24) == 0, "Miss must clear streak");
        test.assertTrue(SnowClimb.press(hits, 59) == 2, "Return sweep missed");
        BlockPos base = new BlockPos(2, 1, 2);
        test.setBlock(base, Blocks.SNOW_BLOCK);
        test.setBlock(base.south(), Blocks.SNOW_BLOCK);
        test.setBlock(base.west(), Blocks.STONE);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        SnowWalking.setWinter(player, true);
        BlockPos pos = test.absolutePos(base);
        player.setYRot(0);
        player.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5);
        player.move(MoverType.SELF, new Vec3(0, -.5, 0));
        test.assertTrue(SnowWalking.sink(player, pos, 5), "Failed to sink");
        player.move(MoverType.SELF, new Vec3(0, -1, 0));
        var pocket = player.getData(VeryLongWinter.POCKET);
        var path = SnowClimb.plan(player, pocket);
        test.assertTrue(path.end().equals(path.start().add(0, pocket.rim() - player.getY(), 1)), "Wrong exit");
        test.setBlock(base.south().above(), Blocks.STONE);
        test.assertTrue(SnowClimb.plan(player, pocket).end().x == player.getX() - 1, "Didn't avoid wall");
        test.setBlock(base.west().above(), Blocks.STONE);
        test.setBlock(base.north().above(), Blocks.STONE);
        test.setBlock(base.east().above(), Blocks.STONE);
        test.assertTrue(SnowClimb.plan(player, pocket).end().subtract(path.start()).horizontalDistance() == 0,
                "No safe neighbor");
        test.setBlock(base.south().above(), Blocks.AIR);
        for (int tick = 1; tick <= SnowClimb.DURATION; tick++) {
            player.move(MoverType.SELF, path.at(tick).subtract(player.position()));
            SnowWalking.tick(new PlayerTickEvent.Post(player));
        }
        player.move(MoverType.SELF, new Vec3(0, -.08, 0));
        test.assertTrue(!player.hasData(VeryLongWinter.POCKET) && player.position().distanceTo(path.end()) < .001,
                "Climb did not finish on the next block");
        test.succeed();
    }
    @GameTest(template = "snow_walk", skyAccess = true)
    public static void ledgeLandings(GameTestHelper test) {
        BlockPos base = new BlockPos(2, 1, 2);
        test.setBlock(base, Blocks.SNOW_BLOCK);
        var pos = test.absolutePos(base);
        var chunk = test.getLevel().getChunkAt(pos);
        double rim = pos.getY() + 1;
        for (int drop : new int[]{0, 1, 2, 3, 5, 10}) {
            SnowDepth.clear(chunk, pos);
            Player player = test.makeMockPlayer(GameType.SURVIVAL);
            SnowWalking.setWinter(player, true);
            player.setPos(pos.getX() + 0.5, rim + drop, pos.getZ() + 0.5);
            if (drop == 0) {
                player.setOnGround(true);
                player.jumpFromGround();
                player.move(MoverType.SELF, new Vec3(0, 0.95, 0));
            }
            for (int i = 0; i < 50 && !player.onGround(); i++) {
                player.move(MoverType.SELF, new Vec3(0, -0.3, 0));
            }
            test.assertTrue(player.onGround(), "Did not land from " + drop);
            var tile = chunk.getData(VeryLongWinter.TRACKS).tiles().get(pos);
            test.assertTrue(tile != null, "Missing landing marks from " + drop);
            int pixels = drop == 0 ? 6 : drop == 1 ? 5 : Math.min(11, 5 + drop);
            test.assertTrue(tile.depth(6, 8) == pixels * 4 && tile.depth(11, 8) == pixels * 4,
                    "Wrong imprint depth for drop " + drop);
            test.assertTrue(player.hasData(VeryLongWinter.POCKET) == (drop != 1), "Wrong trapping threshold");
            if (drop == 1) continue;
            player.move(MoverType.SELF, new Vec3(0, -1, 0));
            test.assertTrue(player.getY() == rim - pixels / 16.0, "Feet and snow disagree at " + drop);
            player.jumpFromGround();
            player.move(MoverType.SELF, player.getDeltaMovement());
            SnowWalking.tick(new PlayerTickEvent.Post(player));
            player.move(MoverType.SELF, new Vec3(0, 0.65, 0));
            player.move(MoverType.SELF, new Vec3(0, -1.5, 0));
            test.assertTrue(!player.hasData(VeryLongWinter.POCKET), "Escape re-trapped player");
            test.assertTrue(chunk.getData(VeryLongWinter.TRACKS).tiles().get(pos) == tile, "Duplicate landing");
        }
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void walkingDepth(GameTestHelper test) {
        BlockPos base = new BlockPos(2, 1, 2);
        test.setBlock(base, Blocks.SNOW_BLOCK);
        test.setBlock(base.east(), Blocks.SNOW_BLOCK);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        player.setData(VeryLongWinter.WINTER, true);
        BlockPos floor = test.absolutePos(base);
        double rim = floor.getY() + 1;
        player.setPos(floor.getX() + 0.5, rim, floor.getZ() + 0.5);
        player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
        test.assertTrue(player.getY() == rim - 4.5 / 16 && player.onGround(), "Boots must sink 4.5 pixels");
        test.assertTrue(floor.equals(SnowWalking.support(player)), "Missing footprint support");
        player.move(MoverType.SELF, new Vec3(0.5, -0.08, 0));
        test.assertTrue(player.getY() == rim - 4.5 / 16 && player.onGround(), "Bump at snow seam");
        player.move(MoverType.SELF, new Vec3(-0.5, -0.08, 0));
        test.assertTrue(SnowWalking.sink(player, floor, 2), "Cannot transition from walking to a landing");
        player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
        test.assertTrue(player.getY() == rim - 6.0 / 16, "Walking and landing depths stacked");
        player.jumpFromGround();
        player.move(MoverType.SELF, player.getDeltaMovement());
        SnowWalking.tick(new PlayerTickEvent.Post(player));
        player.move(MoverType.SELF, new Vec3(0, -1, 0));
        test.assertTrue(player.getY() == rim - 4.5 / 16, "Jump did not restore walking depth");
        SnowWalking.setWinter(player, false);
        test.assertTrue(player.getY() == rim && !player.hasData(VeryLongWinter.POCKET),
                "Disabling winter left the player inside a solid block");
        SnowWalking.setWinter(player, true);
        test.setBlock(base.above(), Blocks.SNOW);
        player.setPos(floor.getX() + 0.5, rim + 0.5, floor.getZ() + 0.5);
        player.move(MoverType.SELF, new Vec3(0, -1, 0));
        test.assertTrue(player.getY() == rim - 2.75 / 16 && floor.above().equals(SnowWalking.support(player)),
                "A thin cap should compress into the snow below it");
        test.setBlock(base, Blocks.STONE);
        player.setPos(floor.getX() + 0.5, rim + 0.5, floor.getZ() + 0.5);
        player.move(MoverType.SELF, new Vec3(0, -1, 0));
        test.assertTrue(player.getY() == rim + 1.0 / 16, "Wrong depth above stone");
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void snowResistance(GameTestHelper test) {
        BlockPos base = new BlockPos(2, 1, 2);
        test.setBlock(base, Blocks.STONE);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        SnowWalking.setWinter(player, true);
        BlockPos top = test.absolutePos(base.above());
        player.setPos(top.getX() + 0.5, top.getY(), top.getZ() + 0.5);
        player.setOnGround(true);
        player.setSpeed(.1f);
        player.setDeltaMovement(Vec3.ZERO);
        player.handleRelativeFrictionAndCalculateMovement(new Vec3(0, 0, 1), .6f);
        test.assertTrue(Math.abs(player.getDeltaMovement().horizontalDistance() - .04) < .0001,
                "Winter walking on stone should retain 40% of normal acceleration");
        float lastLift = 0, lastSpeed = 1;
        double lastSink = 0;
        for (int thickness = 1; thickness <= 16; thickness++) {
            if (thickness == 9) test.setBlock(base, Blocks.SNOW_BLOCK);
            int layers = (thickness - 1) % 8 + 1;
            test.setBlock(base.above(), Blocks.SNOW.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, layers));
            double surface = top.getY() + layers / 8.0;
            player.setPos(top.getX() + 0.5, surface + 0.25, top.getZ() + 0.5);
            player.move(MoverType.SELF, new Vec3(0, -1, 0));
            var effort = SnowWalking.underfoot(player, top);
            double sink = surface - player.getY();
            test.assertTrue(sink > lastSink && effort.lift() > lastLift && effort.speed() < lastSpeed,
                    "Non-increasing snow resistance at " + thickness);
            test.assertTrue(top.equals(SnowWalking.support(player)), "No support at " + thickness);
            player.setSpeed(0.1f);
            player.setDeltaMovement(Vec3.ZERO);
            player.handleRelativeFrictionAndCalculateMovement(new Vec3(0, 0, 1), 0.6f);
            test.assertTrue(Math.abs(player.getDeltaMovement().horizontalDistance() - effort.speed() * 0.1) < 0.0001,
                    "Ground acceleration did not match the snow at " + thickness);
            lastSink = sink;
            lastLift = effort.lift();
            lastSpeed = effort.speed();
        }
        byte[] depths = new byte[256], packed = new byte[256];
        player.setPos(top.getX() + 0.5, player.getY(), top.getZ() + 0.5);
        var chunk = test.getLevel().getChunkAt(top);
        int previous = 0;
        for (int pass = 1; pass <= 3; pass++) {
            SnowDepth.imprint(depths, packed, 8, 8, 0, 1, 26, 32, false);
            var tile = new SnowDepth.Tile(top, 8, depths.clone(), packed.clone());
            chunk.setData(VeryLongWinter.TRACKS, new SnowDepth.Tracks(java.util.Map.of(top, tile), null));
            var effort = SnowWalking.underfoot(player, top);
            test.assertTrue(effort.speed() > lastSpeed && effort.lift() < lastLift, "Trail did not get easier");
            test.assertTrue(depths[136] - previous == (pass == 1 ? 26 : pass == 2 ? 2 : 1), "Wrong compaction");
            previous = depths[136];
            lastSpeed = effort.speed();
            lastLift = effort.lift();
        }
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void soleAcrossBlocks(GameTestHelper test) {
        for (int angle = 0; angle < 256; angle++) {
            double dx = Math.sin(angle * Math.PI / 128);
            double dz = Math.cos(angle * Math.PI / 128);
            byte[] centered = new byte[256];
            SnowDepth.imprint(centered, new byte[256], 8, 8, dx, dz, 12, 20, false);
            for (int cx : new int[]{0, 16}) {
                for (int cz : new int[]{0, 16}) {
                    byte[] corner = new byte[256];
                    SnowDepth.imprint(corner, new byte[256], cx, cz, dx, dz, 12, 20, false);
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int i = x - cx + 8;
                            int j = z - cz + 8;
                            int expected = i >= 0 && i < 16 && j >= 0 && j < 16 ? centered[j * 16 + i] : 0;
                            test.assertTrue(corner[z * 16 + x] == expected, "Seam in rotated footprint");
                        }
                    }
                }
            }
        }
        test.succeed();
    }

    @GameTest(template = "snow_walk")
    public static void snowLanding(GameTestHelper test) {
        BlockPos base = new BlockPos(2, 1, 2);
        test.setBlock(base, Blocks.SNOW_BLOCK);
        Player player = test.makeMockPlayer(GameType.SURVIVAL);
        BlockPos floor = test.absolutePos(base);
        double rim = floor.getY() + 1;
        player.setPos(floor.getX() + 0.5, rim, floor.getZ() + 0.5);
        for (int layers = 0; layers <= 1; layers++) {
            if (layers == 1) test.setBlock(base.above(), Blocks.SNOW);
            player.setOnGround(true);
            test.assertTrue(SnowWalking.sink(player, floor.above(layers), 2), "Landing was ignored");
            player.move(MoverType.SELF, new Vec3(0, -0.75, 0));
            test.assertTrue(player.getY() == rim - 0.375 && player.onGround(), "Wrong depth");
            player.jumpFromGround();
            player.move(MoverType.SELF, player.getDeltaMovement());
            SnowWalking.tick(new PlayerTickEvent.Post(player));
            test.assertTrue(!player.hasData(VeryLongWinter.POCKET), "Jump did not release player");
            player.move(MoverType.SELF, new Vec3(0, -1, 0));
            test.assertTrue(player.getY() == rim, "Original collision was not restored");
        }
        test.setBlock(base, Blocks.STONE);
        test.assertTrue(!SnowWalking.sink(player, floor.above(), 2), "Thin snow allowed sinking into stone");
        test.succeed();
    }
}
