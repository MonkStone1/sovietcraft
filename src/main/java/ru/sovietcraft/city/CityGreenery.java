package ru.sovietcraft.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Зелень дворов: деревья, кусты и сорняки на газонах. Детерминированный шум, без случайности в рантайме. */
final class CityGreenery {
    private CityGreenery() { }

    static void vegetation(Pen c) {
        // детерминированный шум по координатам, чтобы перезапуск не менял картинку
        for (int x = X0; x <= X1; x++) {
            for (int z = Z0; z <= Z1; z++) {
                // только газон — не дороги, не площадь, не тротуары
                if (surface(x, z) != GRASS) continue;
                // не ставим деревья вплотную к домам и монументу
                if (Math.abs(x) <= 3 && Math.abs(z) <= 3) continue;
                if (isNearBuilding(x, z) || isNearPlayground(x, z)
                    || (Math.abs(x - 31) <= 1 && Math.abs(z - 22) <= 1)) continue;
                int h = (x * 374761393 + z * 668265263) ^ (x * z * 951313);
                h = h & 0x7fffffff;
                int r = h % 100;
                if (r == 0) {
                    // большое дерево 1% газонов
                    oakTree(c, x, z);
                } else if (r == 1) {
                    birchTree(c, x, z);
                } else if (r == 2 || r == 3) {
                    // куст
                    bush(c, x, z);
                } else if (r < 12) {
                    // сорняк — короткая трава / цветок
                    weed(c, x, z, h);
                }
            }
        }
        // аллея вдоль проспекта к вокзалу и вдоль главной улицы — берёзки
        for (int z = 10; z <= 50; z += 6) {
            if (z == 34 || z == 35 || z == 6 || z == 7) continue;
            tryPlantTree(c, -7, z);
            tryPlantTree(c, 7, z);
        }
        for (int x = -50; x <= 50; x += 6) {
            if (x >= -12 && x <= 12) continue;
            tryPlantTree(c, x, -7);
            tryPlantTree(c, x, 7);
        }
        // отдельные крупные деревья у школ и за домами
        oakTree(c, -40, -15);
        oakTree(c, 40, -15);
        birchTree(c, -45, 30);
        birchTree(c, 45, 30);
        oakTree(c, -48, 48);
        oakTree(c, 48, 48);
    }

    static void tryPlantTree(Pen c, int x, int z) {
        if (surface(x, z) != GRASS) return;
        if (isNearBuilding(x, z)) return;
        if (c.level.getBlockState(c.pos(x, 1, z)).isAir()) oakTree(c, x, z);
    }

    static void oakTree(Pen c, int x, int z) {
        if (isNearBuilding(x, z) || isNearPlayground(x, z)) return;
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int h = 5;
        for (int y = 1; y <= h; y++) c.set(x, y, z, CityProps.s(Blocks.OAK_LOG));
        // крона
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = h - 1; dy <= h + 1; dy++) {
            if (dx == 0 && dz == 0 && dy <= h) continue;
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
            BlockPos p = c.pos(x + dx, dy, z + dz);
            if (c.level.getBlockState(p).isAir()) c.set(x + dx, dy, z + dz, CityProps.s(Blocks.OAK_LEAVES));
        }
        c.set(x, h + 1, z, CityProps.s(Blocks.OAK_LEAVES));
    }

    static void birchTree(Pen c, int x, int z) {
        if (isNearBuilding(x, z) || isNearPlayground(x, z)) return;
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int h = 5;
        for (int y = 1; y <= h; y++) c.set(x, y, z, CityProps.s(Blocks.BIRCH_LOG));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = h - 1; dy <= h + 1; dy++) {
            if (dx == 0 && dz == 0 && dy <= h) continue;
            BlockPos p = c.pos(x + dx, dy, z + dz);
            if (c.level.getBlockState(p).isAir()) c.set(x + dx, dy, z + dz, CityProps.s(Blocks.BIRCH_LEAVES));
        }
        c.set(x, h + 2, z, CityProps.s(Blocks.BIRCH_LEAVES));
    }

    static void bush(Pen c, int x, int z) {
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        // 1-2 блока листвы как куст
        c.set(x, 1, z, OAK_LEAVES_B);
        int h = (x * 17 + z * 31) & 1;
        if (h == 0 && c.level.getBlockState(c.pos(x + 1, 1, z)).isAir()) c.set(x + 1, 1, z, OAK_LEAVES_B);
        if (h == 1 && c.level.getBlockState(c.pos(x, 1, z + 1)).isAir()) c.set(x, 1, z + 1, OAK_LEAVES_B);
    }

    static void weed(Pen c, int x, int z, int rnd) {
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int v = rnd % 12;
        if (v < 6) c.set(x, 1, z, CityProps.s(Blocks.SHORT_GRASS));
        else if (v < 8) c.set(x, 1, z, CityProps.s(Blocks.FERN));
        else if (v == 8) c.set(x, 1, z, CityProps.s(Blocks.POPPY));
        else if (v == 9) c.set(x, 1, z, CityProps.s(Blocks.DANDELION));
        else if (v == 10) c.set(x, 1, z, CityProps.s(Blocks.OXEYE_DAISY));
        else {
            c.set(x, 1, z, CityProps.s(Blocks.DEAD_BUSH));
            // иногда рядом ещё кустик сухой травы
            if ((rnd & 1) == 0 && c.level.getBlockState(c.pos(x + 1, 1, z)).isAir()) c.set(x + 1, 1, z, CityProps.s(Blocks.SHORT_GRASS));
        }
    }

    static void weedPatch(Pen c, int ox, int oz, int rx, int rz) {
        for (int dx = -rx; dx <= rx; dx++) for (int dz = -rz; dz <= rz; dz++) {
            int x = ox + dx, z = oz + dz;
            if (surface(x, z) != GRASS) continue;
            int h = (x * 374761393 ^ z * 668265263) & 0x7fffffff;
            if ((h % 4) == 0 && c.level.getBlockState(c.pos(x, 1, z)).isAir()) {
                int v = (h >> 8) % 10;
                if (v < 4) c.set(x, 1, z, CityProps.s(Blocks.SHORT_GRASS));
                else if (v < 6 && c.level.getBlockState(c.pos(x, 2, z)).isAir()) c.set(x, 1, z, CityProps.s(Blocks.TALL_GRASS).setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
                else if (v < 7) c.set(x, 1, z, OAK_LEAVES_B);
                else if (v < 8) c.set(x, 1, z, CityProps.s(Blocks.FERN));
                else c.set(x, 1, z, CityProps.s(Blocks.DEAD_BUSH));
                // высокая трава занимает 2 блока
                if (c.level.getBlockState(c.pos(x, 1, z)).is(CityProps.s(Blocks.TALL_GRASS).getBlock()) && c.level.getBlockState(c.pos(x, 2, z)).isAir()) {
                    c.set(x, 2, z, CityProps.s(Blocks.TALL_GRASS).setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
                }
            }
        }
    }
}
