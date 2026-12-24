package necrodwarf.verylongwinter;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@EventBusSubscriber(modid = VeryLongWinter.MODID)
public final class SnowWalking {
    private static final int SCALE = 16 * SnowDepth.UNITS;
    private static final VoxelShape[] FLOORS = new VoxelShape[SCALE + 1];
    static {
        FLOORS[0] = Shapes.empty();
        for (int i = 1; i <= SCALE; i++) FLOORS[i] = Shapes.box(0, 0, 0, 1, i / (double) SCALE, 1);
    }

    public record Pocket(BlockPos pos, BlockState snow, double rim, double floor) {
        public boolean contains(Player player) {
            return player.level().dimension() == Level.OVERWORLD && !player.isPassenger()
                    && !player.isSpectator() && !player.getAbilities().flying
                    && player.getY() <= rim + 0.001 && player.getY() >= floor - 0.01
                    && pos.closerToCenterThan(player.position(), 1.6)
                    && player.level().getBlockState(pos) == snow;
        }
    }

    // Count the visible layers plus at most one full snow block beneath them.
    public static int thickness(BlockGetter world, BlockPos pos, int layers) {
        return layers + (SnowDepth.layers(world.getBlockState(pos.below())) == 8 ? 8 : 0);
    }

    // Quarter pixels. The first layer yields one pixel, a block yields 4.5,
    // and the resistance of the lower snow limits sinking in very deep drifts.
    static int sinkUnits(int thickness) {
        return thickness <= 8 ? 4 + 2 * (thickness - 1) : 18 + Math.min(8, thickness - 8);
    }

    static final int MAX_IMPACT = 12 * SnowDepth.UNITS;

    // 0 is walking, 1 a short drop, 2 the ordinary jump. Each additional
    // block of descent adds one pixel until the snow or the depth cap runs out.
    static int impact(double distance, boolean jumped, boolean escaped) {
        if (distance >= 1.5) return Math.min(7, 1 + (int) Math.round(distance));
        if (escaped || distance < 0.75) return 0;
        return jumped ? 2 : 1;
    }

    static int landingUnits(BlockState state, int thickness, int impact) {
        int walk = sinkUnits(thickness);
        if (impact == 0) return walk;
        int jump = state.is(Blocks.SNOW) ? 8 * SnowDepth.UNITS : Math.max(6 * SnowDepth.UNITS, walk + 6);
        int target = impact == 1 ? walk + 2 : jump + (impact - 2) * SnowDepth.UNITS;
        return Math.min(Math.min(MAX_IMPACT, thickness * 2 * SnowDepth.UNITS - 1), target);
    }

    public static void land(Player player, double distance, boolean jumped, boolean escaped) {
        int impact = impact(distance, jumped, escaped);
        if (impact == 0) return;
        BlockPos pos = support(player);
        if (pos == null) return;
        if (impact >= 2) sink(player, pos, impact);
        if (!player.level().isClientSide) SnowDepth.land(player, pos, impact);
    }
    public static final Effort FIRM = new Effort(.40f, 1f, .8f);
    public record Effort(float speed, float lift, float pressure) {}

    public static Effort effort(int thickness, float packed) {
        float sink = sinkUnits(thickness) / (float) SnowDepth.UNITS;
        float resistance = (sink - 0.5f) / 6f * (1 - 0.82f * packed);
        return new Effort(FIRM.speed() * (0.99f - 0.45f * resistance), 1.15f + sink * (1 - 0.32f * packed),
                0.65f + 0.65f * resistance);
    }

    // Average over the stride corridor, including neighboring tiles. A normal
    // step occupies about 24 cells, with roughly 12 cells between contacts.
    public static Effort underfoot(Player player, BlockPos pos) {
        Level world = player.level();
        int layers = SnowDepth.layers(world.getBlockState(pos));
        int left = Mth.floor(player.getX() * 16) - 6;
        int north = Mth.floor(player.getZ() * 16) - 6;
        int density = 0;
        for (int bx = left >> 4; bx <= (left + 11) >> 4; bx++) {
            for (int bz = north >> 4; bz <= (north + 11) >> 4; bz++) {
                LevelChunk chunk = world.getChunkSource().getChunkNow(bx >> 4, bz >> 4);
                if (chunk == null) continue;
                var tracks = chunk.getExistingDataOrNull(VeryLongWinter.TRACKS);
                if (tracks == null) continue;
                var tile = tracks.tiles().get(new BlockPos(bx, pos.getY(), bz));
                if (tile == null || tile.layers() != layers) continue;
                int x0 = left - bx * 16;
                int z0 = north - bz * 16;
                for (int z = Math.max(0, z0); z < Math.min(16, z0 + 12); z++) {
                    for (int x = Math.max(0, x0); x < Math.min(16, x0 + 12); x++) {
                        density += tile.packed()[z * 16 + x];
                    }
                }
            }
        }
        float packed = Math.min(1f, density / (24f * SnowDepth.PACK_LIMIT));
        return effort(thickness(world, pos, layers), packed);
    }

