package necrodwarf.verylongwinter.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

import java.util.ArrayList;
import java.util.List;

import necrodwarf.verylongwinter.SnowDepth;
import static necrodwarf.verylongwinter.SnowDepth.GRID;

final class SnowModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Surface> SURFACE = new ModelProperty<>();

    private static final int SCALE = 4 * GRID * SnowDepth.UNITS;

    private record Surface(int[] heights, int light, int capLayers) {
        int depth(int x, int z) {
            return heights[z * (GRID + 1) + x];
        }
    }

    SnowModel(BakedModel original) {
        super(original);
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        data = super.getModelData(level, pos, state, data);
        int layers = SnowDepth.layers(state);
        // The cap owns the profile even where a deep print cuts into its support.
        int cap = layers == 8 ? SnowDepth.layers(level.getBlockState(pos.above())) : 0;
        if (cap > 0) {
            if (cap >= 6) return data;
            pos = pos.above();
            layers = cap;
        }
        SnowDepth.Tile[] tiles = null;
        // Include unmarked neighbors so a bevel can cross a block or chunk boundary.
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                BlockPos other = pos.offset(dx, 0, dz);
                var tile = SnowTracks.get(other);
                if (tile == null || tile.layers() != layers || SnowDepth.layers(level.getBlockState(other)) != layers) continue;
                if (tiles == null) tiles = new SnowDepth.Tile[9];
                tiles[(dz + 1) * 3 + dx + 1] = tile;
            }
        }
        if (tiles == null) return data;
        int[] limits = new int[9];
        for (int i = 0; i < limits.length; i++) {
            limits[i] = edgeLimit(level, pos.offset(i % 3 - 1, 0, i / 3 - 1), layers);
        }
        int[] heights = new int[(GRID + 1) * (GRID + 1)];
        boolean deformed = false;
        for (int z = 0; z <= GRID; z++) {
            for (int x = 0; x <= GRID; x++) {
                int depth;
                if (x == 0 || z == 0 || x == GRID || z == GRID) {
                    depth = edge(limits, tiles, x, z);
                } else {
                    var tile = tiles[4];
                    if (tile == null) continue;
                    depth = tile.depth(x - 1, z - 1) + tile.depth(x, z - 1)
                            + tile.depth(x - 1, z) + tile.depth(x, z);
                }
                heights[z * (GRID + 1) + x] = depth;
                deformed |= depth != 0;
            }
        }
        if (!deformed) return data;
        int light = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, pos.above());
        return data.derive().with(SURFACE, new Surface(heights, light, cap)).build();
    }

    private static final int[] WEIGHTS = {1, 4, 7, 7, 4, 1};

    // -1 marks continuous snow, including tiles without tracks.
    private static int edgeLimit(BlockAndTintGetter level, BlockPos pos, int layers) {
        BlockState neighbor = level.getBlockState(pos);
        int adjacent = SnowDepth.layers(neighbor);
        if (adjacent == layers) return -1;
        if (neighbor.isSolidRender(level, pos)) return 0;
        if (adjacent > 0) return Math.max(0, layers - adjacent) * SCALE / 8;
        if (layers < 6 && level.getBlockState(pos.below()).isSolidRender(level, pos.below())) {
            return layers * SCALE / 8;
        }
        return SCALE;
    }

    private static int tileIndex(int x, int z) {
        return 4 + (z >> 4) * 3 + (x >> 4);
    }

    private static int edge(int[] limits, SnowDepth.Tile[] tiles, int x, int z) {
        int sum = 0;
        int limit = Integer.MAX_VALUE;
        for (int i = x - 1; i <= x; i++) {
            for (int j = z - 1; j <= z; j++) {
                int index = tileIndex(i, j);
                if (limits[index] >= 0) limit = Math.min(limit, limits[index]);
                else if (tiles[index] != null) sum += tiles[index].depth(i & 15, j & 15);
            }
        }
        if (limit == Integer.MAX_VALUE) return sum;
        if (limit == 0) return 0;
        // A narrow ridge between landings can otherwise stand a full boot depth
        // above its neighbors. Filter only exposed rims, before clipping to the ledge.
        int weighted = 0, total = 0;
        for (int j = z - 3; j < z + 3; j++) {
            for (int i = x - 3; i < x + 3; i++) {
                int index = tileIndex(i, j);
                if (limits[index] >= 0) continue;
                int weight = WEIGHTS[i - x + 3] * WEIGHTS[j - z + 3];
                var tile = tiles[index];
                if (tile != null) weighted += weight * tile.depth(i & 15, j & 15);
                total += weight;
            }
        }
        return Math.min(limit, Math.round(4f * weighted / total));
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        var quads = super.getQuads(state, side, random, data, type);
        Surface surface = data.get(SURFACE);
        if (surface == null || quads.isEmpty() || side == Direction.DOWN) return quads;
        var result = new ArrayList<BakedQuad>();
        for (var quad : quads) {
            if (quad.getVertices().length == 32 && quad.getDirection().getAxis().isHorizontal()) {
                sideQuads(result, quad, surface);
                continue;
            }
            if (surface.capLayers > 0 || quad.getDirection() != Direction.UP || quad.getVertices().length != 32) {
                result.add(quad);
                continue;
            }
            for (int z = 0; z < GRID; z++) {
                for (int x = 0; x < GRID;) {
                    int end = x + 1;
                    int depth = surface.depth(x, z);
                    if (surface.depth(x, z + 1) == depth && surface.depth(end, z) == depth
                            && surface.depth(end, z + 1) == depth) {
                        while (end < GRID && surface.depth(end + 1, z) == depth
                                && surface.depth(end + 1, z + 1) == depth) end++;
                    }
                    int[] v = quad.getVertices().clone();
                    vertex(v, 0, quad, x, z, surface);
                    vertex(v, 8, quad, x, z + 1, surface);
                    vertex(v, 16, quad, end, z + 1, surface);
                    vertex(v, 24, quad, end, z, surface);
                    result.add(new BakedQuad(v, quad.getTintIndex(), Direction.UP, quad.getSprite(),
                            quad.isShade(), quad.hasAmbientOcclusion()));
                    x = end;
                }
            }
        }
        return result;
    }

    // Vanilla side quads run top-left, bottom-left, bottom-right, top-right.
    // Follow that winding so each strip shares its upper endpoints with the roof.
    private static void sideQuads(List<BakedQuad> out, BakedQuad quad, Surface surface) {
        int[] v = quad.getVertices();
        int x = Math.round(Float.intBitsToFloat(v[0]) * GRID);
        int z = Math.round(Float.intBitsToFloat(v[2]) * GRID);
        int dx = quad.getDirection().getStepZ();
        int dz = -quad.getDirection().getStepX();
        float height = Float.intBitsToFloat(v[1]);
        if (height <= 0 || x + dx * GRID < 0 || x + dx * GRID > GRID
                || z + dz * GRID < 0 || z + dz * GRID > GRID) {
            out.add(quad);
            return;
        }
        boolean support = surface.capLayers > 0;
        float cap = support ? surface.capLayers / 8f : height;
        for (int i = 0; i < GRID;) {
            int end = i + 1;
            int a = surface.depth(x + i * dx, z + i * dz);
            int b = surface.depth(x + end * dx, z + end * dz);
            if (a == b) {
                while (end < GRID && surface.depth(x + (end + 1) * dx, z + (end + 1) * dz) == a) end++;
            }
            if (i == 0 && end == GRID && a == 0) {
                out.add(quad);
                return;
            }
            float u = i / (float) GRID, w = end / (float) GRID;
            float left = cap - a / (float) SCALE, right = cap - b / (float) SCALE;
            // Split exactly where the profile crosses the cap/support boundary.
            if (left * right < 0) {
                float cut = u + (w - u) * left / (left - right);
                strip(out, quad, u, cut, left, 0, support);
                strip(out, quad, cut, w, 0, right, support);
            } else strip(out, quad, u, w, left, right, support);
            i = end;
        }
    }

    private static void strip(List<BakedQuad> out, BakedQuad quad, float from, float to,
                              float left, float right, boolean support) {
        if (support) {
            left = 1 + Math.min(0, left);
            right = 1 + Math.min(0, right);
        } else if (left <= 0 && right <= 0) return;
        int[] v = quad.getVertices().clone();
        sideVertex(v, 0, quad.getVertices(), from, left);
        sideVertex(v, 8, quad.getVertices(), from, 0);
        sideVertex(v, 16, quad.getVertices(), to, 0);
        sideVertex(v, 24, quad.getVertices(), to, right);
        out.add(new BakedQuad(v, quad.getTintIndex(), quad.getDirection(), quad.getSprite(),
                quad.isShade(), quad.hasAmbientOcclusion()));
    }

    private static void sideVertex(int[] v, int offset, int[] original, float u, float y) {
        // Crop the original texture at the snow line, keeping texels fixed in world space.
        float down = 1 - y / Float.intBitsToFloat(original[1]);
        for (int k = 0; k <= 5; k++) {
            if (k == 3) continue;
            float base = Float.intBitsToFloat(original[k]);
            v[offset + k] = Float.floatToRawIntBits(base + u * (Float.intBitsToFloat(original[k + 24]) - base)
                    + down * (Float.intBitsToFloat(original[k + 8]) - base));
        }
    }
    private static void vertex(int[] v, int offset, BakedQuad source, int x, int z, Surface surface) {
        int[] original = source.getVertices();
        float u = x / (float) GRID;
        float w = z / (float) GRID;
        int depth = surface.depth(x, z);
        v[offset] = Float.floatToRawIntBits(u);
        v[offset + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(original[1]) - depth / (float) SCALE);
        v[offset + 2] = Float.floatToRawIntBits(w);
        v[offset + 3] = 0xff000000 | (255 - 2 * depth / SnowDepth.UNITS) * 0x010101;
        for (int k = 4; k <= 5; k++) {
            float base = Float.intBitsToFloat(original[k]);
            v[offset + k] = Float.floatToRawIntBits(base + u * (Float.intBitsToFloat(original[k + 24]) - base)
                    + w * (Float.intBitsToFloat(original[k + 8]) - base));
        }
        // Slanted faces inside a snow cube would otherwise sample its dark interior.
        v[offset + 6] = surface.light;
        v[offset + 7] = 0;
    }
}
