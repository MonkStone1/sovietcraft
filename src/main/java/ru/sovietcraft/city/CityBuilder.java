package ru.sovietcraft.city;

import ru.sovietcraft.blocks.BenchBlock;
import ru.sovietcraft.blocks.RadioBlock;
import ru.sovietcraft.blocks.SodaBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import ru.sovietcraft.ModBlocks;
import ru.sovietcraft.Posters;
import ru.sovietcraft.city.CityGeometry.HouseSite;
import ru.sovietcraft.city.CityGeometry.Inst;

import static ru.sovietcraft.city.CityGeometry.*;

/**
 * Строит корпуса, внутреннее убранство и дворовые объекты по локальным координатам через Pen.
 * Геометрические данные и пиксельный шрифт находятся в отдельных классах домена города.
 */
public final class CityBuilder {
    private BlockState s(Block block) { return block.defaultBlockState(); }

    private BlockState stair(Direction facing) {
        return s(Blocks.STONE_BRICK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    private BlockState hangingLantern() {
        return s(Blocks.LANTERN).setValue(BlockStateProperties.HANGING, true);
    }

    private void bed(Pen p, int x, int y, int zFoot, Direction facing) {
        BlockState foot = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.FOOT);
        BlockState head = s(Blocks.RED_BED).setValue(BedBlock.FACING, facing).setValue(BedBlock.PART, BedPart.HEAD);
        p.set(x, y, zFoot, foot);
        p.set(x, y, zFoot + facing.getStepZ(), head);
    }

    // ------------------------------------------------------------ земля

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

    private void lamp(Pen c, int x, int z) {
        c.fill(x, 1, z, x, 3, z, s(Blocks.ANDESITE_WALL));
        c.set(x, 4, z, s(Blocks.LANTERN));
    }

    /** Фонари вдоль улиц и во дворах, монумент на площади. */
    public void decor(Pen c) {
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

    public void khrushFloor(Pen b, int k) {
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

    public void khrushRoof(Pen b) {
        int top = KH_H * KH_FLOORS, L = KH_LEN, zb = KH_DEPTH - 1;
        b.fill(0, top, 0, L - 1, top, zb, SLAB_ROOF);
        b.fill(0, top + 1, 0, L - 1, top + 1, 0, PARAPET);
        b.fill(0, top + 1, zb, L - 1, top + 1, zb, PARAPET);
        b.fill(0, top + 1, 0, 0, top + 1, zb, PARAPET);
        b.fill(L - 1, top + 1, 0, L - 1, top + 1, zb, PARAPET);
    }

    // ------------------------------------------------ школа, университет, кадры

    private void classroom(Pen b, int fy, int h, int xa, int xb, int za, int zb) {
        int mx = (xa + xb) / 2, mz = (za + zb) / 2;
        b.set(mx, fy + h - 1, mz, hangingLantern());
        b.set(mx, fy + 1, za, s(Blocks.LECTERN));
        for (int z = za + 2; z <= zb - 1; z += 2)
            for (int x = xa + 1; x <= xb - 1; x += 2)
                b.set(x, fy + 1, z, DESK);
    }

    public void instFloor(Pen b, Inst in, int f) {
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

    private BlockState oakStair(Direction facing) {
        return s(Blocks.OAK_STAIRS).setValue(StairBlock.FACING, facing);
    }

    private static BlockState radio(Direction facing) {
        return ModBlocks.RADIO.defaultBlockState().setValue(RadioBlock.FACING, facing).setValue(RadioBlock.LIT, true);
    }

    private static BlockState facing(Block block, Direction d) {
        return block.defaultBlockState().setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, d);
    }

    /** Поставить двойную лавочку (2 блока как кровать): LEFT + RIGHT */
    private void placeDoubleBench(Pen c, int x, int z, Direction facing) {
        BlockState left = ModBlocks.BENCH.defaultBlockState().setValue(BenchBlock.FACING, facing).setValue(BenchBlock.PART, BenchBlock.BenchPart.LEFT);
        Direction toRight = BenchBlock.getNeighbourDirection(left);
        BlockPos leftPos = c.pos(x, 1, z);
        BlockPos rightPos = leftPos.relative(toRight);
        c.level.setBlock(leftPos, left, 2);
        BlockState right = left.setValue(BenchBlock.PART, BenchBlock.BenchPart.RIGHT);
        c.level.setBlock(rightPos, right, 2);
    }

    /** Поставить двойной автомат газировки (2 блока высотой как дверь) */
    private void placeSodaMachine(Pen b, int x, int y, int z, Direction facing) {
        BlockState lower = ModBlocks.SODA_MACHINE.defaultBlockState().setValue(SodaBlock.FACING, facing).setValue(SodaBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(SodaBlock.HALF, DoubleBlockHalf.UPPER);
        b.set(x, y, z, lower);
        b.level.setBlock(b.pos(x, y + 1, z), upper, 2);
    }

    /** Повесить картину; если не влезает или стена занята — молча пропустить. */
    private void hang(Pen b, int x, int y, int z, Direction facing, String name) {
        Posters.hang(b.level, b.pos(x, y, z), facing, name);
    }

    /** Радио, ковёр, натюрморт в каждой квартире; ящики и «Болтун» в подъездах первого этажа. */
    public void khrushExtras(Pen b, int k) {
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
    public void instExtras(Pen b, Inst in) {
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
    public void canteenInterior(Pen b) {
        b.fill(1, 1, 1, 8, 4, 8, AIR);
        b.fill(2, 1, 2, 7, 1, 2, s(Blocks.OAK_PLANKS));           // стойка
        b.fill(1, 1, 1, 1, 2, 1, s(Blocks.BOOKSHELF));             // полки за стойкой
        b.fill(8, 1, 1, 8, 2, 1, s(Blocks.BOOKSHELF));
        placeSodaMachine(b, 8, 1, 3, Direction.WEST);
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
    public void decorExtras(Pen c) {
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

        // две двойные лавочки у каждого подъезда — во дворе, спинкой к дому (2 блока каждая)
        for (HouseSite kh : khrushkas()) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = kh.x + sec * KH_PITCH;
                int z = kh.z + KH_DEPTH + 1;
                placeDoubleBench(c, xs + 4, z, Direction.SOUTH);
                placeDoubleBench(c, xs + 8, z, Direction.SOUTH);
            }
        }
        // доминошные столы во дворе и лавочки у школы и университета (двойные)
        c.set(-6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        c.set(6, 1, 16, ModBlocks.DOMINO_TABLE.defaultBlockState());
        placeDoubleBench(c, -28, -6, Direction.SOUTH);
        placeDoubleBench(c, 26, -6, Direction.SOUTH);
        // дворовые площадки — лазалки, качели, песочницы, заросшие сорняками
        yardPlaygrounds(c);
        // зелень — после площадок, чтобы не перекрывать снаряды
        cityGreenery(c);
    }


    // ---------------------------------------------------- зелень и дворы

    /** Заполнение всех газонов деревьями, кустами и сорняками. Вызывается из decor(). */
    private void cityGreenery(Pen c) {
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

    private void tryPlantTree(Pen c, int x, int z) {
        if (surface(x, z) != GRASS) return;
        if (isNearBuilding(x, z)) return;
        if (c.level.getBlockState(c.pos(x, 1, z)).isAir()) oakTree(c, x, z);
    }

    private void oakTree(Pen c, int x, int z) {
        if (isNearBuilding(x, z) || isNearPlayground(x, z)) return;
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int h = 5;
        for (int y = 1; y <= h; y++) c.set(x, y, z, s(Blocks.OAK_LOG));
        // крона
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = h - 1; dy <= h + 1; dy++) {
            if (dx == 0 && dz == 0 && dy <= h) continue;
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2) continue;
            BlockPos p = c.pos(x + dx, dy, z + dz);
            if (c.level.getBlockState(p).isAir()) c.set(x + dx, dy, z + dz, s(Blocks.OAK_LEAVES));
        }
        c.set(x, h + 1, z, s(Blocks.OAK_LEAVES));
    }

    private void birchTree(Pen c, int x, int z) {
        if (isNearBuilding(x, z) || isNearPlayground(x, z)) return;
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int h = 5;
        for (int y = 1; y <= h; y++) c.set(x, y, z, s(Blocks.BIRCH_LOG));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = h - 1; dy <= h + 1; dy++) {
            if (dx == 0 && dz == 0 && dy <= h) continue;
            BlockPos p = c.pos(x + dx, dy, z + dz);
            if (c.level.getBlockState(p).isAir()) c.set(x + dx, dy, z + dz, s(Blocks.BIRCH_LEAVES));
        }
        c.set(x, h + 2, z, s(Blocks.BIRCH_LEAVES));
    }

    private void bush(Pen c, int x, int z) {
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        // 1-2 блока листвы как куст
        c.set(x, 1, z, OAK_LEAVES_B);
        int h = (x * 17 + z * 31) & 1;
        if (h == 0 && c.level.getBlockState(c.pos(x + 1, 1, z)).isAir()) c.set(x + 1, 1, z, OAK_LEAVES_B);
        if (h == 1 && c.level.getBlockState(c.pos(x, 1, z + 1)).isAir()) c.set(x, 1, z + 1, OAK_LEAVES_B);
    }

    private void weed(Pen c, int x, int z, int rnd) {
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        int v = rnd % 12;
        if (v < 6) c.set(x, 1, z, s(Blocks.SHORT_GRASS));
        else if (v < 8) c.set(x, 1, z, s(Blocks.FERN));
        else if (v == 8) c.set(x, 1, z, s(Blocks.POPPY));
        else if (v == 9) c.set(x, 1, z, s(Blocks.DANDELION));
        else if (v == 10) c.set(x, 1, z, s(Blocks.OXEYE_DAISY));
        else {
            c.set(x, 1, z, s(Blocks.DEAD_BUSH));
            // иногда рядом ещё кустик сухой травы
            if ((rnd & 1) == 0 && c.level.getBlockState(c.pos(x + 1, 1, z)).isAir()) c.set(x + 1, 1, z, s(Blocks.SHORT_GRASS));
        }
    }

    /** Заросший сорняками участок вокруг точки. */
    private void weedPatch(Pen c, int ox, int oz, int rx, int rz) {
        for (int dx = -rx; dx <= rx; dx++) for (int dz = -rz; dz <= rz; dz++) {
            int x = ox + dx, z = oz + dz;
            if (surface(x, z) != GRASS) continue;
            int h = (x * 374761393 ^ z * 668265263) & 0x7fffffff;
            if ((h % 4) == 0 && c.level.getBlockState(c.pos(x, 1, z)).isAir()) {
                int v = (h >> 8) % 10;
                if (v < 4) c.set(x, 1, z, s(Blocks.SHORT_GRASS));
                else if (v < 6 && c.level.getBlockState(c.pos(x, 2, z)).isAir()) c.set(x, 1, z, s(Blocks.TALL_GRASS).setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
                else if (v < 7) c.set(x, 1, z, OAK_LEAVES_B);
                else if (v < 8) c.set(x, 1, z, s(Blocks.FERN));
                else c.set(x, 1, z, s(Blocks.DEAD_BUSH));
                // высокая трава занимает 2 блока
                if (c.level.getBlockState(c.pos(x, 1, z)).is(s(Blocks.TALL_GRASS).getBlock()) && c.level.getBlockState(c.pos(x, 2, z)).isAir()) {
                    c.set(x, 2, z, s(Blocks.TALL_GRASS).setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
                }
            }
        }
    }

    /** Дворовые площадки с советскими лазалками — по референсам. Проверено: без наложений на дома/дороги/ЦЕХ. */
    private void yardPlaygrounds(Pen c) {
        // песочницы
        sandbox(c, -44, 26);
        sandbox(c, 19, 27);
        // купола-паутинки
        dome(c, -33, 27);
        dome(c, 48, 27);
        dome(c, -19, 24);
        dome(c, 25, 23);
        // дуговые лесенки-радуги
        archRainbow(c, 34, 23);
        archRainbow(c, 32, 31);
        archRainbow(c, -24, 31);
        // шведские стенки / рукоходы
        ladderFrame(c, 17, 22);
        ladderFrame(c, 42, 22);
        ladderFrame(c, -27, 23);
        ladderFrame(c, 40, 27);
        // качели
        swingSet(c, -35, 22);
        swingSet(c, 34, 27);
        // заросшие сорняками углы дворов
        weedPatch(c, -48, 22, 5, 4);
        weedPatch(c, 48, 22, 5, 4);
        weedPatch(c, -48, 32, 5, 4);
        weedPatch(c, 48, 32, 5, 4);
        // кусты вдоль домов (живая изгородь)
        for (HouseSite kh : khrushkas()) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                if (sec == 0) bushLine(c, kh.x - 3, kh.z + 1, kh.x - 3, kh.z + KH_DEPTH + 2);
                if (sec == KH_SECTIONS - 1) bushLine(c, kh.x + KH_LEN + 2, kh.z + 1, kh.x + KH_LEN + 2, kh.z + KH_DEPTH + 2);
            }
            int zLine = kh.z == 8 ? kh.z - 2 : kh.z + KH_DEPTH + 2;
            bushLine(c, kh.x + 2, zLine, kh.x + KH_LEN - 3, zLine);
        }
        // деревья во дворе — заросший вид
        oakTree(c, -42, 30);
        birchTree(c, -26, 20);
        oakTree(c, 42, 30);
        birchTree(c, 26, 20);
        // грибки у школы/универа
        mushroom(c, -40, -6);
        mushroom(c, 40, -6);
    }

    private void bushLine(Pen c, int x1, int z1, int x2, int z2) {
        int dx = Integer.compare(x2, x1), dz = Integer.compare(z2, z1);
        int x = x1, z = z1;
        while (true) {
            if (surface(x, z) == GRASS && c.level.getBlockState(c.pos(x, 1, z)).isAir() && (x + z) % 2 == 0) {
                c.set(x, 1, z, OAK_LEAVES_B);
            }
            if (x == x2 && z == z2) break;
            if (x != x2) x += dx;
            if (z != z2) z += dz;
        }
    }

    // ---- конкретные снаряды

    private void sandbox(Pen c, int ox, int oz) {
        // 5x5 песочница: песок внутри, брёвна по периметру
        for (int dx = 0; dx < 5; dx++) for (int dz = 0; dz < 5; dz++) {
            int x = ox + dx, z = oz + dz;
            boolean edge = dx == 0 || dx == 4 || dz == 0 || dz == 4;
            if (edge) {
                // бортик из досок
                if (c.level.getBlockState(c.pos(x, 1, z)).isAir()) c.set(x, 1, z, s(Blocks.OAK_LOG));
            } else {
                // внутри — песок на уровне газона
                c.set(x, 0, z, s(Blocks.SAND));
                // очистить над песком
                if (c.level.getBlockState(c.pos(x, 1, z)) != s(Blocks.AIR)) c.set(x, 1, z, AIR);
                if (c.level.getBlockState(c.pos(x, 2, z)) != s(Blocks.AIR)) c.set(x, 2, z, AIR);
            }
        }
        // зонтик-грибок иногда в углу (столбик)
        if (((ox + oz) & 1) == 0) {
            c.set(ox + 2, 1, oz + 2, s(Blocks.OAK_FENCE));
            c.set(ox + 2, 2, oz + 2, s(Blocks.OAK_FENCE));
            c.set(ox + 2, 3, oz + 2, s(Blocks.RED_CONCRETE));
        }
    }

    private void dome(Pen c, int ox, int oz) {
        // Входные координаты — северо-западный угол площадки, как и у остальных построек.
        ox += 2;
        oz += 2;
        // полусфера из железных прутьев радиусом ~2.5 блока, высотой 4
        // основание 5x5
        // строим каркас как сферу: точки где dist ~ 6-9
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 4; dy++) {
            int dist = dx * dx + dz * dz + (dy - 1) * (dy - 1);
            if (dist >= 4 && dist <= 9 && dy >= 0) {
                // вертикальная полусфера, оставляем проёмы внизу
                if (dy == 0 && (Math.abs(dx) == 2 || Math.abs(dz) == 2)) continue; // низ открыт для входа
                c.set(ox + dx, dy + 1, oz + dz, IRON_BARS_B);
            }
        }
        // низ — кольцо основания
        for (int dx = -2; dx <= 2; dx++) {
            c.set(ox + dx, 1, oz - 2, IRON_BARS_B);
            c.set(ox + dx, 1, oz + 2, IRON_BARS_B);
        }
        for (int dz = -1; dz <= 1; dz++) {
            c.set(ox - 2, 1, oz + dz, IRON_BARS_B);
            c.set(ox + 2, 1, oz + dz, IRON_BARS_B);
        }
        // сорняки вокруг купола
        weedPatch(c, ox, oz, 3, 3);
    }

    private void archRainbow(Pen c, int ox, int oz) {
        // радужная дуга-радуга: 7 блоков длиной, 2 рельса, перекладины
        int len = 7;
        int[] hs = {1, 2, 3, 4, 3, 2, 1};
        BlockState[] cols = {RED, ORANGE, YELLOW, GREEN, LIGHT_BLUE, BLUE, RED};
        for (int i = 0; i < len; i++) {
            int h = hs[i];
            BlockState col = cols[i % cols.length];
            // две стойки
            for (int y = 1; y <= h; y++) {
                c.set(ox + i, y, oz, col);
                c.set(ox + i, y, oz + 2, col);
            }
            // перекладина наверху
            c.set(ox + i, h, oz + 1, IRON_BARS_B);
        }
        // сорняки под аркой
        weedPatch(c, ox + 3, oz + 1, 4, 2);
    }

    private void ladderFrame(Pen c, int ox, int oz) {
        // шведская стенка + рукоход: две вертикальные рамы 4 блока высотой, сверху горизонтальная лесенка 6х2
        int w = 5;
        // передняя рама
        for (int y = 1; y <= 4; y++) {
            c.set(ox, y, oz, IRON_BARS_B);
            c.set(ox, y, oz + 2, IRON_BARS_B);
            c.set(ox + w, y, oz, IRON_BARS_B);
            c.set(ox + w, y, oz + 2, IRON_BARS_B);
            // перекладины шведской стенки каждые 1 блок по высоте
            if (y <= 3) {
                c.set(ox, y, oz + 1, IRON_BARS_B);
                c.set(ox + w, y, oz + 1, IRON_BARS_B);
            }
        }
        // верх — две боковые балки
        for (int i = 0; i <= w; i++) {
            c.set(ox + i, 4, oz, IRON_BARS_B);
            c.set(ox + i, 4, oz + 2, IRON_BARS_B);
            // поперечные перекладины рукохода
            c.set(ox + i, 4, oz + 1, IRON_BARS_B);
        }
        // цепи-свесы
        if (c.level.getBlockState(c.pos(ox + 2, 3, oz + 1)).isAir()) c.set(ox + 2, 3, oz + 1, CHAIN_B);
        weedPatch(c, ox + 2, oz + 1, 3, 2);
    }

    private void swingSet(Pen c, int ox, int oz) {
        // простые качели: П-образная рама и две цепи с сиденьями
        for (int y = 1; y <= 4; y++) {
            c.set(ox, y, oz, s(Blocks.OAK_LOG));
            c.set(ox + 3, y, oz, s(Blocks.OAK_LOG));
        }
        c.set(ox, 4, oz, s(Blocks.OAK_LOG));
        c.set(ox + 1, 4, oz, s(Blocks.OAK_LOG));
        c.set(ox + 2, 4, oz, s(Blocks.OAK_LOG));
        c.set(ox + 3, 4, oz, s(Blocks.OAK_LOG));
        // цепи
        c.set(ox + 1, 3, oz, CHAIN_B);
        c.set(ox + 1, 2, oz, s(Blocks.OAK_SLAB));
        c.set(ox + 2, 3, oz, CHAIN_B);
        c.set(ox + 2, 2, oz, s(Blocks.OAK_SLAB));
        weedPatch(c, ox + 1, oz, 2, 2);
    }

    private void mushroom(Pen c, int ox, int oz) {
        // грибок-карусель: столб и шляпка
        c.set(ox, 1, oz, s(Blocks.OAK_FENCE));
        c.set(ox, 2, oz, s(Blocks.OAK_FENCE));
        c.set(ox, 3, oz, s(Blocks.OAK_FENCE));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) c.set(ox + dx, 4, oz + dz, RED);
        c.set(ox, 5, oz, s(Blocks.LANTERN));
    }



    // ---- объёмные вывески из блоков (пиксельный шрифт 3x5, высота 5 блоков) ----

    private void drawBlockText(Pen pen, int startX, int baseY, int z, String text, BlockState col) {
        int x = startX;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            if (ch == ' ') { x += 3; continue; } // пробел 2 + зазор 1 =3
            int[] rows = Font3x5.rows(ch);
            if (rows == null) { x += 4; continue; }
            int cw = 3;
            if (ch == ' ') cw = 2;
            // 5 строк, row0 — верх
            for (int r = 0; r < 5; r++) {
                int mask = rows[r];
                int y = baseY + (4 - r);
                for (int colIdx = 0; colIdx < cw; colIdx++) {
                    int bit = (mask >> (cw - 1 - colIdx)) & 1;
                    if (bit == 1) pen.set(x + colIdx, y, z, col);
                }
            }
            x += cw + 1;
        }
    }

    /** Вывеска на парапете учреждения: красные буквы на белом / белые на красном. */
    public void instBlockLabel(Pen cityPen, Inst in, BlockState letterCol) {
        Pen b = cityPen.at(in.bx, in.bz);
        int top = in.floors * in.h;
        int parapetY = top + 1; // парапет
        int baseY = parapetY + 1; // буквы стоят на парапете
        int z = in.d - 1; // южная стена (парапет)
        // для 1-этажных — чуть выше, чтобы не утонуть
        if (in.floors == 1) baseY = top + 2;
        // Сокращения помещаются на крышу и не пересекают соседние здания.
        // Университет занимает две строки с полным промежутком между ними.
        if (in == CANTEEN || in == SHOP) return; // на узких зданиях — текстовые таблички у входа
        if (in == UNIVERSITY) {
            drawBlockText(b, in.w / 2 - Font3x5.textWidth("УНИВЕР") / 2, baseY + 6, z, "УНИВЕР", letterCol);
            drawBlockText(b, in.w / 2 - Font3x5.textWidth("СИТЕТ") / 2, baseY, z, "СИТЕТ", letterCol);
        } else {
            String text = in == SCHOOL ? "ШКОЛА" : in == HR ? "КАДР" : in.label;
            drawBlockText(b, in.w / 2 - Font3x5.textWidth(text) / 2, baseY, z, text, letterCol);
        }
    }

    /** Кумачовый транспарант над площадью: красное полотно на стойках + TextDisplay с лозунгом. */
    public void plazaBanner(Pen c) {
        // стойки
        for (int y = 1; y <= 9; y++) {
            c.set(-7, y, -10, PILLAR);
            c.set(7, y, -10, PILLAR);
        }
        // полотно 15x3 из красного бетона
        for (int x = -7; x <= 7; x++) for (int y = 10; y <= 12; y++) c.set(x, y, -10, RED);
        for (int x = -7; x <= 7; x++) c.set(x, 13, -10, s(Blocks.GOLD_BLOCK)); // кайма
        // TextDisplay повесим в City.spawnExtras / finish — там есть доступ к ServerLevel
    }

    /** Столб-указатель у подъезда: стойка + стрелка-табличка. */
    public void entrancePillar(Pen cityPen, int worldX, int worldZ, int entranceIndex, BlockState post) {
        // cityPen — центральный Pen города, worldX/worldZ — мировые? Нет, локальные
        // локальные координаты подъезда уже переведены в cityPen.at
        // делаем столб высотой 3 из забора/столба
        int x = worldX - cityPen.ox;
        int z = worldZ - cityPen.oz;
        // стойка
        for (int y = 1; y <= 3; y++) cityPen.set(x, y, z, post);
        cityPen.set(x, 4, z, s(Blocks.LANTERN));
        // Текст создаётся через TextDisplay в City.finish.
    }

    public void instRoof(Pen b, Inst in) {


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
