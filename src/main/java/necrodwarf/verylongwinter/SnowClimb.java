package necrodwarf.verylongwinter;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class SnowClimb {
    public static final int DURATION = 36;
    public static final float HALF_ZONE = .085f;

    public static float cursor(float ticks) {
        return 1 - Math.abs(1 - ticks % 72 / 36);
    }

    public static float target(int hits) {
        return hits == 0 ? .64f : .36f;
    }

    public static int press(int hits, float ticks) {
        return Math.abs(cursor(ticks) - target(hits)) <= HALF_ZONE ? hits + 1 : 0;
    }

    public static float ease(float time, float start, float end) {
        float x = Mth.clamp((time - start) / (end - start), 0, 1);
        return x * x * (3 - 2 * x);
    }

    public record Path(Vec3 start, Vec3 end, double crest) {
        public Vec3 at(float tick) {
            Vec3 point = start.lerp(end, ease(tick, 10, 26));
            double height = Mth.lerp(ease(tick, 0, 10), start.y, crest);
            return new Vec3(point.x, Mth.lerp(ease(tick, 26, 32), height, end.y), point.z);
        }
    }

    public static Path plan(Player player, SnowWalking.Pocket pocket) {
        Direction front = player.getDirection();
        var world = player.level();
        Vec3 start = player.position();
        for (Direction side : new Direction[]{front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()}) {
            var column = pocket.pos().relative(side);
            if (!world.hasChunkAt(column) || !world.getWorldBorder().isWithinBounds(column)) continue;
            for (int dy = 1; dy >= -1; dy--) {
                var pos = column.above(dy);
                var state = world.getBlockState(pos);
                if (!state.getFluidState().isEmpty()) break;
                double y;
                if (SnowDepth.layers(state) > 0) {
                    // The pocket temporarily lowers adjoining snow. Aim for its restored height.
                    y = SnowWalking.floor(player, pos, state, true);
                } else if (state.isFaceSturdy(world, pos, Direction.UP)) {
                    y = pos.getY() + 1;
                } else continue;
                if (y < pocket.rim() - .5 || y > pocket.rim() + .6) break;
                Vec3 end = new Vec3(pos.getX() + .5, y, pos.getZ() + .5);
                double crest = Math.max(y, pocket.rim()) + .04;
                var box = player.getBoundingBox();
                var raised = box.move(0, crest - start.y, 0);
                if (world.noCollision(player, box.expandTowards(0, crest - start.y, 0))
                        && world.noCollision(player, raised.expandTowards(end.x - start.x, 0, end.z - start.z))
                        && world.noCollision(player, box.move(end.subtract(start)).expandTowards(0, crest - y, 0))) {
                    return new Path(start, end, crest);
                }
                break;
            }
        }
        // Surrounded by walls or drops. Recover on the lip without crossing them.
        return new Path(start, new Vec3(start.x, pocket.rim(), start.z), pocket.rim() + .04);
    }
}
