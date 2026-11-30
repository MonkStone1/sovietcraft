package ru.sovietcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import ru.sovietcraft.blocks.BenchBlock;
import ru.sovietcraft.blocks.MailboxBlock;
import ru.sovietcraft.blocks.RadioBlock;
import ru.sovietcraft.blocks.SodaBlock;

/**
 * Геометрия города. Все координаты локальные: (0,0,0) — центр площади на уровне тротуара.
 * Построение детерминировано, поэтому прерванную стройку можно продолжить с сохранённого шага.
 */
final class CityBuild {
    // граница выравниваемой территории
    static final int X0 = -60, X1 = 60, Z0 = -36, Z1 = 56;

    // хрущёвки: 3 подъезда по 13 блоков, 5 этажей по 4 блока, глубина 12; углы (x, z)
    static final int[][] KHRUSH = { {-52, 8}, {13, 8}, {-52, 36}, {13, 36} };
    static final int KH_SECTIONS = 3, KH_PITCH = 13, KH_DEPTH = 12, KH_FLOORS = 5, KH_H = 4;
    static final int KH_LEN = KH_SECTIONS * KH_PITCH + 1;

    /** Общественное здание: школа, университет, отдел кадров. Фасад — на стороне z = d-1. */
    static final class Inst {
        final String id, label;
        final int bx, bz, w, d, floors, h;
        final Block wall;
        final boolean wings, pillars, tower;

        Inst(String id, String label, int bx, int bz, int w, int d, int floors, int h,
             Block wall, boolean wings, boolean pillars, boolean tower) {
            this.id = id; this.label = label; this.bx = bx; this.bz = bz; this.w = w; this.d = d;
            this.floors = floors; this.h = h; this.wall = wall;
            this.wings = wings; this.pillars = pillars; this.tower = tower;
        }
        int cx() { return w / 2; }
    }

    static final Inst SCHOOL = new Inst("school", "ШКОЛА №1", -48, -28, 29, 21, 2, 5,
        Blocks.SMOOTH_SANDSTONE, true, false, false);
    static final Inst UNIVERSITY = new Inst("university", "УНИВЕРСИТЕТ", 20, -30, 31, 23, 3, 5,
        Blocks.WHITE_CONCRETE, true, true, true);
    static final Inst HR = new Inst("hr", "ОТДЕЛ КАДРОВ", -8, -24, 17, 13, 1, 5,
        Blocks.BRICKS, false, false, false);
    /** Цех: приёмка изделий и рацпредложения. Стоит в центре, между хрущёвками и площадью. */
    static final Inst SHOP = new Inst("shop", "ЦЕХ", -12, 20, 10, 13, 1, 5,
        Blocks.STONE_BRICKS, false, false, false);
    static final Inst[] INSTITUTIONS = { SCHOOL, UNIVERSITY, HR, SHOP };
    /** Столовая: x −19..−10, z −20..−11 — между школой (x ≤ −20) и отделом кадров (x ≥ −8), лицом к площади. */
    static final Inst CANTEEN = new Inst("canteen", "СТОЛОВАЯ", -19, -20, 10, 10, 1, 5,
        Blocks.SMOOTH_SANDSTONE, false, false, false);

    // ---- палитра ----
    private static BlockState s(Block b) { return b.defaultBlockState(); }
    private static final BlockState AIR = s(Blocks.AIR);
    private static final BlockState GLASS = s(Blocks.GLASS);
    private static final BlockState SMOOTH_STONE = s(Blocks.SMOOTH_STONE);
    private static final BlockState GRASS = s(Blocks.GRASS_BLOCK);
    private static final BlockState DIRT = s(Blocks.DIRT);
    private static final BlockState STONE = s(Blocks.STONE);
    private static final BlockState ROAD = s(Blocks.BLACK_CONCRETE);
    private static final BlockState LINE = s(Blocks.WHITE_CONCRETE);
    private static final BlockState SLAB_ROOF = s(Blocks.GRAY_CONCRETE);
    private static final BlockState PARAPET = s(Blocks.SMOOTH_STONE_SLAB);
    private static final BlockState WHITE = s(Blocks.WHITE_CONCRETE);
    private static final BlockState PANEL = s(Blocks.LIGHT_GRAY_CONCRETE);
    private static final BlockState PILLAR = s(Blocks.QUARTZ_PILLAR);
    private static final BlockState RED = s(Blocks.RED_CONCRETE);
    private static final BlockState DESK = s(Blocks.SPRUCE_SLAB);

    private static BlockState stair(Direction facing) {
        return s(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    private static BlockState hangingLantern() {
        return s(Blocks.LANTERN).setValue(BlockStateProperties.HANGING, true);
    }

    private static void bed(Pen p, int x, int y, int zFoot, Direction facing) {
        BlockState foot = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.FOOT);
        BlockState head = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.HEAD);
        p.set(x, y, zFoot, foot);
        p.set(x, y, zFoot + facing.getStepZ(), head);
    }

