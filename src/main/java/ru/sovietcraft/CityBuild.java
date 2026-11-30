package ru.sovietcraft;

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

import java.util.List;
import ru.sovietcraft.blocks.BenchBlock;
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
        final String label;
        final int bx, bz, w, d, floors, h;
        final Block wall;
        final boolean wings, pillars, tower;

        Inst(String label, int bx, int bz, int w, int d, int floors, int h,
             Block wall, boolean wings, boolean pillars, boolean tower) {
            this.label = label; this.bx = bx; this.bz = bz; this.w = w; this.d = d;
            this.floors = floors; this.h = h; this.wall = wall;
            this.wings = wings; this.pillars = pillars; this.tower = tower;
        }
        int cx() { return w / 2; }
    }

    static final Inst SCHOOL = new Inst("ШКОЛА №1", -48, -28, 29, 21, 2, 5,
        Blocks.SMOOTH_SANDSTONE, true, false, false);
    static final Inst UNIVERSITY = new Inst("УНИВЕРСИТЕТ", 20, -30, 31, 23, 3, 5,
        Blocks.WHITE_CONCRETE, true, true, true);
    static final Inst HR = new Inst("ОТДЕЛ КАДРОВ", -8, -24, 17, 13, 1, 5,
        Blocks.BRICKS, false, false, false);
    /** Цех: приёмка изделий и рацпредложения. Стоит в центре, между хрущёвками и площадью. */
    static final Inst SHOP = new Inst("ЦЕХ", -12, 20, 10, 13, 1, 5,
        Blocks.STONE_BRICKS, false, false, false);
    static final Inst[] INSTITUTIONS = { SCHOOL, UNIVERSITY, HR, SHOP };
    /** Столовая: x −19..−10, z −20..−11 — между школой (x ≤ −20) и отделом кадров (x ≥ −8), лицом к площади. */
    static final Inst CANTEEN = new Inst("СТОЛОВАЯ", -19, -20, 10, 10, 1, 5,
        Blocks.SMOOTH_SANDSTONE, false, false, false);
    // ----------------------------------- реформа: кабинеты и места преподавателей (локальные координаты)

    /** Кабинет учреждения: преподаватель, прямоугольник (включительно) и его место. */
    static final class Room {
        final String teacher;
        final Inst inst;
        final int floor;
        final int x0, z0, x1, z1;
        final int tx, tz;
        Room(String teacher, Inst inst, int floor, int x0, int z0, int x1, int z1, int tx, int tz) {
            this.teacher = teacher; this.inst = inst; this.floor = floor;
            this.x0 = x0; this.z0 = z0; this.x1 = x1; this.z1 = z1; this.tx = tx; this.tz = tz;
        }
        /** Локальный Y пола этажа (ноги NPC и игрока). */
        int y() { return floor * inst.h + 1; }
        /** Координаты относительно города: место преподавателя. */
        BlockPos spotCity() { return new BlockPos(inst.bx + tx, y(), inst.bz + tz); }
        /** Координаты относительно города (City.toLocal): точка игрока внутри кабинета. */
        boolean contains(int lx, int ly, int lz) {
            int X0 = inst.bx + x0, X1 = inst.bx + x1, Z0 = inst.bz + z0, Z1 = inst.bz + z1;
            return lx >= X0 && lx <= X1 && lz >= Z0 && lz <= Z1 && ly >= y() && ly <= floor * inst.h + inst.h - 2;
        }
    }

    /** Кабинеты реформы с преподавателем: 7 школьных + 12 университетских. */
    static final List<Room> ROOMS = List.of(
        new Room("sch101", SCHOOL, 0, 1, 1, 8, 9, 5, 2),
        new Room("sch102", SCHOOL, 0, 1, 11, 8, 19, 5, 12),
        new Room("sch103", SCHOOL, 0, 20, 1, 28, 9, 25, 2),
        new Room("sch104", SCHOOL, 0, 20, 11, 28, 19, 25, 12),
        new Room("sch201", SCHOOL, 1, 1, 1, 8, 9, 5, 2),
        new Room("sch202", SCHOOL, 1, 1, 11, 8, 19, 5, 12),
        new Room("sch203", SCHOOL, 1, 20, 1, 28, 9, 25, 2),
        new Room("uni101", UNIVERSITY, 0, 1, 1, 9, 10, 6, 2),
        new Room("uni102", UNIVERSITY, 0, 1, 12, 9, 21, 6, 13),
        new Room("uni103", UNIVERSITY, 0, 21, 1, 30, 10, 26, 2),
        new Room("uni104", UNIVERSITY, 0, 21, 12, 30, 21, 26, 13),
        new Room("uni201", UNIVERSITY, 1, 1, 1, 9, 10, 6, 2),
        new Room("uni202", UNIVERSITY, 1, 1, 12, 9, 21, 6, 13),
        new Room("uni203", UNIVERSITY, 1, 21, 1, 30, 10, 26, 2),
        new Room("uni204", UNIVERSITY, 1, 21, 12, 30, 21, 26, 13),
        new Room("uni301", UNIVERSITY, 2, 1, 1, 9, 10, 6, 2),
        new Room("uni302", UNIVERSITY, 2, 1, 12, 9, 21, 6, 13),
        new Room("uni303", UNIVERSITY, 2, 21, 1, 30, 10, 26, 2),
        new Room("uni304", UNIVERSITY, 2, 21, 12, 30, 21, 26, 13));

    /** Кабинет преподавателя по его id (null, если такого нет). */
    static Room roomOf(String teacher) {
        for (Room r : ROOMS) if (r.teacher.equals(teacher)) return r;
        return null;
    }

    /** Точка (относительно города) ног преподавателя. */
    static BlockPos teacherSpotLocal(String teacher) {
        Room r = roomOf(teacher);
        return r == null ? null : r.spotCity();
    }

    /** Точка игрока в локальных координатах города; null, если мир города не построен. */
    static boolean insideRoom(String teacher, int lx, int ly, int lz) {
        Room r = roomOf(teacher);
        return r != null && r.contains(lx, ly, lz);
    }


    // ---- палитра ----
    private static BlockState s(Block b) { return b.defaultBlockState(); }
    private static final BlockState AIR = s(Blocks.AIR);
    private static final BlockState GLASS = s(Blocks.GLASS);
    private static final BlockState SMOOTH_STONE = s(Blocks.SMOOTH_STONE);
    static final BlockState GRASS = s(Blocks.GRASS_BLOCK);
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
    private static final BlockState BLUE = s(Blocks.BLUE_CONCRETE);
    private static final BlockState LIGHT_BLUE = s(Blocks.LIGHT_BLUE_CONCRETE);
    private static final BlockState YELLOW = s(Blocks.YELLOW_CONCRETE);
    private static final BlockState GREEN = s(Blocks.GREEN_CONCRETE);
    private static final BlockState ORANGE = s(Blocks.ORANGE_CONCRETE);
    private static final BlockState OAK_LEAVES_B = s(Blocks.OAK_LEAVES);
    private static final BlockState IRON_BARS_B = s(Blocks.IRON_BARS);
    private static final BlockState CHAIN_B = s(Blocks.CHAIN);
    private static final BlockState DESK = s(Blocks.SPRUCE_SLAB);

    // ---------- пиксельный кириллический шрифт 3x5 для объёмных вывесок ----------
    private static final java.util.Map<Character, int[]> FONT = new java.util.HashMap<>();
    static {
        // каждая буква — 5 строк, каждая строка — 3 бита (bit2=левый, bit0=правый)
        put('А', new int[]{2,5,7,5,5});
        put('Б', new int[]{7,4,7,5,7});
        put('В', new int[]{6,5,6,5,6});
        put('Г', new int[]{7,4,4,4,4});
        put('Д', new int[]{7,5,5,5,7});
        put('Е', new int[]{7,4,7,4,7});
        put('Ё', new int[]{7,4,7,4,7});
        put('Ж', new int[]{5,5,7,5,5});
        put('З', new int[]{6,1,2,1,6});
        put('И', new int[]{5,6,5,3,5});
        put('Й', new int[]{5,6,5,3,5});
        put('К', new int[]{5,5,6,5,5});
        put('Л', new int[]{2,5,5,5,5});
        put('М', new int[]{5,7,7,5,5});
        put('Н', new int[]{5,5,7,5,5});
        put('О', new int[]{2,5,5,5,2});
        put('П', new int[]{7,5,5,5,5});
        put('Р', new int[]{6,5,6,4,4});
        put('С', new int[]{2,4,4,4,2});
        put('Т', new int[]{7,2,2,2,2});
        put('У', new int[]{5,5,2,2,2});
        put('Ф', new int[]{2,5,7,5,2});
        put('Х', new int[]{5,5,2,5,5});
        put('Ц', new int[]{5,5,5,5,7});
        put('Ч', new int[]{5,5,7,1,1});
        put('Ш', new int[]{5,5,5,5,7});
        put('Щ', new int[]{5,5,5,5,7});
        put('Ъ', new int[]{6,4,6,5,6});
        put('Ы', new int[]{5,5,6,5,6});
        put('Ь', new int[]{4,4,6,5,6});
        put('Э', new int[]{7,1,7,1,7});
        put('Ю', new int[]{5,3,6,3,5});
        put('Я', new int[]{6,5,6,5,5});
        // цифры
        put('0', new int[]{2,5,5,5,2});
        put('1', new int[]{2,6,2,2,7});
        put('2', new int[]{6,1,2,4,7});
        put('3', new int[]{7,1,3,1,7});
        put('4', new int[]{5,5,7,1,1});
        put('5', new int[]{7,4,7,1,7});
        put('6', new int[]{2,4,7,5,2});
        put('7', new int[]{7,1,2,2,2});
        put('8', new int[]{2,5,2,5,2});
        put('9', new int[]{2,5,3,1,2});
        put(' ', new int[]{0,0,0,0,0});
        put('-', new int[]{0,0,7,0,0});
        put('—', new int[]{0,0,7,0,0});
        put('№', new int[]{7,5,7,5,7});
        put('«', new int[]{2,1,1,1,2});
        put('»', new int[]{1,2,2,2,1});
        // латиница на всякий
        for (char c='A'; c<='Z'; c++) if (!FONT.containsKey(c)) FONT.put(c, new int[]{7,5,7,5,5});
        for (char c='0'; c<='9'; c++) if (!FONT.containsKey(c)) FONT.put(c, FONT.get('0'));
    }
    private static void put(char ch, int[] rows) { FONT.put(ch, rows); FONT.put(Character.toLowerCase(ch), rows); }


    // ---- тестовые хелперы: координаты дворовых площадок для проверки наложений ----
    static record YardPlacement(String name, int x, int z, int w, int d) {}
    // Границы используются и тестами, и защитой площадок от озеленения.
    static java.util.List<YardPlacement> yardPlacementsForTest() {
        return java.util.List.of(
            new YardPlacement("sandbox", -44, 26, 5, 5),
            new YardPlacement("sandbox", 19, 27, 5, 5),
            new YardPlacement("dome", -33, 27, 5, 5),
            new YardPlacement("dome", 48, 27, 5, 5),
            new YardPlacement("dome", -19, 24, 5, 5),
            new YardPlacement("dome", 25, 23, 5, 5),
            new YardPlacement("arch", 34, 23, 7, 3),
            new YardPlacement("arch", 32, 31, 7, 3),
            new YardPlacement("arch", -24, 31, 7, 3),
            new YardPlacement("ladder", 17, 22, 6, 3),
            new YardPlacement("ladder", 42, 22, 6, 3),
            new YardPlacement("ladder", -27, 23, 6, 3),
            new YardPlacement("ladder", 40, 27, 6, 3),
            new YardPlacement("swing", -35, 22, 4, 1),
            new YardPlacement("swing", 34, 27, 4, 1)
        );
    }
    @SuppressWarnings("unused") // вычитывается тестами tests/test_city_geometry.py и CityOverlapTest.java
    static java.util.List<YardPlacement> townHousePlacementsForTest(int cx, int cz) {
        // координаты домов посёлка относительно центра (cx,cz)
        return java.util.List.of(
            new YardPlacement("house_brick", cx + 10, cz + 7, 7, 8),
            new YardPlacement("house_wood", cx - 16, cz + 7, 7, 8),
            new YardPlacement("house_panel", cx + 10, cz - 6, 7, 8),
            new YardPlacement("house_wood_old", cx - 16, cz - 6, 7, 8)
        );
    }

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

    static BlockState surface(int x, int z) {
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

    /** Поставить двойную лавочку (2 блока как кровать): LEFT + RIGHT */
    private static void placeDoubleBench(Pen c, int x, int z, Direction facing) {
        BlockState left = ModBlocks.BENCH.defaultBlockState().setValue(BenchBlock.FACING, facing).setValue(BenchBlock.PART, BenchBlock.BenchPart.LEFT);
        Direction toRight = BenchBlock.getNeighbourDirection(left);
        BlockPos leftPos = c.pos(x, 1, z);
        BlockPos rightPos = leftPos.relative(toRight);
        c.level.setBlock(leftPos, left, 2);
        BlockState right = left.setValue(BenchBlock.PART, BenchBlock.BenchPart.RIGHT);
        c.level.setBlock(rightPos, right, 2);
    }

    /** Поставить двойной автомат газировки (2 блока высотой как дверь) */
    private static void placeSodaMachine(Pen b, int x, int y, int z, Direction facing) {
        BlockState lower = ModBlocks.SODA_MACHINE.defaultBlockState().setValue(SodaBlock.FACING, facing).setValue(SodaBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upper = lower.setValue(SodaBlock.HALF, DoubleBlockHalf.UPPER);
        b.set(x, y, z, lower);
        b.level.setBlock(b.pos(x, y + 1, z), upper, 2);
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

        // две двойные лавочки у каждого подъезда — во дворе, спинкой к дому (2 блока каждая)
        for (int[] kh : KHRUSH) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                int xs = kh[0] + sec * KH_PITCH;
                int z = kh[1] + KH_DEPTH + 1;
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
    private static void cityGreenery(Pen c) {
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

    static boolean isNearBuilding(int x, int z) {
        for (int[] kh : KHRUSH) {
            if (x >= kh[0] - 2 && x <= kh[0] + KH_LEN + 1 && z >= kh[1] - 2 && z <= kh[1] + KH_DEPTH + 1) return true;
        }
        for (Inst in : INSTITUTIONS) {
            if (x >= in.bx - 2 && x <= in.bx + in.w + 1 && z >= in.bz - 2 && z <= in.bz + in.d + 1) return true;
        }
        if (x >= CANTEEN.bx - 2 && x <= CANTEEN.bx + CANTEEN.w + 1
            && z >= CANTEEN.bz - 2 && z <= CANTEEN.bz + CANTEEN.d + 1) return true;
        // привокзальная площадка и дорога к ней, главная улица
        return Math.abs(x) <= 12 && z >= 38 && z <= 52
            || (Math.abs(x) <= 4 && z >= 8 && z <= 38);
    }

    private static void tryPlantTree(Pen c, int x, int z) {
        if (surface(x, z) != GRASS) return;
        if (isNearBuilding(x, z)) return;
        if (c.level.getBlockState(c.pos(x, 1, z)).isAir()) oakTree(c, x, z);
    }

    private static boolean isNearPlayground(int x, int z) {
        for (YardPlacement p : yardPlacementsForTest()) {
            if (x >= p.x() - 2 && x < p.x() + p.w() + 2
                && z >= p.z() - 2 && z < p.z() + p.d() + 2) return true;
        }
        return false;
    }

    private static void oakTree(Pen c, int x, int z) {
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

    private static void birchTree(Pen c, int x, int z) {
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

    private static void bush(Pen c, int x, int z) {
        if (!c.level.getBlockState(c.pos(x, 1, z)).isAir()) return;
        // 1-2 блока листвы как куст
        c.set(x, 1, z, OAK_LEAVES_B);
        int h = (x * 17 + z * 31) & 1;
        if (h == 0 && c.level.getBlockState(c.pos(x + 1, 1, z)).isAir()) c.set(x + 1, 1, z, OAK_LEAVES_B);
        if (h == 1 && c.level.getBlockState(c.pos(x, 1, z + 1)).isAir()) c.set(x, 1, z + 1, OAK_LEAVES_B);
    }

    private static void weed(Pen c, int x, int z, int rnd) {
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
    private static void weedPatch(Pen c, int ox, int oz, int rx, int rz) {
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
    private static void yardPlaygrounds(Pen c) {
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
        for (int[] kh : KHRUSH) {
            for (int sec = 0; sec < KH_SECTIONS; sec++) {
                if (sec == 0) bushLine(c, kh[0] - 3, kh[1] + 1, kh[0] - 3, kh[1] + KH_DEPTH + 2);
                if (sec == KH_SECTIONS - 1) bushLine(c, kh[0] + KH_LEN + 2, kh[1] + 1, kh[0] + KH_LEN + 2, kh[1] + KH_DEPTH + 2);
            }
            int zLine = kh[1] == 8 ? kh[1] - 2 : kh[1] + KH_DEPTH + 2;
            bushLine(c, kh[0] + 2, zLine, kh[0] + KH_LEN - 3, zLine);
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

    private static void bushLine(Pen c, int x1, int z1, int x2, int z2) {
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

    private static void sandbox(Pen c, int ox, int oz) {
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

    private static void dome(Pen c, int ox, int oz) {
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

    private static void archRainbow(Pen c, int ox, int oz) {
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

    private static void ladderFrame(Pen c, int ox, int oz) {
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

    private static void swingSet(Pen c, int ox, int oz) {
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

    private static void mushroom(Pen c, int ox, int oz) {
        // грибок-карусель: столб и шляпка
        c.set(ox, 1, oz, s(Blocks.OAK_FENCE));
        c.set(ox, 2, oz, s(Blocks.OAK_FENCE));
        c.set(ox, 3, oz, s(Blocks.OAK_FENCE));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) c.set(ox + dx, 4, oz + dz, RED);
        c.set(ox, 5, oz, s(Blocks.LANTERN));
    }



    // ---- объёмные вывески из блоков (пиксельный шрифт 3x5, высота 5 блоков) ----

    private static int textWidth(String s) {
        int w = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = Character.toUpperCase(s.charAt(i));
            w += ch == ' ' ? 2 : 3;           // все буквы 3 блока шириной, пробел 2
            if (i < s.length() - 1) w += 1;   // зазор между буквами
        }
        return w;
    }

    private static void drawBlockText(Pen pen, int startX, int baseY, int z, String text, BlockState col) {
        int x = startX;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toUpperCase(text.charAt(i));
            if (ch == ' ') { x += 3; continue; } // пробел 2 + зазор 1 =3
            int[] rows = FONT.get(ch);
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
    static void instBlockLabel(Pen cityPen, Inst in, BlockState letterCol) {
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
            drawBlockText(b, in.w / 2 - textWidth("УНИВЕР") / 2, baseY + 6, z, "УНИВЕР", letterCol);
            drawBlockText(b, in.w / 2 - textWidth("СИТЕТ") / 2, baseY, z, "СИТЕТ", letterCol);
        } else {
            String text = in == SCHOOL ? "ШКОЛА" : in == HR ? "КАДР" : in.label;
            drawBlockText(b, in.w / 2 - textWidth(text) / 2, baseY, z, text, letterCol);
        }
    }

    /** Кумачовый транспарант над площадью: красное полотно на стойках + TextDisplay с лозунгом. */
    static void plazaBanner(Pen c) {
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
    static void entrancePillar(Pen cityPen, int worldX, int worldZ, int entranceIndex, BlockState post) {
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
