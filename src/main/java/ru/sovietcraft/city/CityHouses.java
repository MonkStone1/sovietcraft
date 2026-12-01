package ru.sovietcraft.city;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

import ru.sovietcraft.ModBlocks;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
/** Хрущёвки: этажи, крыша и обстановка квартир. */
final class CityHouses {
    private CityHouses() { }

    static void khrushFloor(Pen b, int k) {
        final int L = KH_LEN, fy = KH_H * k, zb = KH_DEPTH - 1;

        b.fill(0, fy, 0, L - 1, fy, zb, SMOOTH_STONE);

        // отверстия под лестницы и верхняя ступень марша с нижнего этажа
        if (k >= 1) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = sec * KH_PITCH;
                b.fill(xs + 6, fy, 6, xs + 7, fy, 8, AIR);
                b.set(xs + 7, fy, 6, CityProps.stair(Direction.NORTH));
            }
        }

        // наружные стены и стены между подъездами
        b.fill(0, fy + 1, 0, L - 1, fy + 3, 0, PANEL);
        b.fill(0, fy + 1, zb, L - 1, fy + 3, zb, PANEL);
        for (int sec = 0; sec <= KH_SECTIONS; sec++) {
            int x = sec * KH_PITCH;
            b.fill(x, fy + 1, 0, x, fy + 3, zb, PANEL);
        }

        for (int sec = 0; sec < KH_SECTIONS; sec++) {
            int xs = sec * KH_PITCH;
            // стены лестничной клетки и перегородки комнат
            b.fill(xs + 5, fy + 1, 1, xs + 5, fy + 3, 10, WHITE);
            b.fill(xs + 8, fy + 1, 1, xs + 8, fy + 3, 10, WHITE);
            b.fill(xs + 1, fy + 1, 4, xs + 4, fy + 3, 4, WHITE);
            b.fill(xs + 9, fy + 1, 4, xs + 12, fy + 3, 4, WHITE);
            // двери в квартиры и проёмы между комнатами
            b.fill(xs + 5, fy + 1, 5, xs + 5, fy + 2, 5, AIR);
            b.fill(xs + 8, fy + 1, 5, xs + 8, fy + 2, 5, AIR);
            b.fill(xs + 2, fy + 1, 4, xs + 2, fy + 2, 4, AIR);
            b.fill(xs + 11, fy + 1, 4, xs + 11, fy + 2, 4, AIR);
            // окна
            b.fill(xs + 2, fy + 2, 0, xs + 3, fy + 3, 0, GLASS);
            b.fill(xs + 10, fy + 2, 0, xs + 11, fy + 3, 0, GLASS);
            b.fill(xs + 2, fy + 2, zb, xs + 3, fy + 3, zb, GLASS);
            b.fill(xs + 10, fy + 2, zb, xs + 11, fy + 3, zb, GLASS);
            b.fill(xs + 6, fy + 2, zb, xs + 7, fy + 3, zb, GLASS);
            // вход в подъезд
            if (k == 0) {
                b.fill(xs + 6, 1, 0, xs + 7, 2, 0, AIR);
                b.fill(xs + 5, 3, -2, xs + 8, 3, -1, PARAPET);   // козырёк
            }
            // лестничный марш на следующий этаж (верхняя ступень ставится этажом выше)
            if (k < KH_FLOORS - 1) {
                b.set(xs + 6, fy + 1, 6, CityProps.stair(Direction.SOUTH));
                b.set(xs + 6, fy + 2, 7, CityProps.stair(Direction.SOUTH));
                b.fill(xs + 6, fy + 2, 8, xs + 7, fy + 2, 8, CityProps.s(Blocks.STONE_BRICKS));
                b.set(xs + 7, fy + 3, 7, CityProps.stair(Direction.NORTH));
            }
            // кровати: по одной в передней комнате и в дальней, в обеих квартирах подъезда
            for (int bedX : new int[] { xs + 1, xs + 12 }) {
                CityProps.bed(b, bedX, fy + 1, 2, Direction.NORTH);
                CityProps.bed(b, bedX, fy + 1, 9, Direction.SOUTH);
            }
            // свет: потолочные фонари
            for (int[] l : new int[][] { {xs + 6, 2}, {xs + 6, 9}, {xs + 2, 2}, {xs + 2, 8}, {xs + 10, 2}, {xs + 10, 8} }) {
                b.set(l[0], fy + 3, l[1], CityProps.hangingLantern());
            }
        }
    }

    static void khrushRoof(Pen b) {
        int top = KH_H * KH_FLOORS, L = KH_LEN, zb = KH_DEPTH - 1;
        b.fill(0, top, 0, L - 1, top, zb, SLAB_ROOF);
        b.fill(0, top + 1, 0, L - 1, top + 1, 0, PARAPET);
        b.fill(0, top + 1, zb, L - 1, top + 1, zb, PARAPET);
        b.fill(0, top + 1, 0, 0, top + 1, zb, PARAPET);
        b.fill(L - 1, top + 1, 0, L - 1, top + 1, zb, PARAPET);
    }

    static void khrushExtras(Pen b, int k) {
        final int fy = KH_H * k;
        for (int sec = 0; sec < KH_SECTIONS; sec++) {
            int xs = sec * KH_PITCH;
            b.set(xs + 4, fy + 2, 2, CityProps.radio(Direction.WEST));    // квартира A: стена лестничной клетки x = xs+5
            b.set(xs + 9, fy + 2, 2, CityProps.radio(Direction.EAST));    // квартира B: стена x = xs+8
            CityProps.hang(b, xs + 4, fy + 2, 7, Direction.WEST, "carpet");
            CityProps.hang(b, xs + 9, fy + 2, 7, Direction.EAST, "carpet");
            CityProps.hang(b, xs + 3, fy + 2, 5, Direction.SOUTH, "still_life");   // на перегородке: окна мешали бы на задней стене
            CityProps.hang(b, xs + 9, fy + 2, 5, Direction.SOUTH, "still_life");
            if (k == 0) {
                b.set(xs + 6, 1, 2, CityProps.facing(ModBlocks.MAILBOX, Direction.EAST));   // ящики подъезда у стены
                CityProps.hang(b, xs + 6, 2, 2, Direction.EAST, "poster_boltun");
            }
        }
    }
}
