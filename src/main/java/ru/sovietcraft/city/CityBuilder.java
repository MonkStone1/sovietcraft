package ru.sovietcraft.city;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import ru.sovietcraft.ModBlocks;
import ru.sovietcraft.city.CityGeometry.HouseSite;
import ru.sovietcraft.city.CityGeometry.Inst;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/**
 * Сборка города: земля, корпуса, убранство и двор по локальным координатам через Pen.
 * Рельеф и двор — здесь, дома и учреждения — в CityHouses/CityInstitutions,
 * надписи — в CitySigns, зелень — в CityGreenery, площадки — в CityYards.
 */
public final class CityBuilder {
    /** Один ряд колонн территории: срезать всё лишнее, подсыпать под уровень, уложить покрытие. */
    public void terraformRow(Pen c, int z) {
        ServerLevel level = c.level;
        for (int x = X0; x <= X1; x++) {
            for (int y = -1; y >= -40; y--) {
                BlockPos p = c.pos(x, y, z);
                BlockState st = level.getBlockState(p);
                if (!st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced()) break;
                level.setBlock(p, y >= -3 ? DIRT : STONE, 2);
            }
            for (int y = 1; y <= 34; y++) {
                BlockPos p = c.pos(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, AIR, 2);
            }
            c.set(x, 0, z, surface(x, z));
        }
    }

    /** Фонари вдоль улиц и во дворах, монумент на площади. */
    public void decor(Pen c) {
        for (int x = -60; x <= 60; x += 8) {
            if (Math.abs(x) <= 12) continue;
            CityProps.lamp(c, x, -4);
            CityProps.lamp(c, x, 4);
        }
        for (int z = 16; z <= 52; z += 8) { CityProps.lamp(c, -4, z); CityProps.lamp(c, 4, z); }
        CityProps.lamp(c, -9, -9); CityProps.lamp(c, 9, -9); CityProps.lamp(c, -9, 9); CityProps.lamp(c, 9, 9);
        for (int[] p : new int[][] { {-32, 23}, {-14, 23}, {14, 23}, {32, 23}, {0, -6}, {-34, -5}, {35, -5}, {0, 22} }) {
            CityProps.lamp(c, p[0], p[1]);
        }

        // монумент
        c.fill(-2, 1, -2, 2, 1, 2, CityProps.s(Blocks.STONE_BRICKS));
        c.fill(-1, 2, -1, 1, 2, 1, CityProps.s(Blocks.POLISHED_ANDESITE));
        c.fill(0, 3, 0, 0, 13, 0, PILLAR);
        c.fill(1, 11, 0, 3, 12, 0, RED);
        c.set(0, 14, 0, CityProps.s(Blocks.GOLD_BLOCK));
    }

    /** Стенды «Доска почёта» и «Крокодил», лавочки, доминошные столы, дворовые площадки и зелень. */
    public void decorExtras(Pen c) {
        BlockState fence = CityProps.s(Blocks.OAK_FENCE);
        // Доска почёта: x −6..−3
        c.fill(-6, 1, 6, -6, 3, 6, fence);
        c.fill(-3, 1, 6, -3, 3, 6, fence);
        c.fill(-5, 1, 6, -4, 3, 6, CityProps.s(Blocks.OAK_PLANKS));
        // «Крокодил»: x 3..6
        c.fill(3, 1, 6, 3, 3, 6, fence);
        c.fill(6, 1, 6, 6, 3, 6, fence);
        c.fill(4, 1, 6, 5, 3, 6, RED);
        c.fill(4, 3, 6, 5, 3, 6, CityProps.s(Blocks.BLACK_CONCRETE));

        // две двойные лавочки у каждого подъезда — во дворе, спинкой к дому (2 блока каждая)
        for (HouseSite kh : khrushkas()) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = kh.x + sec * KH_PITCH;
                int z = kh.z + KH_DEPTH + 1;
                CityProps.placeDoubleBench(c, xs + 4, z, Direction.SOUTH);
                CityProps.placeDoubleBench(c, xs + 8, z, Direction.SOUTH);
            }
        }
        // доминошные столы во дворе и лавочки у школы и университета (двойные)
        c.set(-6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        c.set(6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        CityProps.placeDoubleBench(c, -28, -6, Direction.SOUTH);
        CityProps.placeDoubleBench(c, 26, -6, Direction.SOUTH);
        // дворовые площадки — лазалки, качели, песочницы, заросшие сорняками
        CityYards.yardPlaygrounds(c);
        // зелень — после площадок, чтобы не перекрывать снаряды
        CityGreenery.vegetation(c);
    }

    // -------------------------------------------------------- корпуса

    public void khrushFloor(Pen b, int k) { CityHouses.khrushFloor(b, k); }

    public void khrushRoof(Pen b) { CityHouses.khrushRoof(b); }

    public void khrushExtras(Pen b, int k) { CityHouses.khrushExtras(b, k); }

    public void instFloor(Pen b, Inst in, int f) { CityInstitutions.instFloor(b, in, f); }

    public void instRoof(Pen b, Inst in) { CityInstitutions.instRoof(b, in); }

    public void instExtras(Pen b, Inst in) { CityInstitutions.instExtras(b, in); }

    public void canteenInterior(Pen b) { CityInstitutions.canteenInterior(b); }

    // -------------------------------------------------------- вывески

    public void instBlockLabel(Pen cityPen, Inst in, BlockState letterCol) {
        CitySigns.instBlockLabel(cityPen, in, letterCol);
    }

    public void plazaBanner(Pen c) { CitySigns.plazaBanner(c); }

    public void entrancePillar(Pen cityPen, int worldX, int worldZ, int entranceIndex, BlockState post) {
        CitySigns.entrancePillar(cityPen, worldX, worldZ, entranceIndex, post);
    }
}