    public static boolean walking(Player player) {
        return Boolean.TRUE.equals(player.getExistingDataOrNull(VeryLongWinter.WINTER))
                && player.level().dimension() == Level.OVERWORLD && !player.isPassenger()
                && !player.isSpectator() && !player.getAbilities().flying && !player.isFallFlying();
    }

    private static double floor(Player player, BlockPos pos, BlockState state, boolean compressed) {
        int layers = SnowDepth.layers(state);
        if (!compressed) return pos.getY() + layers / 8.0 - (state.is(Blocks.SNOW) ? 0.125 : 0);
        int thickness = thickness(player.level(), pos, layers);
        return pos.getY() + layers / 8.0 - sinkUnits(thickness) / (double) SCALE;
    }

    public static BlockPos support(Player player) {
        return support(player, player.getX(), player.getZ(), walking(player));
    }

    public static BlockPos support(Player player, double x, double z, boolean compressed) {
        BlockPos pos = BlockPos.containing(x, player.getY() + 0.001, z);
        for (int dy = 1; dy >= -1; dy--) {
            BlockPos candidate = pos.above(dy);
            BlockState state = player.level().getBlockState(candidate);
            if (SnowDepth.layers(state) > 0 && Math.abs(player.getY() - floor(player, candidate, state, compressed)) < 0.01) {
                return candidate;
            }
        }
        return null;
    }

    public static void setWinter(Player player, boolean active) {
        if (!active && walking(player)) {
            Pocket pocket = player.getExistingDataOrNull(VeryLongWinter.POCKET);
            BlockPos pos = pocket != null && pocket.contains(player) ? pocket.pos : support(player);
            if (pos != null) {
                double rim = floor(player, pos, player.level().getBlockState(pos), false);
                double rise = rim - player.getY();
                if (rise > 0 && player.level().noCollision(player, player.getBoundingBox().move(0, rise, 0))) {
                    player.setPos(player.getX(), rim, player.getZ());
                }
            }
            player.removeData(VeryLongWinter.POCKET);
        }
        player.setData(VeryLongWinter.WINTER, active);
    }

    static boolean sink(Player player, BlockPos pos, int impact) {
        if (!player.onGround() || !pos.equals(support(player))) return false;
        BlockState snow = player.level().getBlockState(pos);
        double rim = player.getY();
        // Landing depth is measured from the uncompressed surface, not from the walking floor.
        double surface = pos.getY() + SnowDepth.layers(snow) / 8.0;
        int thickness = thickness(player.level(), pos, SnowDepth.layers(snow));
        if (thickness == 1) return false;
        double floor = surface - landingUnits(snow, thickness, impact) / (double) SCALE;
        if (floor >= rim - 0.001) return false;
        Pocket pocket = new Pocket(pos, snow, rim, floor);
        if (!pocket.contains(player)) return false;
        player.setData(VeryLongWinter.POCKET, pocket);
        player.setDeltaMovement(0, Math.min(0, player.getDeltaMovement().y), 0);
        return true;
    }

    public static VoxelShape collision(Player player, BlockPos pos, BlockState state) {
        Pocket pocket = player.getExistingDataOrNull(VeryLongWinter.POCKET);
        boolean compressed = walking(player);
        if (pocket == null && !compressed) return null;
        double top = floor(player, pos, state, compressed);
        if (compressed && SnowDepth.layers(state) == 8) {
            BlockState above = player.level().getBlockState(pos.above());
            if (SnowDepth.layers(above) > 0) top = Math.min(pos.getY() + 1, floor(player, pos.above(), above, true));
            else if (!above.isAir()) return null;
        }
        if (pocket != null && pocket.contains(player) && top <= pocket.rim + 0.001 && top > pocket.floor) {
            top = pocket.floor;
        } else if (!compressed) return null;
        int units = (int) Math.round((top - pos.getY()) * SCALE);
        return FLOORS[Math.clamp(units, 0, SCALE)];
    }

    @SubscribeEvent
    public static void tick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        Pocket pocket = player.getExistingDataOrNull(VeryLongWinter.POCKET);
        if (pocket != null && !pocket.contains(player)) player.removeData(VeryLongWinter.POCKET);
    }
}
