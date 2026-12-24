package necrodwarf.verylongwinter.client;

import foundry.veil.api.client.render.post.PostPipeline;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4i;

import java.util.Arrays;

final class RiverSurface {
    // One byte per XZ column in the lighting volume. The scan runs bottom to top,
    // so the last ice/water block wins. The shader also checks actual surface depth.
    private final Vector4i[] columns = new Vector4i[64];
    private boolean present;

    RiverSurface() {
        Arrays.setAll(columns, i -> new Vector4i());
    }

    void reset() {
        present = false;
        for (Vector4i column : columns) column.zero();
    }

    void record(int x, int row, BlockState state) {
        int type;
        if (state.is(Blocks.WATER)) type = 1;
        else if (state.is(Blocks.ICE) || state.is(Blocks.FROSTED_ICE)) type = 2;
        else if (state.is(Blocks.PACKED_ICE)) type = 3;
        else if (state.is(Blocks.BLUE_ICE)) type = 4;
        else return;

        int index = (row & 31) * 32 + x;
        Vector4i pack = columns[index >> 4];
        int component = (index >> 2) & 3;
        int shift = (index & 3) * 8;
        int cell = (type << 4) | (row >> 5);
        pack.setComponent(component, (pack.get(component) & ~(255 << shift)) | (cell << shift));
        present = true;
    }

    void upload(PostPipeline pass, Vec3 eye, double seconds, float gust) {
        pass.getUniformSafe("HasRiver").setInt(present ? 1 : 0);
        if (present) pass.getUniformSafe("RiverCells").setIVectors(columns);
        pass.getUniformSafe("RiverView").setVector((float) eye.x, (float) eye.z, (float) seconds, gust);
    }
}
