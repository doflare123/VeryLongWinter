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
        event.getDispatcher().register(Commands.literal("wintervillage").requires(s -> s.hasPermission(2))
                .executes(ctx -> {
                    var src = ctx.getSource();
                    var village = new Cottage(src.getLevel(), BlockPos.containing(src.getPosition()).offset(126,1,-8));
                    if (!village.village()) {
                        src.sendFailure(Component.literal("Нужна ровная свободная полоса 147 × 21 вдоль оси X."));
                        return 0;
                    }
                    src.sendSuccess(() -> Component.literal("Деревня построена. Дорога идёт на восток."), false);
                    return 1;
                }));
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

    boolean village() {
        if (!clear(-136) || !build()) return false;
        for (int i=1;i<=6;i++) new Cottage(level,door.west(i*21)).dark(i);
        return true;
    }

    private void dark(int index) {
        int width = 3 + index%2, depth = 6 + index%3, setback = index%3;
        for (int x=-10;x<=10;x++) for (int z=-11;z<=8;z++) {
            boolean lane = z>=4 && z<=6 || x==0 && z>=-setback && z<4;
            if (lane) put(x,-1,z, (x*x+z*7)%5==0 ? GRAVEL : COARSE_DIRT);
            else if (z==8) put(x,-1,z,SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,4));
            else put(x,-1,z,SNOW_BLOCK);
        }
        var wall = index%3==0 ? STRIPPED_DARK_OAK_LOG : SPRUCE_LOG;
        for (int x=-width;x<=width;x++) for (int z=-depth;z<=0;z++) {
            put(x,-1,z-setback,SPRUCE_PLANKS);
            if (Math.abs(x)==width || z==0 || z==-depth)
                for (int y=0;y<4;y++) put(x,y,z-setback,wall.defaultBlockState().setValue(
                        RotatedPillarBlock.AXIS,Math.abs(x)==width ? Direction.Axis.Z : Direction.Axis.X));
        }
        for (int x=-width-1;x<=width+1;x++) {
            int roof=5+width-Math.abs(x);
            for (int z=-depth-1;z<=1;z++) {
                if (z==0 || z==-depth) for (int y=4;y<roof;y++) put(x,y,z-setback,SPRUCE_PLANKS);
                put(x,roof,z-setback,index%2==0?DARK_OAK_PLANKS:SPRUCE_PLANKS);
                put(x,roof+1,z-setback,SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS,2+index%4));
            }
        }
        for (int y=4;y<=9;y++) put(index%2==0?-2:2,y,-4-setback,BRICKS);
        for (int x : new int[]{-2,2}) {
            put(x,1,-setback,GRAY_STAINED_GLASS);
            put(x,2,-setback,GRAY_STAINED_GLASS);
            put(x,0,1-setback,SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
            put(x,3,1-setback,DARK_OAK_SLAB);
        }
        var leaf = (index%2==0?SPRUCE_DOOR:DARK_OAK_DOOR).defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);
        put(0,0,-setback,leaf);
        put(0,1,-setback,leaf.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        for (int x=-7;x<=7;x++) if (Math.abs(x)>1)
            put(x,0,2,SPRUCE_FENCE.defaultBlockState().setValue(FenceBlock.WEST,x!=-7 && x!=2)
                    .setValue(FenceBlock.EAST,x!=7 && x!=-2));
        for (int z=-6;z<-2;z++) for (int y=0;y<=index%3;y++) put(6,y,z,log(Direction.Axis.X));
    }

    private boolean clear(int start) {
        if (level.isOutsideBuildHeight(door.above(10))) return false;
        for (int x=start; x<=10; x++) for (int z=-11; z<=9; z++) {
            var base = door.offset(x,-2,z);
            if (!level.getWorldBorder().isWithinBounds(base)
                    || !level.getBlockState(base).isFaceSturdy(level,base,Direction.UP)) return false;
            for (int y=1; y<=12; y++) {
                var state = level.getBlockState(base.above(y));
                if (!state.isAir() && !state.is(SNOW) && !state.is(SHORT_GRASS) && !state.is(FERN)) return false;
            }
        }
        return true;
    }

    boolean build() {
        var host = WinterNpc.TYPE.get().create(level);
        var teacher = WinterNpc.TYPE.get().create(level);
        if (host==null || teacher==null || !clear(-10)) return false;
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
        put(1,1,-7,FLOWER_POT);
        for (int z=-6; z<=-2; z++) put(-1,0,z,z%2==0 ? RED_CARPET : BROWN_CARPET);
        for (int x : new int[]{-7,7}) {
            for (int z=-9; z<=2; z++) put(x,0,z,SPRUCE_FENCE.defaultBlockState()
                    .setValue(FenceBlock.NORTH,z>-9).setValue(FenceBlock.SOUTH,z<2));
            for (int z=-7; z<=-4; z++) for (int y=0; y<2; y++) put(x>0?6:-6,y,z,log(Direction.Axis.X));
        }
        put(1,1,-4,HouseScene.PAPERS.get());
        put(3,2,-7,HouseScene.ICONS.get());
        put(-1,2,-7,HouseScene.CLOCK.get());
        for (int x=0;x<=3;x++) put(x,3,-2,log(Direction.Axis.X));
        put(1,2,-2,SPRUCE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.TOP));
        // The work table is visible past the short partition at the entrance.
        teacher.setHome(door);
        teacher.setTeacher();
        teacher.pose(WinterNpc.Stance.SIT);
        teacher.moveTo(door.getX()+1.5,door.getY()+.5,door.getZ()-4.5,0,0);
        host.setHome(door);
        host.moveTo(door.getX()+.5,door.getY(),door.getZ()-4.5,0,0);
        return level.addFreshEntity(host) && level.addFreshEntity(teacher);
    }
}
