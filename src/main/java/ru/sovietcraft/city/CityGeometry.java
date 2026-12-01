package ru.sovietcraft.city;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Геометрия и неизменяемые данные городской планировки без доступа к миру. */
public final class CityGeometry {
    private CityGeometry() { }

    /** Границы выравниваемой территории в локальных координатах города. */
    public static final int X0 = -60, X1 = 60, Z0 = -36, Z1 = 56;

    /** Число подъездов и параметры планировки хрущёвок. */
    public static final int KH_SECTIONS = 3, KH_PITCH = 13, KH_DEPTH = 12, KH_FLOORS = 5, KH_H = 4;
    /** Полная длина одного корпуса хрущёвки. */
    public static final int KH_LEN = KH_SECTIONS * KH_PITCH + 1;

    /** Координаты основания одного корпуса хрущёвки. */
    public static final class HouseSite {
        public final int x, z;

        private HouseSite(int x, int z) {
            this.x = x;
            this.z = z;
        }

        /** Возвращает локальную X-координату основания. */
        public int x() { return x; }

        /** Возвращает локальную Z-координату основания. */
        public int z() { return z; }
    }

    private static final List<HouseSite> KHRUSH = List.of(
        new HouseSite(-52, 8), new HouseSite(13, 8),
        new HouseSite(-52, 36), new HouseSite(13, 36));

    /** Возвращает неизменяемый список оснований хрущёвок. */
    public static List<HouseSite> khrushkas() { return KHRUSH; }

    /** Общественное здание с локальными координатами и параметрами фасада. */
    public static final class Inst {
        public final String label;
        public final int bx, bz, w, d, floors, h;
        public final Block wall;
        public final boolean wings, pillars, tower;

        private Inst(String label, int bx, int bz, int w, int d, int floors, int h,
                     Block wall, boolean wings, boolean pillars, boolean tower) {
            this.label = label;
            this.bx = bx;
            this.bz = bz;
            this.w = w;
            this.d = d;
            this.floors = floors;
            this.h = h;
            this.wall = wall;
            this.wings = wings;
            this.pillars = pillars;
            this.tower = tower;
        }

        /** Возвращает X-координату центра здания. */
        public int cx() { return w / 2; }
    }

    /** Школа №1. */
    public static final Inst SCHOOL = new Inst("ШКОЛА №1", -48, -28, 29, 21, 2, 5,
        Blocks.SMOOTH_SANDSTONE, true, false, false);
    /** Университет. */
    public static final Inst UNIVERSITY = new Inst("УНИВЕРСИТЕТ", 20, -30, 31, 23, 3, 5,
        Blocks.WHITE_CONCRETE, true, true, true);
    /** Отдел кадров. */
    public static final Inst HR = new Inst("ОТДЕЛ КАДРОВ", -8, -24, 17, 13, 1, 5,
        Blocks.BRICKS, false, false, false);
    /** Цех приёмки изделий и рацпредложений. */
    public static final Inst SHOP = new Inst("ЦЕХ", -12, 20, 10, 13, 1, 5,
        Blocks.STONE_BRICKS, false, false, false);
    /** Столовая между школой, отделом кадров и площадью. */
    public static final Inst CANTEEN = new Inst("СТОЛОВАЯ", -19, -20, 10, 10, 1, 5,
        Blocks.SMOOTH_SANDSTONE, false, false, false);

    private static final List<Inst> INSTITUTIONS = List.of(SCHOOL, UNIVERSITY, HR, SHOP);

    /** Возвращает общественные здания, кроме отдельной пристройки-столовой. */
    public static List<Inst> institutions() { return INSTITUTIONS; }

    /** Кабинет преподавателя: включительные границы и координаты его места. */
    public static final class Room {
        public final String teacher;
        public final Inst inst;
        public final int floor;
        public final int x0, z0, x1, z1;
        public final int tx, tz;

        private Room(String teacher, Inst inst, int floor, int x0, int z0, int x1, int z1, int tx, int tz) {
            this.teacher = teacher;
            this.inst = inst;
            this.floor = floor;
            this.x0 = x0;
            this.z0 = z0;
            this.x1 = x1;
            this.z1 = z1;
            this.tx = tx;
            this.tz = tz;
        }

