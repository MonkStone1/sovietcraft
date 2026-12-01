package ru.sovietcraft.world;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.Npcs;
import ru.sovietcraft.city.Pen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** Посёлок «Другой город»: площадка, вокзал, дома, башня и зелёные зоны. */
public final class Town {
    private static final int TOWN_VERSION = 4;
    private static int townVersion;
    static int trainX, trainY, trainZ;

    private Town() { }

    public static void ensureTownReady(MinecraftServer server) {
        if (townVersion == TOWN_VERSION && trainX != 0 && trainY != 0) return;
        ensureTown(server);
    }

    private static void ensureTown(MinecraftServer server) {
        if (townVersion == TOWN_VERSION && trainX != 0 && trainY != 0) return;
        ServerLevel ow = server.overworld();
        BlockPos spawn = ow.getSharedSpawnPos();
        int cx = spawn.getX() + Train.TRAIN_DISTANCE, cz = spawn.getZ();
        int ground = Station.surfaceY(ow, cx, cz);
        BlockState floor = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState road = Blocks.GRAVEL.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState wall = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState glass = Blocks.GLASS.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        int R = 24;
        // плоская площадка с фундаментом
        for (int dx = -R; dx <= R; dx++) {
            for (int dz = -R; dz <= R; dz++) {
                int x = cx + dx, z = cz + dz;
                ow.getChunk(x >> 4, z >> 4);
                // расчистить над землёй
                for (int dy = 1; dy <= 12; dy++) ow.setBlock(m.set(x, ground + dy, z), air, 2);
                // подсыпать под землю до твёрдого
                for (int dy = -1; dy >= -8; dy--) {
                    BlockPos bp = m.set(x, ground + dy, z);
                    var st = ow.getBlockState(bp);
                    if (st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty()) {
                        ow.setBlock(bp, dy >= -3 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
                    } else break;
                }
                ow.setBlock(m.set(x, ground, z), floor, 2);
            }
        }
        // крестовые дороги из гравия
        for (int d = -R; d <= R; d++) {
            ow.setBlock(m.set(cx + d, ground, cz), road, 2);
            ow.setBlock(m.set(cx, ground, cz + d), road, 2);
            ow.setBlock(m.set(cx + d, ground, cz + 1), road, 2);
            ow.setBlock(m.set(cx + 1, ground, cz + d), road, 2);
        }
        // тротуар вокруг центра из гладкого камня
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                if (Math.abs(dx) == 6 || Math.abs(dz) == 6) {
                    ow.setBlock(m.set(cx + dx, ground, cz + dz), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
                }
            }
        }

        // вокзал севернее центра, вход с южной стены — лицом к площади посёлка
        Station.building(ow, cx - 7, ground + 1, cz - 16, cx + 7, ground + 3, cz - 8, wall,
            Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), glass, Station.Side.SOUTH);
        Station.stationInterior(ow, cx, ground, cz - 12);
        // кассир обратного рейса
        for (var v : ow.getEntities(EntityType.VILLAGER, e -> e.getTags().contains(Npcs.TOWN_STATION))) {
            if (Math.abs(v.getX() - cx) < 30 && Math.abs(v.getZ() - (cz - 12)) < 30) v.discard();
        }
        Npcs.spawnAt(ow, new BlockPos(cx, ground + 1, cz - 12), "town_station");
        Station.label(ow, cx + 0.5, ground + 6, cz - 7, "ВОКЗАЛ «ДРУГОЙ ГОРОД»");

        // красивые дома посёлка — разные типы, с крышами, окнами, трубами, огородами
        niceHouse(ow, cx + 10, ground + 1, cz + 7, HouseType.BRICK, Direction.SOUTH);
        niceHouse(ow, cx - 16, ground + 1, cz + 7, HouseType.WOOD, Direction.SOUTH);
        niceHouse(ow, cx + 10, ground + 1, cz - 6, HouseType.PANEL, Direction.NORTH);
        niceHouse(ow, cx - 16, ground + 1, cz - 6, HouseType.WOOD_OLD, Direction.NORTH);

        // водонапорная башня более детальная
        buildWaterTower(ow, cx - 12, ground + 1, cz - 12);

        // фонари на площади
        for (int[] p : new int[][] { { 4, 4 }, { -4, 4 }, { 4, -4 }, { -4, -4 } }) {
            ow.setBlock(m.set(cx + p[0], ground + 1, cz + p[1]), Blocks.OAK_FENCE.defaultBlockState(), 2);
            ow.setBlock(m.set(cx + p[0], ground + 2, cz + p[1]), Blocks.LANTERN.defaultBlockState(), 2);
        }
        // Деревья на отдельных газонах по краям площади, не у дверей и грядок.
        // В прежних координатах ствол мог заменить крыльцо или стену дома.
        for (int[] offset : new int[][] { {-20, -20}, {-20, 20}, {20, -20}, {20, 20} }) {
            int tx = cx + offset[0], tz = cz + offset[1];
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                ow.setBlock(m.set(tx + dx, ground, tz + dz), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
            smallTree(ow, tx, ground + 1, tz);
        }

        Station.label(ow, cx + 0.5, ground + 4, cz + 4, "ДРУГОЙ ГОРОД");
        townVersion = TOWN_VERSION;
        trainX = cx;
        trainY = ground + 1;
        trainZ = cz;
    }

