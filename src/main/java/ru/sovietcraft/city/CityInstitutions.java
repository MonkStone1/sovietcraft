package ru.sovietcraft.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import ru.sovietcraft.city.CityGeometry.Inst;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Учреждения: школа, университет, отдел кадров и столовая — этажи, крыши и убранство. */
final class CityInstitutions {
    private CityInstitutions() { }

    static void instFloor(Pen b, Inst in, int f) {
        final int w = in.w, d = in.d, h = in.h, fy = f * h, cx = in.cx();
        final BlockState wall = in.wall.defaultBlockState();
        final int sx = cx - 4, zs = d - 4;

        b.fill(0, fy, 0, w - 1, fy, d - 1, SMOOTH_STONE);

        if (f >= 1) { // отверстие под лестницу и верхняя ступень марша с нижнего этажа
            for (int dx = 0; dx < 2; dx++) {
                b.fill(sx + dx, fy, zs - (h - 2), sx + dx, fy, zs - (h - 4), AIR);
                b.set(sx + dx, fy, zs - (h - 1), CityProps.stair(Direction.NORTH));
            }
        }

        b.fill(0, fy + 1, 0, w - 1, fy + h - 1, 0, wall);
        b.fill(0, fy + 1, d - 1, w - 1, fy + h - 1, d - 1, wall);
        b.fill(0, fy + 1, 0, 0, fy + h - 1, d - 1, wall);
        b.fill(w - 1, fy + 1, 0, w - 1, fy + h - 1, d - 1, wall);

        if (in.pillars) {
            for (int x = 2; x < w - 1; x += 4) b.fill(x, fy + 1, d - 1, x, fy + h - 1, d - 1, PILLAR);
        }
        // окна
        for (int x0 = 3; x0 + 2 < w - 1; x0 += 4) {
            boolean nearDoor = f == 0 && x0 + 2 >= cx - 2 && x0 <= cx + 2;
            if (!nearDoor) b.fill(x0, fy + 2, d - 1, x0 + 2, fy + 3, d - 1, GLASS);
            b.fill(x0, fy + 2, 0, x0 + 2, fy + 3, 0, GLASS);
        }
        for (int z0 = 3; z0 + 1 < d - 1; z0 += 4) {
            b.fill(0, fy + 2, z0, 0, fy + 3, z0 + 1, GLASS);
            b.fill(w - 1, fy + 2, z0, w - 1, fy + 3, z0 + 1, GLASS);
        }
        if (f == 0) b.fill(cx - 1, 1, d - 1, cx + 1, 3, d - 1, AIR);   // парадный вход

        if (in.wings) {
            int x1 = cx - 5, x2 = cx + 5, zm = d / 2;
            BlockState inner = WHITE;
            b.fill(x1, fy + 1, 1, x1, fy + h - 1, d - 2, inner);
            b.fill(x2, fy + 1, 1, x2, fy + h - 1, d - 2, inner);
            b.fill(1, fy + 1, zm, x1 - 1, fy + h - 1, zm, inner);
            b.fill(x2 + 1, fy + 1, zm, w - 2, fy + h - 1, zm, inner);
            int zA = zm / 2, zB = (zm + d - 1) / 2;
            for (int x : new int[] { x1, x2 }) {
                b.fill(x, fy + 1, zA, x, fy + 3, zA, AIR);
                b.fill(x, fy + 1, zB, x, fy + 3, zB, AIR);
            }
            classroom(b, fy, h, 1, x1 - 1, 1, zm - 1);
            classroom(b, fy, h, 1, x1 - 1, zm + 1, d - 2);
            classroom(b, fy, h, x2 + 1, w - 2, 1, zm - 1);
            classroom(b, fy, h, x2 + 1, w - 2, zm + 1, d - 2);

            // холл: фонари, дорожка
            b.set(cx - 2, fy + h - 1, d - 3, CityProps.hangingLantern());
            b.set(cx + 2, fy + h - 1, d - 3, CityProps.hangingLantern());
            b.set(cx, fy + h - 1, 6, CityProps.hangingLantern());
            if (f == 0) b.fill(cx - 1, 1, 6, cx + 1, 1, d - 2, CityProps.s(Blocks.RED_CARPET));
        } else {
            // открытый зал: стойка, стеллажи, фонари
            b.fill(cx - 4, fy + 1, 7, cx + 4, fy + 1, 7, CityProps.s(Blocks.OAK_PLANKS));
            b.fill(2, fy + 1, 1, w - 3, fy + 2, 1, CityProps.s(Blocks.BOOKSHELF));
            b.set(cx - 3, fy + h - 1, 4, CityProps.hangingLantern());
            b.set(cx + 3, fy + h - 1, 4, CityProps.hangingLantern());
            b.set(cx, fy + h - 1, 10, CityProps.hangingLantern());
            b.fill(cx - 1, fy + 1, 8, cx + 1, fy + 1, d - 2, CityProps.s(Blocks.RED_CARPET));
        }

        if (f < in.floors - 1) { // марш на следующий этаж
            for (int i = 0; i < h - 1; i++)
                for (int dx = 0; dx < 2; dx++)
                    b.set(sx + dx, fy + 1 + i, zs - i, CityProps.stair(Direction.NORTH));
        }
    }

