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
        var npc = level.getEntitiesOfClass(WinterNpc.class,new AABB(door).inflate(7),n -> !n.teacher()).getFirst();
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
        test.assertTrue(HouseScene.teacher(npc)!=null,"missing teacher");
        String[] opinions={"free","hungry","judge","back"};
        for (int i=0;i<4;i++) {
            var notes = new CompoundTag();
            String chosen="";
            boolean heard=false;
            for (String entry : java.util.List.of("threshold","settle","inspect","return_door","shut")) {
                var scene = new Dialogue(npc.role(),new CompoundTag(),notes,"ru_ru",entry);
                while (!scene.progress.getBoolean("done")) {
                    if (scene.step().id().equals("opinion")) {
                        finish(npc,scene);
                        test.assertTrue(scene.advance(i),"invalid opinion");
                        scene = new Dialogue(npc.role(),scene.progress.copy(),notes,"ru_ru",entry);
                        chosen=scene.progress.getString("opinion");
                        continue;
                    }
                    if (scene.step().id().equals("grave")) heard=true;
                    if (scene.step().id().equals("quiet")) {
                        scene.paused=true;
                        for (int n=0;n<100;n++) scene.tick();
                        test.assertTrue(scene.elapsed()==0 && !scene.advance(-2),"pause skipped");
                        scene.paused=false;
                    }
                    finish(npc,scene);
                    if (scene.step().id().equals("settle"))
                        test.assertTrue(npc.stance()==WinterNpc.Stance.SIT && npc.blockPosition().equals(door.offset(2,0,-5)),"missed bench");
                    int answer=scene.step().answers().isEmpty() ? (scene.step().automatic()?-2:-1) : i%scene.step().answers().size();
                    test.assertTrue(scene.advance(answer),"blocked: "+scene.step().id());
                }
            }
            test.assertTrue(heard==(i%2==0),"optional story");
            HouseScene.remember(notes,chosen);
            var reload=notes.copy();
            HouseScene.remember(reload,chosen);
            test.assertTrue(reload.size()==2 && reload.contains("keeper.orders_"+opinions[i]) && reload.contains("keeper.worlds"),"journal");
            test.assertTrue(!level.getBlockState(door).getValue(DoorBlock.OPEN),"door left open");
        }
        test.succeed();
    }

    private static void finish(WinterNpc npc, Dialogue d) {
        while (d.remaining()>0) tick(npc,d);
    }
    private static void tick(WinterNpc npc, Dialogue d) {
        d.tick();
        HouseScene.tick(npc,d,null);
    }
}