    private static void niceHouse(ServerLevel ow, int x, int y, int z, HouseType type, Direction facing) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState wall, log, roof, window;
        switch (type) {
            case BRICK -> {
                wall = Blocks.BRICKS.defaultBlockState();
                log = Blocks.BRICKS.defaultBlockState();
                roof = Blocks.RED_CONCRETE.defaultBlockState();
                window = Blocks.GLASS.defaultBlockState();
            }
            case WOOD -> {
                wall = Blocks.SPRUCE_PLANKS.defaultBlockState();
                log = Blocks.SPRUCE_LOG.defaultBlockState();
                roof = Blocks.SPRUCE_PLANKS.defaultBlockState();
                window = Blocks.GLASS.defaultBlockState();
            }
            case PANEL -> {
                wall = Blocks.WHITE_CONCRETE.defaultBlockState();
                log = Blocks.SMOOTH_QUARTZ.defaultBlockState();
                roof = Blocks.GRAY_CONCRETE.defaultBlockState();
                window = Blocks.GLASS.defaultBlockState();
            }
            default -> { // WOOD_OLD
                wall = Blocks.OAK_PLANKS.defaultBlockState();
                log = Blocks.OAK_LOG.defaultBlockState();
                roof = Blocks.BROWN_CONCRETE.defaultBlockState();
                window = Blocks.GLASS.defaultBlockState();
            }
        }
        int w = 7, d = 8;
        // площадка под дом — щебень/земля
        for (int dx = -1; dx <= w; dx++) for (int dz = -1; dz <= d; dz++) {
            ow.setBlock(m.set(x + dx, y - 1, z + dz), Blocks.COBBLESTONE.defaultBlockState(), 2);
        }
        // расчистить
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) for (int dy = 0; dy <= 5; dy++) ow.setBlock(m.set(x + dx, y + dy, z + dz), air, 2);
        // стены
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            boolean edge = dx == 0 || dx == w - 1 || dz == 0 || dz == d - 1;
            if (!edge) continue;
            for (int dy = 0; dy <= 2; dy++) {
                BlockState st = wall;
                // углы — брёвна
                if ((dx == 0 || dx == w - 1) && (dz == 0 || dz == d - 1)) st = log;
                // дверь
                if (dy <= 1 && dx == w / 2 && ((facing == Direction.SOUTH && dz == d - 1) || (facing == Direction.NORTH && dz == 0))) st = air;
                // окна
                else if (dy == 1 && edge) {
                    boolean isLongSide = dz == 0 || dz == d - 1;
                    boolean isShortSide = dx == 0 || dx == w - 1;
                    if (isLongSide && (dx == 2 || dx == 4)) st = window;
                    if (isShortSide && dz == 3) st = window;
                }
                ow.setBlock(m.set(x + dx, y + dy, z + dz), st, 2);
            }
        }
        // дверь — настоящий блок двери
        int doorX = x + w / 2;
        int doorZ = facing == Direction.SOUTH ? z + d - 1 : z;
        ow.setBlock(m.set(doorX, y, doorZ), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing == Direction.SOUTH ? Direction.NORTH : Direction.SOUTH), 2);
        ow.setBlock(m.set(doorX, y + 1, doorZ), Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING, facing == Direction.SOUTH ? Direction.NORTH : Direction.SOUTH).setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
        // пол внутри — доски
        for (int dx = 1; dx < w - 1; dx++) for (int dz = 1; dz < d - 1; dz++) ow.setBlock(m.set(x + dx, y - 1, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
        // Сплошное перекрытие и симметричные скаты: без просветов в комнатах.
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++)
            ow.setBlock(m.set(x + dx, y + 3, z + dz), roof, 2);
        for (int dz = -1; dz <= d; dz++) {
            ow.setBlock(m.set(x - 1, y + 3, z + dz), roof, 2);
            ow.setBlock(m.set(x + w, y + 3, z + dz), roof, 2);
        }
        for (int dx = 0; dx < w; dx++) {
            ow.setBlock(m.set(x + dx, y + 3, z - 1), roof, 2);
            ow.setBlock(m.set(x + dx, y + 3, z + d), roof, 2);
        }
        BlockState stairE = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        BlockState stairW = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        for (int dz = 0; dz < d; dz++) {
            for (int dx = 2; dx <= 4; dx++)
                ow.setBlock(m.set(x + dx, y + 4, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            ow.setBlock(m.set(x + 1, y + 4, z + dz), stairE, 2);
            ow.setBlock(m.set(x + 5, y + 4, z + dz), stairW, 2);
            ow.setBlock(m.set(x + 2, y + 5, z + dz), stairE, 2);
            ow.setBlock(m.set(x + 3, y + 5, z + dz), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
            ow.setBlock(m.set(x + 4, y + 5, z + dz), stairW, 2);
            ow.setBlock(m.set(x + 3, y + 6, z + dz), Blocks.SPRUCE_SLAB.defaultBlockState(), 2);
        }
        // труба
        ow.setBlock(m.set(x + w - 2, y + 3, z + 1), Blocks.BRICKS.defaultBlockState(), 2);
        ow.setBlock(m.set(x + w - 2, y + 4, z + 1), Blocks.BRICKS.defaultBlockState(), 2);
        ow.setBlock(m.set(x + w - 2, y + 5, z + 1), Blocks.BRICKS.defaultBlockState(), 2);
        ow.setBlock(m.set(x + w - 2, y + 6, z + 1), Blocks.CAMPFIRE.defaultBlockState(), 2);
        // крыльцо
        BlockState porch = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, facing == Direction.SOUTH ? Direction.NORTH : Direction.SOUTH);
        int px = x + w / 2, pz = facing == Direction.SOUTH ? z + d : z - 1;
        ow.setBlock(m.set(px, y, pz), porch, 2);
        // забор/огород рядом
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        for (int dx2 = -2; dx2 <= w + 1; dx2++) {
            if (dx2 == w/2) continue;
            Pen.place(ow, m.set(x + dx2, y, z + d + 3), fence);
        }
        // грядки
        for (int dx2 = 1; dx2 <= 2; dx2++) for (int dz2 = 1; dz2 <= 2; dz2++) {
            ow.setBlock(m.set(x + dx2, y, z + d + dz2), Blocks.FARMLAND.defaultBlockState(), 2);
            ow.setBlock(m.set(x + dx2, y + 1, z + d + dz2), Blocks.WHEAT.defaultBlockState(), 2);
        }
        // фонарь у входа
        ow.setBlock(m.set(x + w / 2 + 1, y, z + (facing == Direction.SOUTH ? d : -1)), Blocks.OAK_FENCE.defaultBlockState(), 2);
        ow.setBlock(m.set(x + w / 2 + 1, y + 1, z + (facing == Direction.SOUTH ? d : -1)), Blocks.LANTERN.defaultBlockState(), 2);
    }

    private static void buildWaterTower(ServerLevel ow, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // ножки
        for (int dx = 0; dx <= 2; dx++) for (int dz = 0; dz <= 2; dz++) {
            if (dx == 1 && dz == 1) continue;
            for (int dy = 0; dy <= 7; dy++) ow.setBlock(m.set(x + dx, y + dy, z + dz), Blocks.BRICKS.defaultBlockState(), 2);
        }
        for (int dx = 0; dx <= 2; dx++) for (int dz = 0; dz <= 2; dz++) ow.setBlock(m.set(x + dx, y + 8, z + dz), Blocks.BRICKS.defaultBlockState(), 2);
        // бак
        for (int dx = -1; dx <= 3; dx++) for (int dz = -1; dz <= 3; dz++) for (int dy = 9; dy <= 10; dy++) {
            boolean edge = dx == -1 || dx == 3 || dz == -1 || dz == 3;
            ow.setBlock(m.set(x + dx, y + dy, z + dz), edge ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.WATER.defaultBlockState(), 2);
        }
        for (int dx = -1; dx <= 3; dx++) for (int dz = -1; dz <= 3; dz++) ow.setBlock(m.set(x + dx, y + 11, z + dz), Blocks.IRON_BLOCK.defaultBlockState(), 2);
        // лестница
        for (int dy = 0; dy <= 8; dy++) ow.setBlock(m.set(x + 3, y + dy, z + 1), Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.EAST), 2);
    }

    private static void smallTree(ServerLevel ow, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // Не заменять уже построенные блоки, даже если раскладка изменится.
        for (int dy = 0; dy < 4; dy++)
            if (!ow.getBlockState(m.set(x, y + dy, z)).isAir()) return;
        for (int dy = 0; dy < 4; dy++) ow.setBlock(m.set(x, y + dy, z), Blocks.OAK_LOG.defaultBlockState(), 2);
        // листва
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 5; dy++) {
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2 && dy > 3) continue;
            if (dx == 0 && dz == 0 && dy < 5) continue;
            BlockPos p = m.set(x + dx, y + dy, z + dz);
            if (ow.getBlockState(p).isAir()) ow.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2);
        }
    }

    private enum HouseType { BRICK, WOOD, PANEL, WOOD_OLD }

    /** Сохраняет поля посёлка в прежние ключи legacy-сохранения. */
    public static void save(WorldState data) {
        data.city().townVersion(townVersion);
        data.city().trainX(trainX);
        data.city().trainY(trainY);
        data.city().trainZ(trainZ);
    }

    /** Загружает поля посёлка из прежних ключей legacy-сохранения. */
    public static void load(WorldState data) {
        townVersion = data.city().townVersion();
        trainX = data.city().trainX();
        trainY = data.city().trainY();
        trainZ = data.city().trainZ();
    }
}
