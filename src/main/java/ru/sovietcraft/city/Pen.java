package ru.sovietcraft.city;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;

/** «Перо» строителя: локальные координаты (x — восток, y — вверх от уровня тротуара, z — юг) → блоки мира. */
public final class Pen {
    final ServerLevel level;
    final int ox, oy, oz;

    public Pen(ServerLevel level, int ox, int oy, int oz) {
        this.level = level; this.ox = ox; this.oy = oy; this.oz = oz;
    }

    public Pen at(int dx, int dz) { return new Pen(level, ox + dx, oy, oz + dz); }

    public BlockPos pos(int x, int y, int z) { return new BlockPos(ox + x, oy + y, oz + z); }

    public static void place(ServerLevel level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof FenceBlock || block instanceof IronBarsBlock || block instanceof WallBlock) {
            // setBlock с флагом 2 не вычисляет соединения и не обновляет соседей.
            state = Block.updateFromNeighbourShapes(state, level, pos);
            level.setBlock(pos, state, 3);
        } else {
            level.setBlock(pos, state, 2);
        }
    }

    public void set(int x, int y, int z, BlockState s) { place(level, pos(x, y, z), s); }

    public void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        int ax = Math.min(x1, x2), bx = Math.max(x1, x2);
        int ay = Math.min(y1, y2), by = Math.max(y1, y2);
        int az = Math.min(z1, z2), bz = Math.max(z1, z2);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = ax; x <= bx; x++)
            for (int y = ay; y <= by; y++)
                for (int z = az; z <= bz; z++)
                    place(level, m.set(ox + x, oy + y, oz + z), s);
    }
}
