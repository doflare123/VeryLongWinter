package necrodwarf.verylongwinter;

import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import static net.minecraft.world.level.block.Blocks.*;

/** North of the road. Coordinates are relative to the bottom half of the door. */
@EventBusSubscriber(modid = VeryLongWinter.MODID)
record Cottage(ServerLevel level, BlockPos door) {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("winterhouse").requires(s -> s.hasPermission(2))
                .executes(ctx -> {
                    var src = ctx.getSource();
                    var house = new Cottage(src.getLevel(), BlockPos.containing(src.getPosition()).offset(0, 1, -8));
                    if (!house.build()) {
                        src.sendFailure(Component.literal("Нужна свободная ровная площадка 21 × 21 к северу от вас."));
                        return 0;
                    }
                    src.sendSuccess(() -> Component.literal("Изба • " + house.door.toShortString()), true);
                    return 1;
                }));
    }

    private void put(int x, int y, int z, Block block) {
        put(x,y,z,block.defaultBlockState());
    }

    private void put(int x, int y, int z, BlockState state) {
        level.setBlock(door.offset(x,y,z), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
    }

    private static BlockState log(Direction.Axis axis) {
        return SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }

    boolean build() {
        var host = WinterNpc.TYPE.get().create(level);
        if (host == null || level.isOutsideBuildHeight(door.above(10))) return false;
        for (int x=-10; x<=10; x++) for (int z=-11; z<=9; z++) {
            var base = door.offset(x,-2,z);
            if (!level.getWorldBorder().isWithinBounds(base) || !level.isLoaded(base)
                    || !level.getBlockState(base).isFaceSturdy(level,base,Direction.UP)) return false;
            for (int y=1; y<=12; y++) {
                var state = level.getBlockState(base.above(y));
                if (!state.isAir() && !state.is(SNOW) && !state.is(SHORT_GRASS) && !state.is(FERN)) return false;
            }
        }
        // Keep the lane continuous in both directions. The doorstep branches off it.
        for (int x=-10; x<=10; x++) for (int z=-11; z<=9; z++) {
            boolean lane = z>=4 && z<=6 || Math.abs(x)<=1 && z>0 && z<4;
            if (Math.abs(x)<=4 && z>=-8 && z<=0) put(x,-1,z,SPRUCE_PLANKS);
            else if (lane) put(x,-1,z,(x*x+z*7)%5==0 ? GRAVEL : COARSE_DIRT);
            else if (z<8) put(x,-1,z,SNOW_BLOCK);
            else if (z==8) put(x,-1,z,SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,4));
        }
        for (int y=0; y<4; y++) {
            for (int x=-5; x<=5; x++) for (int z : new int[]{-8,0}) put(x,y,z,log(Direction.Axis.X));
            for (int z=-9; z<=1; z++) for (int x : new int[]{-4,4})
                if (y%2==0 || z!=-8 && z!=0) put(x,y,z,log(Direction.Axis.Z));
        }
        for (int x : new int[]{-2,2}) {
            for (int y=1; y<=2; y++) {
                put(x,y,0,YELLOW_STAINED_GLASS);
                for (int dx : new int[]{-1,1})
                    put(x+dx,y,1,SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN,true)
                            .setValue(TrapDoorBlock.FACING,Direction.SOUTH));
            }
            put(x,0,1,SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
            put(x,3,1,DARK_OAK_SLAB);
            for (int z : new int[]{-3,-6}) put(x*2,1,z,GLASS);
        }
        for (int x=-5; x<=5; x++) {
            int ridge = 9-Math.abs(x);
            for (int z=-10; z<=2; z++) {
                if (z>=-8 && z<=0 && Math.abs(x)<=4) {
                    put(x,4,z,SPRUCE_PLANKS);
                    if (z==0 || z==-8) for (int y=5; y<ridge; y++) put(x,y,z,log(Direction.Axis.X));
                }
                put(x,ridge,z,DARK_OAK_PLANKS);
                put(x,ridge+1,z,SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,4));
            }
        }
        for (int x=-1; x<=1; x++) put(x,-1,1,SPRUCE_PLANKS);
        var leaf = SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);
        put(0,0,0,leaf);
        put(0,1,0,leaf.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));

        for (int x=-3; x<=-2; x++) for (int z=-3; z<=-2; z++)
            for (int y=0; y<=2; y++) put(x,y,z,CALCITE);
        put(-2,0,-2,FURNACE.defaultBlockState().setValue(FurnaceBlock.FACING,Direction.SOUTH));
        for (int y=3; y<=9; y++) put(-3,y,-2,BRICKS);
        put(-3,10,-2,CAMPFIRE);
        for (Direction d : Direction.Plane.HORIZONTAL)
            put(-3+d.getStepX(),10,-2+d.getStepZ(),DARK_OAK_TRAPDOOR.defaultBlockState()
                    .setValue(TrapDoorBlock.OPEN,true).setValue(TrapDoorBlock.FACING,d));
        put(-3,0,-6,BROWN_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH));
        put(-3,0,-7,BROWN_BED.defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH)
                .setValue(BedBlock.PART,BedPart.HEAD));
        put(-3,0,-5,BARREL);
        put(-3,1,-5,FLOWER_POT);
        for (int x=1; x<=3; x++) {
            put(x,0,-4,HouseScene.TABLE.get());
            put(x,0,-3,HouseScene.BENCH.get());
            put(x,0,-5,HouseScene.BENCH.get());
            put(x,0,-7,BARREL);
        }
        put(3,1,-4,LANTERN);
        put(3,1,-7,DECORATED_POT);
        for (int z=-6; z<=-2; z++) put(-1,0,z,z%2==0 ? RED_CARPET : BROWN_CARPET);
        for (int x : new int[]{-7,7}) {
            for (int z=-9; z<=2; z++) put(x,0,z,SPRUCE_FENCE.defaultBlockState()
                    .setValue(FenceBlock.NORTH,z>-9).setValue(FenceBlock.SOUTH,z<2));
            for (int z=-7; z<=-4; z++) for (int y=0; y<2; y++) put(x>0?6:-6,y,z,log(Direction.Axis.X));
        }
        host.setHome(door);
        host.moveTo(door.getX()+.5,door.getY(),door.getZ()-4.5,0,0);
        return level.addFreshEntity(host);
    }
}
