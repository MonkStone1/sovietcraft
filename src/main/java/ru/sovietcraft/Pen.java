package ru.sovietcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** «Перо» строителя: локальные координаты (x — восток, y — вверх от уровня тротуара, z — юг) → блоки мира. */
final class Pen {
    final ServerLevel level;
    final int ox, oy, oz;

    Pen(ServerLevel level, int ox, int oy, int oz) {
        this.level = level; this.ox = ox; this.oy = oy; this.oz = oz;
    }

    Pen at(int dx, int dz) { return new Pen(level, ox + dx, oy, oz + dz); }

    BlockPos pos(int x, int y, int z) { return new BlockPos(ox + x, oy + y, oz + z); }

    void set(int x, int y, int z, BlockState s) { level.setBlock(pos(x, y, z), s, 2); }

    void fill(int x1, int y1, int z1, int x2, int y2, int z2, BlockState s) {
        int ax = Math.min(x1, x2), bx = Math.max(x1, x2);
        int ay = Math.min(y1, y2), by = Math.max(y1, y2);
        int az = Math.min(z1, z2), bz = Math.max(z1, z2);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = ax; x <= bx; x++)
            for (int y = ay; y <= by; y++)
                for (int z = az; z <= bz; z++)
                    level.setBlock(m.set(ox + x, oy + y, oz + z), s, 2);
    }
}