    static void instRoof(Pen b, Inst in) {


        int top = in.floors * in.h, w = in.w, d = in.d, cx = in.cx();
        b.fill(0, top, 0, w - 1, top, d - 1, SLAB_ROOF);
        b.fill(0, top + 1, 0, w - 1, top + 1, 0, PARAPET);
        b.fill(0, top + 1, d - 1, w - 1, top + 1, d - 1, PARAPET);
        b.fill(0, top + 1, 0, 0, top + 1, d - 1, PARAPET);
        b.fill(w - 1, top + 1, 0, w - 1, top + 1, d - 1, PARAPET);
        if (in.tower) {
            b.fill(cx - 3, top + 1, d / 2 - 3, cx + 3, top + 5, d / 2 + 3, CityProps.s(Blocks.QUARTZ_BRICKS));
            b.fill(cx, top + 6, d / 2, cx, top + 11, d / 2, PILLAR);
            b.fill(cx + 1, top + 10, d / 2, cx + 3, top + 11, d / 2, RED);
        } else {
            b.fill(cx, top + 2, d / 2, cx, top + 7, d / 2, PILLAR);
            b.fill(cx + 1, top + 6, d / 2, cx + 3, top + 7, d / 2, RED);
        }
    }

    static void instExtras(Pen b, Inst in) {
        if (in == HR) {
            CityProps.hang(b, 1, 2, 6, Direction.EAST, "leader");
            CityProps.hang(b, 15, 2, 5, Direction.WEST, "poster_plan");
        } else if (in == SCHOOL) {
            CityProps.hang(b, 10, 2, 10, Direction.EAST, "bear");
            CityProps.hang(b, 18, 2, 10, Direction.WEST, "cosmonaut");
            CityProps.hang(b, 10, 2, 13, Direction.EAST, "poster_drink");
        } else if (in == UNIVERSITY) {
            CityProps.hang(b, 11, 2, 11, Direction.EAST, "cosmonaut");
            CityProps.hang(b, 19, 2, 11, Direction.WEST, "bear");
            CityProps.hang(b, 11, 2, 14, Direction.EAST, "poster_light");
        } else if (in == CANTEEN) {
            CityProps.hang(b, 1, 2, 5, Direction.EAST, "poster_drink");
        }
    }

    static void canteenInterior(Pen b) {
        b.fill(1, 1, 1, 8, 4, 8, AIR);
        b.fill(2, 1, 2, 7, 1, 2, CityProps.s(Blocks.OAK_PLANKS));           // стойка
        b.fill(1, 1, 1, 1, 2, 1, CityProps.s(Blocks.BOOKSHELF));             // полки за стойкой
        b.fill(8, 1, 1, 8, 2, 1, CityProps.s(Blocks.BOOKSHELF));
        CityProps.placeSodaMachine(b, 8, 1, 3, Direction.WEST);
        for (int tx : new int[] { 3, 6 }) {
            b.set(tx, 1, 6, CityProps.s(Blocks.OAK_FENCE));
            b.set(tx, 2, 6, CityProps.s(Blocks.OAK_PRESSURE_PLATE));
            b.set(tx - 1, 1, 6, CityProps.oakStair(Direction.WEST));
            b.set(tx + 1, 1, 6, CityProps.oakStair(Direction.EAST));
        }
        b.set(4, 4, 4, CityProps.hangingLantern());
        b.set(4, 4, 7, CityProps.hangingLantern());
    }

    static void classroom(Pen b, int fy, int h, int xa, int xb, int za, int zb) {
        int mx = (xa + xb) / 2, mz = (za + zb) / 2;
        b.set(mx, fy + h - 1, mz, CityProps.hangingLantern());
        b.set(mx, fy + 1, za, CityProps.s(Blocks.LECTERN));
        for (int z = za + 2; z <= zb - 1; z += 2)
            for (int x = xa + 1; x <= xb - 1; x += 2)
                b.set(x, fy + 1, z, DESK);
    }
}
