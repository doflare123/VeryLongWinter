package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;


import java.util.function.Supplier;

public final class WinterNpc extends PathfinderMob {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, VeryLongWinter.MODID);
    public static final Supplier<EntityType<WinterNpc>> TYPE = TYPES.register("npc", () ->
            EntityType.Builder.of(WinterNpc::new, MobCategory.CREATURE).sized(.65F, 2F)
                    .eyeHeight(1.65F).clientTrackingRange(10).build("verylongwinter:npc"));

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent event) -> event.put(TYPE.get(),
                Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, .24).build()));
    }

    public enum Role { KEEPER, HUNTER }
    public enum Stance { STAND, SIT, BOW }
    public enum Action { IDLE, WALK, LISTEN, SPEAK, REACH, WAVE, CROSS, SERVE, SMILE, BREAD, LOOK, RISE }
    private static final EntityDataAccessor<Integer> ROLE = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> STANCE = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> FROZEN = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> IN_SCENE = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<java.util.Optional<BlockPos>> HOME =
            SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Integer> VISIT = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> TEACHER = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> AIM = SynchedEntityData.defineId(WinterNpc.class, EntityDataSerializers.BOOLEAN);

    public BlockPos home() { return entityData.get(HOME).orElse(null); }
    void setHome(BlockPos pos) { entityData.set(HOME,java.util.Optional.of(pos)); }
    public boolean teacher() { return entityData.get(TEACHER); }
    void setTeacher() { entityData.set(TEACHER,true); }
    public HouseScene.Stage stage() { return HouseScene.Stage.values()[entityData.get(VISIT)]; }
    void stage(HouseScene.Stage stage) { entityData.set(VISIT,stage.ordinal()); }
    void standUp() { entityData.set(STANCE, Stance.STAND.ordinal()); }
    public boolean onTask() { return entityData.get(IN_SCENE); }
    public boolean aiming() { return entityData.get(AIM); }
    void aim(boolean value) { entityData.set(AIM,value); }
    void sitAtTable() { entityData.set(STANCE, Stance.SIT.ordinal()); }
    @Override public boolean isPushable() { return home()==null && super.isPushable(); }

    private BlockPos destination;
    private BlockState expected;
    private int remaining;
    private LivingEntity partner;

    public WinterNpc(EntityType<? extends WinterNpc> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 5));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(HOME,java.util.Optional.empty()).define(VISIT,0).define(TEACHER,false).define(AIM,false);
        data.define(ROLE, 0).define(STANCE, 0).define(ACTION, 0).define(START, 0L).define(FROZEN, -1)
                .define(IN_SCENE, false);
    }

    public Role role() { return Role.values()[entityData.get(ROLE)]; }
    public Stance stance() { return Stance.values()[entityData.get(STANCE)]; }
    public Action action() { return Action.values()[entityData.get(ACTION)]; }
    boolean available() { return action() == Action.IDLE && !entityData.get(IN_SCENE); }
    public long started() { return entityData.get(START); }

    @Override public Component getTypeName() {
        return Component.translatable(role() == Role.HUNTER ? "entity.verylongwinter.hunter" : "entity.verylongwinter.npc");
    }

    @Override public EntityDimensions getDefaultDimensions(Pose pose) {
        var size = super.getDefaultDimensions(pose);
        return switch (stance()) {
            case STAND -> size;
            case SIT -> size.scale(1, .68F);
            case BOW -> size.scale(1, .87F);
        };
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == STANCE) refreshDimensions();
    }

    public void pose(Stance stance) {
        stopTask();
        entityData.set(STANCE, stance.ordinal());
    }

    private void begin(Action action, int ticks) {
        entityData.set(ACTION, action.ordinal());
        entityData.set(START, level().getGameTime());
        remaining = ticks;
    }

    public void stopTask() {
        aim(false);
        entityData.set(IN_SCENE, false);
        entityData.set(FROZEN, -1);
        if (partner instanceof WinterNpc other && other.partner == this && other.action() == Action.LISTEN) {
            other.partner = null;
            other.begin(Action.IDLE, 0);
        }
        getNavigation().stop();
        partner = null;
        expected = null;
        destination = null;
        begin(Action.IDLE, 0);
    }

    public void wave() {
        stopTask();
        begin(Action.WAVE, 34);
    }

    public void speak(Component words, LivingEntity listener) {
        stopTask();
        partner = listener;
        int duration = Math.clamp(words.getString().length() * 2, 45, 160);
        begin(Action.SPEAK, duration);
        if (listener instanceof WinterNpc other && other.available()) {
            other.partner = this;
            other.begin(Action.LISTEN, duration);
        }
        var message = Component.translatable("chat.type.text", getDisplayName(), words);
        for (Player player : level().players()) {
            if (distanceToSqr(player) <= 144) player.displayClientMessage(message, false);
        }
    }

    public int frozen() { return entityData.get(FROZEN); }

    void playScene(Player player, Action action, int elapsed, int ticks) {
        stopTask();
        partner = player;
        entityData.set(IN_SCENE, true);
        begin(ticks == 0 ? Action.IDLE : action, ticks);
        entityData.set(START, level().getGameTime() - elapsed);
    }

    void freezeScene(boolean paused, int elapsed) {
        if (!paused) entityData.set(START, level().getGameTime() - elapsed);
        entityData.set(FROZEN, paused ? elapsed : -1);
    }

    @Override protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) Conversations.open(serverPlayer, this);
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    public boolean travel(BlockPos pos, boolean use) {
        if (!level().isLoaded(pos) || !pos.closerToCenterThan(position(), 32)) return false;
        BlockState state = level().getBlockState(pos);
        if (use && !(state.getBlock() instanceof LeverBlock || state.getBlock() instanceof BellBlock
                || state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand())) return false;
        pose(Stance.STAND);
        destination = pos.immutable();
        expected = use ? state : null;
        begin(Action.WALK, 300);
        return true;
    }

    private boolean reachable() {
        Vec3 center = Vec3.atCenterOf(destination);
        if (getEyePosition().distanceToSqr(center) > 5.76) return false;
        var hit = level().clip(new ClipContext(getEyePosition(), center, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, this));
        return hit.getBlockPos().equals(destination);
    }

    private void activate() {
        if (!reachable()) return;
        if (expected.getBlock() instanceof LeverBlock lever) {
            lever.pull(expected, level(), destination, null);
        } else if (expected.getBlock() instanceof DoorBlock door) {
            door.setOpen(this, level(), expected, destination, !expected.getValue(DoorBlock.OPEN));
        } else if (expected.getBlock() instanceof BellBlock bell) {
            bell.attemptToRing(this, level(), destination, getDirection());
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (entityData.get(IN_SCENE)) {
            getLookControl().setLookAt(partner, 30, 30);
            return;
        }
        if (action() == Action.IDLE) return;
        if (partner != null) {
            if (!partner.isAlive() || partner.level() != level() || distanceToSqr(partner) > 144) {
                stopTask();
                return;
            }
            getLookControl().setLookAt(partner, 30, 30);
        }
        if (destination != null) {
            if (!level().isLoaded(destination) || expected != null && level().getBlockState(destination) != expected) {
                stopTask();
                return;
            }
            Vec3 center = Vec3.atCenterOf(destination);
            getLookControl().setLookAt(center.x, center.y, center.z, 30, 30);
            if (action() == Action.WALK) {
                if (expected != null && reachable()) {
                    getNavigation().stop();
                    begin(Action.REACH, 24);
                    return;
                }
                if (expected == null && position().distanceToSqr(Vec3.atBottomCenterOf(destination)) < .81) {
                    stopTask();
                    return;
                }
                if (remaining % 20 == 0) getNavigation().moveTo(center.x, destination.getY(), center.z, 1);
            } else if (remaining == 12) {
                activate();
                destination = null;
                expected = null;
            }
        }
        if (--remaining <= 0) {
            if (action() == Action.SPEAK && partner instanceof Player) begin(Action.LISTEN, 80);
            else stopTask();
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (home()!=null) tag.putLong("HouseDoor",home().asLong());
        tag.putInt("VisitStage", stage().ordinal());
        tag.putBoolean("Teacher",teacher());
        tag.putString("Role", role().name());
        tag.putString("Stance", stance().name());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        stopTask();
        if (tag.contains("HouseDoor")) setHome(BlockPos.of(tag.getLong("HouseDoor")));
        entityData.set(TEACHER,tag.getBoolean("Teacher"));
        entityData.set(VISIT,Math.clamp(tag.contains("VisitStage") ? tag.getInt("VisitStage") :
                tag.getBoolean("Invited") ? 1 : 0,0,HouseScene.Stage.values().length-1));
        entityData.set(ROLE, Role.HUNTER.name().equalsIgnoreCase(tag.getString("Role")) ? 1 : 0);
        for (Stance value : Stance.values()) {
            if (value.name().equalsIgnoreCase(tag.getString("Stance"))) pose(value);
        }
    }
}