    // ------------------------------------------------------------ земля

    private static BlockState surface(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        if (ax <= 10 && az <= 10) return ((x + z) & 1) == 0 ? s(Blocks.POLISHED_ANDESITE) : s(Blocks.STONE_BRICKS);
        if (az <= 2) return (z == 0 && Math.floorMod(x, 4) == 0) ? LINE : ROAD;          // главная улица
        if (ax <= 2 && z >= -14) return (x == 0 && Math.floorMod(z, 4) == 0) ? LINE : ROAD; // проспект до вокзала
        if (z >= 6 && z <= 7 && ax <= 54) return ROAD;                                    // подъезды к хрущёвкам
        if (z >= 34 && z <= 35 && ax <= 54) return ROAD;                                  // южные подъезды
        if (x >= -35 && x <= -33 && z >= -8 && z <= -2) return ROAD;                      // школа
        if (x >= 33 && x <= 35 && z >= -8 && z <= -2) return ROAD;                        // университет
        if (z >= 34 && z <= 56 && ax <= 10) return SMOOTH_STONE;                          // привокзальная площадь
        if (ax <= 4 && z > 10) return SMOOTH_STONE;                                       // тротуары
        return GRASS;
    }

    /** Один ряд колонн территории: срезать всё лишнее, подсыпать под уровень, уложить покрытие. */
    static void terraformRow(Pen c, int z) {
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

    private static void lamp(Pen c, int x, int z) {
        c.fill(x, 1, z, x, 3, z, s(Blocks.ANDESITE_WALL));
        c.set(x, 4, z, s(Blocks.LANTERN));
    }

    /** Фонари вдоль улиц и во дворах, монумент на площади. */
    static void decor(Pen c) {
        for (int x = -60; x <= 60; x += 8) {
            if (Math.abs(x) <= 12) continue;
            lamp(c, x, -4);
            lamp(c, x, 4);
        }
        for (int z = 16; z <= 52; z += 8) { lamp(c, -4, z); lamp(c, 4, z); }
        lamp(c, -9, -9); lamp(c, 9, -9); lamp(c, -9, 9); lamp(c, 9, 9);
        for (int[] p : new int[][] { {-32, 23}, {-14, 23}, {14, 23}, {32, 23}, {0, -6}, {-34, -5}, {35, -5}, {0, 22} }) {
            lamp(c, p[0], p[1]);
        }

        // монумент
        c.fill(-2, 1, -2, 2, 1, 2, s(Blocks.STONE_BRICKS));
        c.fill(-1, 2, -1, 1, 2, 1, s(Blocks.POLISHED_ANDESITE));
        c.fill(0, 3, 0, 0, 13, 0, PILLAR);
        c.fill(1, 11, 0, 3, 12, 0, RED);
        c.set(0, 14, 0, s(Blocks.GOLD_BLOCK));
    }

    // -------------------------------------------------------- хрущёвка

    static void khrushFloor(Pen b, int k) {
        final int L = KH_LEN, fy = KH_H * k, zb = KH_DEPTH - 1;

        b.fill(0, fy, 0, L - 1, fy, zb, SMOOTH_STONE);

        // отверстия под лестницы и верхняя ступень марша с нижнего этажа
        if (k >= 1) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = sec * KH_PITCH;
                b.fill(xs + 6, fy, 6, xs + 7, fy, 8, AIR);
                b.set(xs + 7, fy, 6, stair(Direction.NORTH));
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
                b.set(xs + 6, fy + 1, 6, stair(Direction.SOUTH));
                b.set(xs + 6, fy + 2, 7, stair(Direction.SOUTH));
                b.fill(xs + 6, fy + 2, 8, xs + 7, fy + 2, 8, s(Blocks.STONE_BRICKS));
                b.set(xs + 7, fy + 3, 7, stair(Direction.NORTH));
            }
            // кровати: по одной в передней комнате и в дальней, в обеих квартирах подъезда
            for (int bedX : new int[] { xs + 1, xs + 12 }) {
                bed(b, bedX, fy + 1, 2, Direction.NORTH);
                bed(b, bedX, fy + 1, 9, Direction.SOUTH);
            }
            // свет: потолочные фонари
            for (int[] l : new int[][] { {xs + 6, 2}, {xs + 6, 9}, {xs + 2, 2}, {xs + 2, 8}, {xs + 10, 2}, {xs + 10, 8} }) {
                b.set(l[0], fy + 3, l[1], hangingLantern());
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

    // ------------------------------------------------ школа, университет, кадры

    private static void classroom(Pen b, int fy, int h, int xa, int xb, int za, int zb) {
        int mx = (xa + xb) / 2, mz = (za + zb) / 2;
        b.set(mx, fy + h - 1, mz, hangingLantern());
        b.set(mx, fy + 1, za, s(Blocks.LECTERN));
        for (int z = za + 2; z <= zb - 1; z += 2)
            for (int x = xa + 1; x <= xb - 1; x += 2)
                b.set(x, fy + 1, z, DESK);
    }

    static void instFloor(Pen b, Inst in, int f) {
        final int w = in.w, d = in.d, h = in.h, fy = f * h, cx = in.cx();
        final BlockState wall = in.wall.defaultBlockState();
        final int sx = cx - 4, zs = d - 4;

        b.fill(0, fy, 0, w - 1, fy, d - 1, SMOOTH_STONE);

        if (f >= 1) { // отверстие под лестницу и верхняя ступень марша с нижнего этажа
            for (int dx = 0; dx < 2; dx++) {
                b.fill(sx + dx, fy, zs - (h - 2), sx + dx, fy, zs - (h - 4), AIR);
                b.set(sx + dx, fy, zs - (h - 1), stair(Direction.NORTH));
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
            b.set(cx - 2, fy + h - 1, d - 3, hangingLantern());
            b.set(cx + 2, fy + h - 1, d - 3, hangingLantern());
            b.set(cx, fy + h - 1, 6, hangingLantern());
            if (f == 0) b.fill(cx - 1, 1, 6, cx + 1, 1, d - 2, s(Blocks.RED_CARPET));
        } else {
            // открытый зал: стойка, стеллажи, фонари
            b.fill(cx - 4, fy + 1, 7, cx + 4, fy + 1, 7, s(Blocks.OAK_PLANKS));
            b.fill(2, fy + 1, 1, w - 3, fy + 2, 1, s(Blocks.BOOKSHELF));
            b.set(cx - 3, fy + h - 1, 4, hangingLantern());
            b.set(cx + 3, fy + h - 1, 4, hangingLantern());
            b.set(cx, fy + h - 1, 10, hangingLantern());
            b.fill(cx - 1, fy + 1, 8, cx + 1, fy + 1, d - 2, s(Blocks.RED_CARPET));
        }

        if (f < in.floors - 1) { // марш на следующий этаж
            for (int i = 0; i < h - 1; i++)
                for (int dx = 0; dx < 2; dx++)
                    b.set(sx + dx, fy + 1 + i, zs - i, stair(Direction.NORTH));
        }
    }

    // ------------------------------------------------- городская жизнь (радио, ящики, картины, столовая)

    private static BlockState oakStair(Direction facing) {
        return s(Blocks.OAK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    private static BlockState radio(Direction facing) {
        return ModBlocks.RADIO.defaultBlockState().setValue(RadioBlock.FACING, facing).setValue(RadioBlock.LIT, true);
    }

    private static BlockState facing(Block block, Direction d) {
        return block.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, d);
    }

    /** Повесить картину; если не влезает или стена занята — молча пропустить. */
    private static void hang(Pen b, int x, int y, int z, Direction facing, String name) {
        Posters.hang(b.level, b.pos(x, y, z), facing, name);
    }

    /** Радио, ковёр, натюрморт в каждой квартире; ящики и «Болтун» в подъездах первого этажа. */
    static void khrushExtras(Pen b, int k) {
        final int fy = KH_H * k;
        for (int sec = 0; sec < KH_SECTIONS; sec++) {
            int xs = sec * KH_PITCH;
            b.set(xs + 4, fy + 2, 2, radio(Direction.WEST));    // квартира A: стена лестничной клетки x = xs+5
            b.set(xs + 9, fy + 2, 2, radio(Direction.EAST));    // квартира B: стена x = xs+8
            hang(b, xs + 4, fy + 2, 7, Direction.WEST, "carpet");
            hang(b, xs + 9, fy + 2, 7, Direction.EAST, "carpet");
            hang(b, xs + 3, fy + 2, 5, Direction.SOUTH, "still_life");   // на перегородке: окна мешали бы на задней стене
            hang(b, xs + 9, fy + 2, 5, Direction.SOUTH, "still_life");
            if (k == 0) {
                b.set(xs + 6, 1, 2, facing(ModBlocks.MAILBOX, Direction.EAST));   // ящики подъезда у стены
                hang(b, xs + 6, 2, 2, Direction.EAST, "poster_boltun");
            }
        }
    }

    /** Портреты, плакаты и картины в общественных зданиях. */
    static void instExtras(Pen b, Inst in) {
        if (in == HR) {
            hang(b, 1, 2, 6, Direction.EAST, "leader");
            hang(b, 15, 2, 5, Direction.WEST, "poster_plan");
        } else if (in == SCHOOL) {
            hang(b, 10, 2, 10, Direction.EAST, "bear");
            hang(b, 18, 2, 10, Direction.WEST, "cosmonaut");
            hang(b, 10, 2, 13, Direction.EAST, "poster_drink");
        } else if (in == UNIVERSITY) {
            hang(b, 11, 2, 11, Direction.EAST, "cosmonaut");
            hang(b, 19, 2, 11, Direction.WEST, "bear");
            hang(b, 11, 2, 14, Direction.EAST, "poster_light");
        } else if (in == CANTEEN) {
            hang(b, 1, 2, 5, Direction.EAST, "poster_drink");
        }
    }

    /** Обстановка столовой: стойка, 2 стола, 4 стула, автомат газировки. */
    static void canteenInterior(Pen b) {
        b.fill(1, 1, 1, 8, 4, 8, AIR);
        b.fill(2, 1, 2, 7, 1, 2, s(Blocks.OAK_PLANKS));           // стойка
        b.fill(1, 1, 1, 1, 2, 1, s(Blocks.BOOKSHELF));             // полки за стойкой
        b.fill(8, 1, 1, 8, 2, 1, s(Blocks.BOOKSHELF));
        b.set(8, 1, 3, facing(ModBlocks.SODA_MACHINE, Direction.WEST));
        for (int tx : new int[] { 3, 6 }) {
            b.set(tx, 1, 6, s(Blocks.OAK_FENCE));
            b.set(tx, 2, 6, s(Blocks.OAK_PRESSURE_PLATE));
            b.set(tx - 1, 1, 6, oakStair(Direction.WEST));
            b.set(tx + 1, 1, 6, oakStair(Direction.EAST));
        }
        b.set(4, 4, 4, hangingLantern());
        b.set(4, 4, 7, hangingLantern());
    }

    /** Стенды «Доска почёта» и «Крокодил» на площади, лавочки, доминошные столы. */
    static void decorExtras(Pen c) {
        BlockState fence = s(Blocks.OAK_FENCE);
        // Доска почёта: x −6..−3
        c.fill(-6, 1, 6, -6, 3, 6, fence);
        c.fill(-3, 1, 6, -3, 3, 6, fence);
        c.fill(-5, 1, 6, -4, 3, 6, s(Blocks.OAK_PLANKS));
        // «Крокодил»: x 3..6
        c.fill(3, 1, 6, 3, 3, 6, fence);
        c.fill(6, 1, 6, 6, 3, 6, fence);
        c.fill(4, 1, 6, 5, 3, 6, RED);
        c.fill(4, 3, 6, 5, 3, 6, s(Blocks.BLACK_CONCRETE));

        // две лавочки у каждого подъезда — во дворе, спинкой к дому
        for (int[] kh : KHRUSH) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = kh[0] + sec * KH_PITCH;
                int z = kh[1] + KH_DEPTH + 1;
                c.set(xs + 5, 1, z, facing(ModBlocks.BENCH, Direction.SOUTH));
                c.set(xs + 8, 1, z, facing(ModBlocks.BENCH, Direction.SOUTH));
            }
        }
        // доминошные столы во дворе и лавочки у школы и университета
        c.set(-6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        c.set(6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        c.set(-27, 1, -6, facing(ModBlocks.BENCH, Direction.SOUTH));
        c.set(27, 1, -6, facing(ModBlocks.BENCH, Direction.SOUTH));
    }

    static void instRoof(Pen b, Inst in) {
        int top = in.floors * in.h, w = in.w, d = in.d, cx = in.cx();
        b.fill(0, top, 0, w - 1, top, d - 1, SLAB_ROOF);
        b.fill(0, top + 1, 0, w - 1, top + 1, 0, PARAPET);
        b.fill(0, top + 1, d - 1, w - 1, top + 1, d - 1, PARAPET);
        b.fill(0, top + 1, 0, 0, top + 1, d - 1, PARAPET);
        b.fill(w - 1, top + 1, 0, w - 1, top + 1, d - 1, PARAPET);
        if (in.tower) {
            b.fill(cx - 3, top + 1, d / 2 - 3, cx + 3, top + 5, d / 2 + 3, s(Blocks.QUARTZ_BRICKS));
            b.fill(cx, top + 6, d / 2, cx, top + 11, d / 2, PILLAR);
            b.fill(cx + 1, top + 10, d / 2, cx + 3, top + 11, d / 2, RED);
        } else {
            b.fill(cx, top + 2, d / 2, cx, top + 7, d / 2, PILLAR);
            b.fill(cx + 1, top + 6, d / 2, cx + 3, top + 7, d / 2, RED);
        }
    }
}
