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
        boolean seat = state.is(BENCH.get());
        if (!seat && (!state.is(Blocks.SPRUCE_DOOR) || state.getValue(DoorBlock.OPEN))) return null;
        for (var npc : level.getEntitiesOfClass(WinterNpc.class,new AABB(pos).inflate(8))) {
            var door = npc.home();
            if (door == null) continue;
            if (seat && npc.invited() && player.position().distanceToSqr(Vec3.atBottomCenterOf(door.offset(2,0,-3)))<=6.25 && pos.getZ()==door.getZ()-3 && pos.getY()==door.getY()
                    && pos.getX()>door.getX() && pos.getX()<=door.getX()+3) return new Target(npc,true);
            if (!seat && !npc.invited() && (pos.equals(door) || pos.equals(door.above()))) return new Target(npc,false);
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

    static void tick(WinterNpc npc, Dialogue scene) {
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
                if (t<=20) move(npc,-t/20.,-1,0);
            }
            case "settle" -> {
                if (t<=16) move(npc,-1+t/16.,-1,-90);
                else if (t<=60) move(npc,0,-1-(t-16)/11.,180);
                else if (t<=82) move(npc,(t-60)/11.,-5,-90);
                else if (t==83) {
                    move(npc,2,-5,0);
                    npc.sitAtTable();
                }
            }
        }
    }

    private static void move(WinterNpc npc, double x, double z, float yaw) {
        var p = Vec3.atBottomCenterOf(npc.home()).add(x,x>=.75?.5:0,z);
        npc.setPos(p);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setDeltaMovement(Vec3.ZERO);
    }
}