        /** Локальный Y пола этажа (ноги NPC и игрока). */
        public int y() { return floor * inst.h + 1; }

        /** Координаты места преподавателя относительно города. */
        public BlockPos spotCity() { return new BlockPos(inst.bx + tx, y(), inst.bz + tz); }

        /** Проверяет, находится ли точка в кабинете. */
        public boolean contains(int lx, int ly, int lz) {
            int minX = inst.bx + x0, maxX = inst.bx + x1;
            int minZ = inst.bz + z0, maxZ = inst.bz + z1;
            return lx >= minX && lx <= maxX && lz >= minZ && lz <= maxZ
                && ly >= y() && ly <= floor * inst.h + inst.h - 2;
        }
    }

    /** Кабинеты реформы с преподавателем: 7 школьных + 12 университетских. */
    private static final List<Room> ROOMS = List.of(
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

    /** Возвращает неизменяемый список кабинетов. */
    public static List<Room> rooms() { return ROOMS; }

    /** Находит кабинет преподавателя по id или возвращает null. */
    public static Room roomOf(String teacher) {
        for (Room room : ROOMS) if (room.teacher.equals(teacher)) return room;
        return null;
    }

    /** Возвращает координату ног преподавателя относительно города. */
    public static BlockPos teacherSpotLocal(String teacher) {
        Room room = roomOf(teacher);
        return room == null ? null : room.spotCity();
    }

    /** Проверяет координаты игрока относительно города на принадлежность кабинету. */
    public static boolean insideRoom(String teacher, int lx, int ly, int lz) {
        Room room = roomOf(teacher);
        return room != null && room.contains(lx, ly, lz);
    }

    private static BlockState s(Block block) { return block.defaultBlockState(); }

    /** Пустота в строительной палитре города. */
    public static final BlockState AIR = s(Blocks.AIR);
    /** Стекло в строительной палитре города. */
    public static final BlockState GLASS = s(Blocks.GLASS);
    /** Гладкий камень в строительной палитре города. */
    public static final BlockState SMOOTH_STONE = s(Blocks.SMOOTH_STONE);
    /** Газон в строительной палитре города. */
    public static final BlockState GRASS = s(Blocks.GRASS_BLOCK);
    /** Грунт для подсыпки территории. */
    public static final BlockState DIRT = s(Blocks.DIRT);
    /** Камень для основания. */
    public static final BlockState STONE = s(Blocks.STONE);
    /** Чёрный бетон дороги. */
    public static final BlockState ROAD = s(Blocks.BLACK_CONCRETE);
    /** Разметка дорог. */
    public static final BlockState LINE = s(Blocks.WHITE_CONCRETE);
    /** Бетонная плита крыши. */
    public static final BlockState SLAB_ROOF = s(Blocks.GRAY_CONCRETE);
    /** Парапет. */
    public static final BlockState PARAPET = s(Blocks.SMOOTH_STONE_SLAB);
    /** Белый бетон. */
    public static final BlockState WHITE = s(Blocks.WHITE_CONCRETE);
    /** Серый панельный бетон. */
    public static final BlockState PANEL = s(Blocks.LIGHT_GRAY_CONCRETE);
    /** Пилон фасада. */
    public static final BlockState PILLAR = s(Blocks.QUARTZ_PILLAR);
    /** Красный бетон. */
    public static final BlockState RED = s(Blocks.RED_CONCRETE);
    /** Синий бетон. */
    public static final BlockState BLUE = s(Blocks.BLUE_CONCRETE);
    /** Светло-синий бетон. */
    public static final BlockState LIGHT_BLUE = s(Blocks.LIGHT_BLUE_CONCRETE);
    /** Жёлтый бетон. */
    public static final BlockState YELLOW = s(Blocks.YELLOW_CONCRETE);
    /** Зелёный бетон. */
    public static final BlockState GREEN = s(Blocks.GREEN_CONCRETE);
    /** Оранжевый бетон. */
    public static final BlockState ORANGE = s(Blocks.ORANGE_CONCRETE);
    /** Листва для городских деревьев. */
    public static final BlockState OAK_LEAVES_B = s(Blocks.OAK_LEAVES);
    /** Решётки для ограждений. */
    public static final BlockState IRON_BARS_B = s(Blocks.IRON_BARS);
    /** Цепь для дворовых конструкций. */
    public static final BlockState CHAIN_B = s(Blocks.CHAIN);
    /** Плита-парта. */
    public static final BlockState DESK = s(Blocks.SPRUCE_SLAB);

    /** Прямоугольник игровой площадки в локальных координатах. */
    public record YardPlacement(String name, int x, int z, int w, int d) { }

    /** Список дворовых площадок для геометрических проверок и защиты от озеленения. */
    public static List<YardPlacement> yardPlacementsForTest() {
        return List.of(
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
            new YardPlacement("swing", 34, 27, 4, 1));
    }

    /** Координаты четырёх домов посёлка относительно центра, используемые тестами. */
    public static List<YardPlacement> townHousePlacementsForTest(int cx, int cz) {
        return List.of(
            new YardPlacement("house_brick", cx + 10, cz + 7, 7, 8),
            new YardPlacement("house_wood", cx - 16, cz + 7, 7, 8),
            new YardPlacement("house_panel", cx + 10, cz - 6, 7, 8),
            new YardPlacement("house_wood_old", cx - 16, cz - 6, 7, 8));
    }

    /** Возвращает покрытие земли в локальной точке города. */
    public static BlockState surface(int x, int z) {
        int ax = Math.abs(x), az = Math.abs(z);
        if (ax <= 10 && az <= 10) return ((x + z) & 1) == 0
            ? s(Blocks.POLISHED_ANDESITE) : s(Blocks.STONE_BRICKS);
        if (az <= 2) return (z == 0 && Math.floorMod(x, 4) == 0) ? LINE : ROAD;
        if (ax <= 2 && z >= -14) return (x == 0 && Math.floorMod(z, 4) == 0) ? LINE : ROAD;
        if (z >= 6 && z <= 7 && ax <= 54) return ROAD;
        if (z >= 34 && z <= 35 && ax <= 54) return ROAD;
        if (x >= -35 && x <= -33 && z >= -8 && z <= -2) return ROAD;
        if (x >= 33 && x <= 35 && z >= -8 && z <= -2) return ROAD;
        if (z >= 34 && z <= 56 && ax <= 10) return SMOOTH_STONE;
        if (ax <= 4 && z > 10) return SMOOTH_STONE;
        return GRASS;
    }

    /** Проверяет, находится ли точка рядом с городским зданием или дорогой. */
    public static boolean isNearBuilding(int x, int z) {
        for (HouseSite house : KHRUSH) {
            if (x >= house.x - 2 && x <= house.x + KH_LEN + 1
                && z >= house.z - 2 && z <= house.z + KH_DEPTH + 1) return true;
        }
        for (Inst inst : INSTITUTIONS) {
            if (x >= inst.bx - 2 && x <= inst.bx + inst.w + 1
                && z >= inst.bz - 2 && z <= inst.bz + inst.d + 1) return true;
        }
        if (x >= CANTEEN.bx - 2 && x <= CANTEEN.bx + CANTEEN.w + 1
            && z >= CANTEEN.bz - 2 && z <= CANTEEN.bz + CANTEEN.d + 1) return true;
        return Math.abs(x) <= 12 && z >= 38 && z <= 52
            || Math.abs(x) <= 4 && z >= 8 && z <= 38;
    }

    /** Проверяет, находится ли точка в защитной зоне игровой площадки. */
    public static boolean isNearPlayground(int x, int z) {
        for (YardPlacement placement : yardPlacementsForTest()) {
            if (x >= placement.x() - 2 && x < placement.x() + placement.w() + 2
                && z >= placement.z() - 2 && z < placement.z() + placement.d() + 2) return true;
        }
        return false;
    }
}
