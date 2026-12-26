package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
public final class HouseScene {
    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, VeryLongWinter.MODID);
    static final Supplier<Block> TABLE = BLOCKS.register("table", () ->
            new Block(Block.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS).noOcclusion()));
    static final Supplier<Block> BENCH = BLOCKS.register("bench", () ->
            new Block(Block.Properties.ofFullCopy(Blocks.SPRUCE_SLAB).noOcclusion()) {
                @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
                    return box(0,0,3,16,8,13);
                }
            });
    private static Supplier<Block> prop(String name) {
        return BLOCKS.register(name, () -> new Block(Block.Properties.of().noOcclusion().noCollission()
                .strength(1).sound(SoundType.WOOD)) {
            @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
                return switch (name) {
                    case "icons", "clock", "coat" -> box(0,0,0,16,16,4);
                    case "boots", "turned" -> box(2,0,2,14,10,14);
                    default -> box(0,0,0,16,4,16);
                };
            }
        });
    }
    static final Supplier<Block> PAPERS = prop("papers"), CLOSED = prop("closed"), SOUP = prop("soup"),
            ICONS = prop("icons"), CLOCK = prop("clock"), COAT = prop("coat"),
            BOOTS = prop("boots"), TURNED = prop("turned");

    static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, VeryLongWinter.MODID);
    public static final Supplier<EntityType<Seat>> SEAT = TYPES.register("seat", () ->
            EntityType.Builder.of(Seat::new, MobCategory.MISC).sized(.1F,.1F).noSave().noSummon()
                    .build("verylongwinter:seat"));

    public static final class Seat extends Entity {
        private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> PAUSED =
                net.minecraft.network.syncher.SynchedEntityData.defineId(Seat.class,
                        net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
        private Vec3 from;
        private int elapsed;
        void pause(boolean paused) { entityData.set(PAUSED,paused); }
        Seat(EntityType<? extends Seat> type, Level level) { super(type, level); }
        @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder data) { data.define(PAUSED,false); }
        @Override protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {}
        @Override public void tick() {
            super.tick();
            if (!entityData.get(PAUSED) && elapsed<16) elapsed++;
            if (!level().isClientSide && (!isVehicle() || !level().getBlockState(blockPosition()).is(BENCH.get()))) discard();
        }
        @Override protected void positionRider(Entity rider, MoveFunction move) {
            if (from == null) from = rider.position();
            double t = Math.min(1, elapsed / 16.0);
            Vec3 p = from.lerp(position().add(0,-.25,0), t*t*(3-2*t));
            move.accept(rider,p.x,p.y,p.z);
        }
        @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
            return position().add(0,0,1);
        }
    }

    public static boolean isTable(BlockState state) { return state.is(TABLE.get()); }

    public enum Stage {
        KNOCK("knock"), ENTER("threshold"), BENCH("settle"), TABLE("inspect"),
        COAT("return_door"), EXIT("shut"), DONE(null);

        final String entry;
        Stage(String entry) { this.entry = entry; }
    }

    static WinterNpc teacher(WinterNpc host) {
        for (var npc : host.level().getEntitiesOfClass(WinterNpc.class,new AABB(host.home()).inflate(10)))
            if (npc.teacher() && host.home().equals(npc.home())) return npc;
        return null;
    }

    public record Target(WinterNpc npc, boolean seat) {
        boolean withinReach(Player player) {
            if (seat) return true;
            // The closed, north-facing door is flush with the south edge of the porch wall.
            var door = npc.home();
            double forward = player.getZ() - (door.getZ() + 1);
            double sideways = player.getX() - (door.getX() + .5);
            return forward >= 0 && Math.abs(player.getY() - door.getY()) <= .5
                    && forward * forward + sideways * sideways <= .75 * .75;
        }
    }

    public static Target target(Player player, BlockPos pos) {
        var hit = findFixture(player, pos);
        return hit != null && hit.withinReach(player) ? hit : null;
    }

    private static Target findFixture(Player player, BlockPos pos) {
        Level level = player.level();
        var state = level.getBlockState(pos);
        boolean table = state.is(TABLE.get()) || state.is(PAPERS.get()) || state.is(SOUP.get()) || state.is(CLOSED.get());
        boolean seat = state.is(BENCH.get());
        if (!table && !seat && (!state.is(Blocks.SPRUCE_DOOR) || state.getValue(DoorBlock.OPEN))) return null;
        for (var npc : level.getEntitiesOfClass(WinterNpc.class,new AABB(pos).inflate(8))) {
            var door = npc.home();
            if (door == null || npc.teacher()) continue;
            if (table && npc.stage()==Stage.TABLE && pos.getZ()==door.getZ()-4
                    && player.position().distanceToSqr(Vec3.atCenterOf(door.offset(2,0,-3)))<=8) return new Target(npc,true);
            if (seat && (npc.stage()==Stage.BENCH || npc.stage()==Stage.TABLE) && player.position().distanceToSqr(Vec3.atBottomCenterOf(door.offset(2,0,-3)))<=6.25 && pos.getZ()==door.getZ()-3 && pos.getY()==door.getY()
                    && pos.getX()>door.getX() && pos.getX()<=door.getX()+3) return new Target(npc,true);
            if (!seat && (npc.stage()==Stage.KNOCK || npc.stage()==Stage.EXIT) && (pos.equals(door) || pos.equals(door.above()))) return new Target(npc,false);
        }
        return null;
    }

    @SubscribeEvent public static void interact(PlayerInteractEvent.RightClickBlock event) {
        var player = event.getEntity();
        // Consume distant clicks too, or vanilla will open the door without a knock.
        var hit = findFixture(player,event.getPos());
        if (hit == null) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        if (event.getHand()==InteractionHand.MAIN_HAND && player instanceof ServerPlayer server
                && hit.withinReach(player) && player.canInteractWithBlock(event.getPos(),0)) Conversations.visit(server,hit);
    }

    static boolean sit(ServerPlayer player, WinterNpc npc) {
        var pos = Vec3.atBottomCenterOf(npc.home().offset(2,0,-3));
        if (player.getVehicle() instanceof Seat current) return current.position().distanceToSqr(pos)<.1;
        if (player.isPassenger() || player.position().distanceToSqr(pos)>6.25
                || !player.level().getBlockState(BlockPos.containing(pos)).is(BENCH.get())) return false;
        Seat seat = SEAT.get().create(player.level());
        if (seat == null) return false;
        seat.setPos(pos);
        if (!player.level().addFreshEntity(seat) || !player.startRiding(seat,true)) return false;
        return true;
    }

    // Shared tick marks for the sound at the door and first-person wrist contacts.
    public static final int FIRST_KNOCK = 10, SECOND_KNOCK = 17, LAST_KNOCK = 25;

    static void remember(net.minecraft.nbt.CompoundTag journal, String opinion) {
        Notebook.record(journal,"keeper.worlds");
        if (java.util.Set.of("free","hungry","judge","back").contains(opinion)
                && journal.getAllKeys().stream().noneMatch(k -> k.startsWith("keeper.orders_")))
            Notebook.record(journal,"keeper.orders_"+opinion);
    }

    private static void exchange(Level level, BlockPos pos, Block before, Block after) {
        if (level.getBlockState(pos).is(before)) level.setBlockAndUpdate(pos,after.defaultBlockState());
    }

    static void tick(WinterNpc npc, Dialogue scene, ServerPlayer player) {
        var door = npc.home();
        Level level = npc.level();
        int t = scene.elapsed();
        switch (scene.step().id()) {
            case "knock" -> {
                if (t==FIRST_KNOCK || t==SECOND_KNOCK || t==LAST_KNOCK)
                    level.playSound(null,door,SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR,SoundSource.BLOCKS,.38F,1.15F);
                if (t>=36 && t<=96) {
                    move(npc,0,-5+(t-36)/15.0,0);
                    if (t%12==0) level.playSound(null,npc.blockPosition(),SoundEvents.WOOD_STEP,SoundSource.NEUTRAL,.9F,.73F);
                }
            }
            case "armed", "open" -> {
                if (t==12) {
                    var state = level.getBlockState(door);
                    if (state.is(Blocks.SPRUCE_DOOR)) ((DoorBlock)state.getBlock()).setOpen(npc,level,state,door,true);
                }
            }
            case "invite" -> {
                if (t<=20) move(npc,-1.7*t/20.,-1,0);
            }
            case "threshold", "leave", "shut" -> {
                var state = level.getBlockState(door);
                if (t==12 && state.is(Blocks.SPRUCE_DOOR))
                    ((DoorBlock)state.getBlock()).setOpen(npc,level,state,door,scene.step().id().equals("leave"));
            }
            case "undress" -> {
                if (t==16) exchange(level,door.offset(-3,1,-1),Blocks.AIR,COAT.get());
                if (t==36) exchange(level,door.offset(1,0,-1),Blocks.AIR,BOOTS.get());
                if (t==16 || t==36) level.playSound(null,door,SoundEvents.WOOL_PLACE,SoundSource.PLAYERS,.8f,.8f);
            }
            case "boots_turn" -> {
                move(npc,-1.7+1.55*Math.sin(t*Math.PI/38),-1,-90);
                if (t==18) {
                    exchange(level,door.offset(1,0,-1),BOOTS.get(),TURNED.get());
                    level.playSound(null,door,SoundEvents.WOOL_STEP,SoundSource.BLOCKS,1,.75f);
                }
            }
            case "corner" -> {
                if (t<=12) move(npc,-1.7*(1-t/12.),-1,-90);
                else if (t<=70) move(npc,0,-1-5*(t-12)/58.,180);
                else move(npc,2*(t-70)/30.,-6,-90);
            }
            case "soup" -> {
                if (t==24) {
                    exchange(level,door.offset(2,1,-4),Blocks.AIR,SOUP.get());
                    level.playSound(null,door.offset(2,1,-4),SoundEvents.WOOD_PLACE,SoundSource.BLOCKS,.38f,1.3f);
                }
            }
            case "settle" -> {
                if (t<=44) move(npc,2,-6+Math.min(1,t/44.),0);
                if (t==45) npc.sitAtTable();
            }
            case "fire" -> {
                if (t%19==1) level.playSound(null,door.offset(-2,0,-2),SoundEvents.CAMPFIRE_CRACKLE,SoundSource.BLOCKS,1,.85f);
            }
            case "close_book" -> {
                if (t==16) {
                    exchange(level,door.offset(1,1,-4),PAPERS.get(),CLOSED.get());
                    level.playSound(null,door.offset(1,1,-4),SoundEvents.BOOK_PAGE_TURN,SoundSource.BLOCKS,.6f,.85f);
                }
            }
            case "finish_food" -> {
                if (t==30) {
                    exchange(level,door.offset(2,1,-4),SOUP.get(),Blocks.AIR);
                    level.playSound(null,door.offset(2,1,-4),SoundEvents.GENERIC_EAT,SoundSource.PLAYERS,.25f,.9f);
                }
            }
            case "rise", "rise_short" -> {
                if (t==30) npc.standUp();
            }
            case "wrap" -> {
                if (t==42 && player!=null) {
                    var bread = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD);
                    if (!player.addItem(bread)) player.drop(bread,false);
                }
            }
            case "return_door" -> {
                if (t<=14) move(npc,2,-5-t/14.,180);
                else if (t<=38) move(npc,2-(t-14)/12.,-6,90);
                else if (t<=88) move(npc,0,-6+(t-38)/10.,0);
                else move(npc,-1.7*(t-88)/12.,-1,90);
            }
            case "dress" -> {
                if (t==15) exchange(level,door.offset(1,0,-1),TURNED.get(),Blocks.AIR);
                if (t==36) exchange(level,door.offset(-3,1,-1),COAT.get(),Blocks.AIR);
                if (t==15 || t==36) level.playSound(null,door,SoundEvents.WOOL_PLACE,SoundSource.PLAYERS,.8f,.8f);
            }
        }
    }

    private static void move(WinterNpc npc, double x, double z, float yaw) {
        var p = Vec3.atBottomCenterOf(npc.home()).add(x,x>=.75 && z>=-5.62?.5:0,z);
        npc.setPos(p);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setDeltaMovement(Vec3.ZERO);
    }
}
