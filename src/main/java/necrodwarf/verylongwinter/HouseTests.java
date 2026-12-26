package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(VeryLongWinter.MODID)
@PrefixGameTestTemplate(false)
public final class HouseTests {
    @GameTest(template="courtyard")
    public static void roadside(GameTestHelper test) {
        BlockPos door = test.absolutePos(new BlockPos(11,2,12));
        var level = test.getLevel();
        for (var p : BlockPos.betweenClosed(door.offset(-10,-2,-11),door.offset(10,-2,9)))
            level.setBlockAndUpdate(p,Blocks.GRASS_BLOCK.defaultBlockState());
        var house = new Cottage(level,door);
        test.assertTrue(house.build() && !house.build(),"placement or overwrite guard");
        var npc = level.getEntitiesOfClass(WinterNpc.class,new AABB(door).inflate(7)).getFirst();
        test.assertTrue(door.equals(npc.home()),"door not bound");
        var player = test.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var threshold = net.minecraft.world.phys.Vec3.atBottomCenterOf(door).add(0,0,.5);
        for (var half : java.util.List.of(door, door.above())) {
            player.setPos(threshold.add(0,0,1.5));
            test.assertTrue(HouseScene.target(player,half)==null,"knock from the road");
            player.setPos(threshold.add(0,0,.76));
            test.assertTrue(HouseScene.target(player,half)==null,"knock beyond reach");
            player.setPos(threshold.add(0,0,.75));
            test.assertTrue(HouseScene.target(player,half)!=null,"knock at the threshold");
            player.setPos(threshold.add(0,0,-.55));
            test.assertTrue(HouseScene.target(player,half)==null,"knock from inside");
        }
        test.assertTrue(level.getBlockState(door.offset(3,1,-4)).is(Blocks.LANTERN),"no lamp");
        var journal = new CompoundTag();
        for (int choice=0; choice<3; choice++) {
            var d = new Dialogue(npc.role(),new CompoundTag(),journal,"ru_ru","knock");
            finish(npc,d);
            test.assertTrue(d.advance(-2),"no greeting");
            finish(npc,d);
            test.assertTrue(d.advance(choice),"answer rejected");
            for (int i=0;i<11;i++) tick(npc,d);
            d.paused=true;
            for (int i=0;i<50;i++) d.tick();
            test.assertTrue(d.elapsed()==11 && !level.getBlockState(door).getValue(DoorBlock.OPEN),"early opening");
            d.paused=false;
            tick(npc,d);
            test.assertTrue(level.getBlockState(door.above()).getValue(DoorBlock.OPEN),"closed door");
            finish(npc,d);
            test.assertTrue(d.advance(-2) && d.step().id().equals(choice==2?"aim":"invite"),"wrong reaction");
            while (!d.progress.getBoolean("done")) {
                finish(npc,d);
                test.assertTrue(d.advance(d.step().automatic()?-2:-1),"stalled");
            }
            ((DoorBlock)Blocks.SPRUCE_DOOR).setOpen(npc,level,level.getBlockState(door),door,false);
        }
        var table = new Dialogue(npc.role(),new CompoundTag(),journal,"ru_ru","settle");
        finish(npc,table);
        test.assertTrue(npc.stance()==WinterNpc.Stance.SIT && npc.blockPosition().equals(door.offset(2,0,-5)),"missed bench");
        test.assertTrue(table.advance(-2) && table.step().id().equals("name"),"name");
        finish(npc,table);
        test.assertTrue(table.advance(-1) && table.step().id().equals("road"),"road");
        finish(npc,table);
        test.assertTrue(table.advance(-1) && journal.size()==1,"journal");
        test.succeed();
    }

    private static void finish(WinterNpc npc, Dialogue d) {
        while (d.remaining()>0) tick(npc,d);
    }
    private static void tick(WinterNpc npc, Dialogue d) {
        d.tick();
        HouseScene.tick(npc,d);
    }
}
