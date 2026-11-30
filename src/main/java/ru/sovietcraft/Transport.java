package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Вокзал у города и поезд до «другого города» — настоящего посёлка с вокзалом, домами
 * и водонапорной башней. Поезд отправляется раз в двое суток, через 10 минут идёт назад.
 */
public final class Transport {
    public static final int TRAIN_FARE_TALON = 3;
    public static final int TRAIN_FARE_RUBLE = 6;
    public static final int TRAIN_DAYS = 2;
    public static final long TRAIN_STAY_TICKS = 20L * 60 * 10;
    public static final int TRAIN_DISTANCE = 1200;
    /** Вокзал стоит вплотную к городу, с южной стороны. */
    public static final int STATION_Z = 40;

    private static final Map<UUID, Long> RETURN_AT = new HashMap<>();
    private static final int TOWN_VERSION = 4;
    private static final int STATION_VERSION = 4;
    private static int townVersion;
    private static int stationVersion;
    private static int trainX, trainY, trainZ;

    private Transport() { }

    // ------------------------------------------------------------------ окно

    public static void open(ServerPlayer p) {
        Panel pan = new Panel("Вокзал");
        pan.text("Поезд до другого города отправляется раз в " + TRAIN_DAYS
                 + " суток. Билет — " + TRAIN_FARE_TALON + " транспортных талона или "
                 + TRAIN_FARE_RUBLE + " р.",
            "Вокзал стоит у южной окраины города, от площади до него — прямая дорога.",
            "");
        if (RETURN_AT.containsKey(p.getUUID())) {
            pan.text("Вы в другом городе. Поезд назад отправляется через "
                + (RETURN_AT.get(p.getUUID()) - p.getServer().getTickCount()) / 20 + " с.");
            pan.button("Вернуться в город", "transport", "home");
        } else {
            pan.button("Купить транспортный талон · " + TALON_PRICE + " р.", "transport", "buy",
                Currency.balance(p) >= TALON_PRICE, "Талонов на руках: " + Party.count(p, ModItems.TALON_TRANSPORT));
            boolean trainDay = isTrainDay(p);
            pan.button(trainDay ? "Ехать в другой город" : "Поезд (не ходит)", "transport", "train",
                trainDay, trainDay ? "Билет: " + TRAIN_FARE_TALON + " транспортных талона или "
                    + TRAIN_FARE_RUBLE + " р."
                    : "Сегодня поезд не ходит. Ближайший рейс — через " + daysToTrain(p) + " сут.");
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static boolean isTrainDay(ServerPlayer p) {
        return p.getServer().overworld().getDayTime() / 24000L % TRAIN_DAYS == 0;
    }

    private static int daysToTrain(ServerPlayer p) {
        long day = p.getServer().overworld().getDayTime() / 24000L;
        return (int) ((TRAIN_DAYS - day % TRAIN_DAYS) % TRAIN_DAYS);
    }

    // --------------------------------------------------------------- действия

    public static void ride(ServerPlayer p, String arg) {
        if ("home".equals(arg)) {
            if (RETURN_AT.containsKey(p.getUUID())) goHome(p);   // только тем, кто уже в другом городе
            return;
        }
        if (!Npcs.nearStation(p)) {
            Party.say(p, "Билеты продаёт касса вокзала: подойдите к кассиру.", ChatFormatting.RED);
            return;
        }
        if ("buy".equals(arg)) { buyTalon(p); return; }
        if (!"train".equals(arg)) return;

        MinecraftServer server = p.getServer();
        if (!isTrainDay(p)) {
            Party.say(p, "Сегодня поезд не ходит. Ближайший рейс через " + daysToTrain(p) + " сут.", ChatFormatting.RED);
            open(p);
            return;
        }
        if (RETURN_AT.containsKey(p.getUUID())) {
            Party.say(p, "Вы уже в другом городе. Дождитесь обратного рейса.", ChatFormatting.YELLOW);
            return;
        }
        if (!pay(p)) return;
        ensureTown(server);
        ServerLevel ow = server.overworld();
        ow.getChunk(trainX >> 4, trainZ >> 4);
        int y = trainY != 0 ? trainY : ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, trainX, trainZ);
        if (y < ow.getMinBuildHeight() + 2) y = ow.getMinBuildHeight() + 2;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < 6; dy++) {
            BlockPos chk = mp.set(trainX, y + dy, trainZ);
            if (ow.getBlockState(chk).isAir() && ow.getBlockState(chk.above()).isAir()) { y = y + dy; break; }
        }
        p.teleportTo(ow, trainX + 0.5, y, trainZ + 0.5, 0f, 0f);
        RETURN_AT.put(p.getUUID(), server.getTickCount() + TRAIN_STAY_TICKS);
        Medals.inc(p, "train");
        Party.say(p, "Поезд «Другой город». Вы на вокзале посёлка в " + TRAIN_DISTANCE
            + " блоках от Союза. Через 10 минут рейс назад — не опаздывайте.", ChatFormatting.GOLD);
    }

    public static final int TALON_PRICE = 2;     // р. за транспортный талон
    public static final int TALON_DAILY = 6;     // не больше в одни руки за сутки

    private static void buyTalon(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        int day = (int) (p.getServer().overworld().getDayTime() / 24000L);
        if (c.counters.getOrDefault("tt_day", -1) != day) { c.counters.put("tt_day", day); c.counters.put("tt_n", 0); }
        if (c.counters.getOrDefault("tt_n", 0) >= TALON_DAILY) {
            Party.say(p, "Касса: больше " + TALON_DAILY + " талонов в одни руки в сутки не отпускаем.", ChatFormatting.RED);
            open(p);
            return;
        }
        if (!Party.take(p, ModItems.RUBLE, TALON_PRICE)) {
            Party.say(p, "Транспортный талон стоит " + TALON_PRICE + " р.", ChatFormatting.RED);
            open(p);
            return;
        }
        c.counters.merge("tt_n", 1, Integer::sum);
        Ledger.add(p, "Транспортный талон", -TALON_PRICE);
        Party.give(p, new net.minecraft.world.item.ItemStack(ModItems.TALON_TRANSPORT));
        Party.say(p, "Куплен транспортный талон (" + c.counters.get("tt_n") + "/" + TALON_DAILY + " за сутки).", ChatFormatting.GREEN);
        open(p);
    }

    private static boolean pay(ServerPlayer p) {
        if (Party.count(p, ModItems.TALON_TRANSPORT) >= TRAIN_FARE_TALON) {
            Party.take(p, ModItems.TALON_TRANSPORT, TRAIN_FARE_TALON);
            return true;
        }
        if (Currency.balance(p) >= TRAIN_FARE_RUBLE) {
            Party.take(p, ModItems.RUBLE, TRAIN_FARE_RUBLE);
            Ledger.add(p, "Проезд", -TRAIN_FARE_RUBLE);
            return true;
        }
        Party.say(p, "Билет стоит " + TRAIN_FARE_TALON + " транспортных талона или "
            + TRAIN_FARE_RUBLE + " р. Транспортные талоны — в кассе вокзала.", ChatFormatting.RED);
        open(p);
        return false;
    }

    private static void goHome(ServerPlayer p) {
        RETURN_AT.remove(p.getUUID());
        BlockPos pos = stationPos(p.getServer().overworld());
        p.teleportTo(p.getServer().overworld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        Party.say(p, "Вы вернулись в город. Личное дело — клавиша J.", ChatFormatting.GREEN);
    }

    /** Поезд назад отправляется сам, чтобы виза не превратилась в ссылку. */
    public static void tick(MinecraftServer server) {
        if (RETURN_AT.isEmpty()) return;
        long now = server.getTickCount();
        for (UUID id : new ArrayList<>(RETURN_AT.keySet())) {
            Long due = RETURN_AT.get(id);
            if (due == null || now < due) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            RETURN_AT.remove(id);
            if (p == null) continue;
            BlockPos pos = stationPos(server.overworld());
            p.teleportTo(server.overworld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
            Party.say(p, "Поезд назад прибыл. Вы снова в Союзе.", ChatFormatting.GREEN);
        }
    }

    // ------------------------------------------------------------- геометрия

    private static BlockPos stationPos(ServerLevel ow) {
        BlockPos plaza = City.isDone() || City.state() == City.BUILDING ? City.plazaSpawn() : ow.getSharedSpawnPos();
        int x = plaza.getX();
        int z = plaza.getZ() + STATION_Z;
        ow.getChunk(x >> 4, z >> 4);
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        // station may be built, find air above floor
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dy = -2; dy < 4; dy++) {
            BlockPos chk = mp.set(x, y + dy, z);
            if (ow.getBlockState(chk).isAir() && ow.getBlockState(chk.above()).isAir()) return new BlockPos(x, y + dy, z);
        }
        return new BlockPos(x, y, z);
    }

    /** Вокзал у южной окраины города: дорога от площади, платформа, касса. */
    public static void ensureStation(MinecraftServer server) {
        if (stationVersion == STATION_VERSION || !City.isDone()) return;
        ServerLevel ow = server.overworld();
        BlockPos plaza = City.plazaSpawn();
        int cx = plaza.getX(), cz = plaza.getZ() + STATION_Z;
        int ground = surfaceY(ow, cx, cz);
        BlockState floor = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState road = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        // ровная площадка 21×21 на уровне города (с подсыпкой и расчисткой)
        for (int dx = -10; dx <= 10; dx++) {
            for (int dz = -10; dz <= 10; dz++) {
                ow.getChunk((cx + dx) >> 4, (cz + dz) >> 4);
                int x = cx + dx, z = cz + dz;
                for (int dy = 1; dy <= 10; dy++) ow.setBlock(m.set(x, ground + dy, z), air, 2);
                // подсыпаем под пол если пусто
                for (int dy = -1; dy >= -6; dy--) {
                    BlockPos bp = m.set(x, ground + dy, z);
                    var st = ow.getBlockState(bp);
                    if (st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty()) {
                        ow.setBlock(bp, dy >= -2 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
                    } else break;
                }
                ow.setBlock(m.set(x, ground, z), floor, 2);
            }
        }
        // дорога от площади (с севера) до северной стены вокзала — без ступеньки
        for (int dz = plaza.getZ() - cz; dz <= -7; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                ow.getChunk((cx + dx) >> 4, (cz + dz) >> 4);
                for (int dy = 1; dy <= 4; dy++) ow.setBlock(m.set(cx + dx, ground + dy, cz + dz), air, 2);
                ow.setBlock(m.set(cx + dx, ground, cz + dz), road, 2);
            }
        }
        // здание вокзала: вход по центру северной стены, лицом к дороге
        building(ow, cx - 7, ground + 1, cz - 6, cx + 7, ground + 3, cz + 2, floor,
            Blocks.SPRUCE_SLAB.defaultBlockState(), Blocks.GLASS.defaultBlockState(), Side.NORTH);
        stationInterior(ow, cx, ground, cz);
        label(ow, cx + 0.5, ground + 5, cz + 3, "ВОКЗАЛ");
        // удалить только вокзального кассира главного города (рядом), чтобы не стирать дальний вокзал
        for (var v : ow.getEntities(EntityType.VILLAGER, e -> e.getTags().contains(Npcs.STATION))) {
            if (Math.abs(v.getX() - cx) < 30 && Math.abs(v.getZ() - cz) < 30) v.discard();
        }
        Npcs.spawnAt(ow, new BlockPos(cx, ground + 1, cz), "station");
        stationVersion = STATION_VERSION;
    }

    /** Обстановка вокзала: касса, скамьи, фонари — чтобы внутри было не пусто. */
    private static void stationInterior(ServerLevel ow, int cx, int ground, int cz) {
        BlockState counter = Blocks.SPRUCE_SLAB.defaultBlockState();
        BlockState bench = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        BlockState lamp = Blocks.LANTERN.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // касса вдоль южной стены
        for (int dx = -4; dx <= 4; dx++) ow.setBlock(m.set(cx + dx, ground + 1, cz + 1), counter, 2);
        // две скамьи
        for (int dx : new int[] { -5, 4 }) {
            for (int dz = -3; dz <= 0; dz++) ow.setBlock(m.set(cx + dx, ground + 1, cz + dz), bench, 2);
        }
        // фонари у входа и внутри
        ow.setBlock(m.set(cx - 6, ground + 1, cz - 4), lamp, 2);
        ow.setBlock(m.set(cx + 6, ground + 1, cz - 4), lamp, 2);
        ow.setBlock(m.set(cx - 3, ground + 1, cz), lamp, 2);
        ow.setBlock(m.set(cx + 3, ground + 1, cz), lamp, 2);
    }

    /** Посёлок строится заранее, чтобы игрок не приехал в пустое поле. */
    public static void ensureTownReady(MinecraftServer server) {
        if (townVersion == TOWN_VERSION && trainX != 0 && trainY != 0) return;
        ensureTown(server);
    }

    /** Посёлок «Другой город»: вокзал, дома, водонапорная башня, дороги, зелень. */
    private static void ensureTown(MinecraftServer server) {
        if (townVersion == TOWN_VERSION && trainX != 0 && trainY != 0) return;
        ServerLevel ow = server.overworld();
        BlockPos spawn = ow.getSharedSpawnPos();
        int cx = spawn.getX() + TRAIN_DISTANCE, cz = spawn.getZ();
        int ground = surfaceY(ow, cx, cz);
        BlockState floor = Blocks.STONE_BRICKS.defaultBlockState();
        BlockState road = Blocks.GRAVEL.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState wall = Blocks.WHITE_CONCRETE.defaultBlockState();
        BlockState roofOak = Blocks.SPRUCE_PLANKS.defaultBlockState();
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
        building(ow, cx - 7, ground + 1, cz - 16, cx + 7, ground + 3, cz - 8, wall,
            Blocks.CHISELED_STONE_BRICKS.defaultBlockState(), glass, Side.SOUTH);
        stationInterior(ow, cx, ground, cz - 12);
        // кассир обратного рейса
        for (var v : ow.getEntities(EntityType.VILLAGER, e -> e.getTags().contains(Npcs.TOWN_STATION))) {
            if (Math.abs(v.getX() - cx) < 30 && Math.abs(v.getZ() - (cz - 12)) < 30) v.discard();
        }
        Npcs.spawnAt(ow, new BlockPos(cx, ground + 1, cz - 12), "town_station");
        label(ow, cx + 0.5, ground + 6, cz - 7, "ВОКЗАЛ «ДРУГОЙ ГОРОД»");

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
        // деревья и зелень вокруг посёлка
        for (int dx = -R; dx <= R; dx++) {
            for (int dz = -R; dz <= R; dz++) {
                if (Math.abs(dx) < 10 && Math.abs(dz) < 10) continue;
                int x = cx + dx, z = cz + dz;
                if ((x + z) % 7 == 0 && ow.getBlockState(m.set(x, ground + 1, z)).isAir()) {
                    // куст
                    if ((x * 31 + z * 17) % 11 == 0) {
                        ow.setBlock(m.set(x, ground + 1, z), Blocks.OAK_LEAVES.defaultBlockState(), 2);
                    } else if ((x * 13 + z * 29) % 13 == 0) {
                        ow.setBlock(m.set(x, ground + 1, z), Blocks.SHORT_GRASS.defaultBlockState(), 2);
                    }
                }
                // деревья по углам
                if ((dx == -18 && dz == 18) || (dx == 18 && dz == -18)) {
                    smallTree(ow, x, ground + 1, z);
                }
            }
        }
        // отдельные деревья
        smallTree(ow, cx + 15, ground + 1, cz + 15);
        smallTree(ow, cx - 15, ground + 1, cz - 15);
        smallTree(ow, cx - 15, ground + 1, cz + 15);

        label(ow, cx + 0.5, ground + 4, cz + 4, "ДРУГОЙ ГОРОД");
        townVersion = TOWN_VERSION;
        trainX = cx;
        trainY = ground + 1;
        trainZ = cz;
    }

    // ------- красивые дома посёлка

    private enum HouseType { BRICK, WOOD, PANEL, WOOD_OLD }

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
                roof = Blocks.SPRUCE_SLAB.defaultBlockState();
                window = Blocks.GLASS_PANE.defaultBlockState();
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
                window = Blocks.GLASS_PANE.defaultBlockState();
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
        // крыша — двухскатная из ступеней
        for (int dz = -1; dz <= d; dz++) {
            ow.setBlock(m.set(x - 1, y + 3, z + dz), roof, 2);
            ow.setBlock(m.set(x + w, y + 3, z + dz), roof, 2);
        }
        for (int dx = 0; dx < w; dx++) {
            ow.setBlock(m.set(x + dx, y + 3, z - 1), roof, 2);
            ow.setBlock(m.set(x + dx, y + 3, z + d), roof, 2);
        }
        // конёк
        for (int dz = 0; dz < d; dz++) ow.setBlock(m.set(x + w / 2, y + 5, z + dz), Blocks.SPRUCE_FENCE.defaultBlockState(), 2);
        BlockState stairN = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
        BlockState stairS = Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.SOUTH);
        for (int dz = 0; dz < d; dz++) {
            ow.setBlock(m.set(x + 1, y + 4, z + dz), stairS, 2);
            ow.setBlock(m.set(x + w - 2, y + 4, z + dz), stairN, 2);
        }
        for (int dz = 0; dz < d; dz++) {
            ow.setBlock(m.set(x + 2, y + 5, z + dz), Blocks.SPRUCE_SLAB.defaultBlockState(), 2);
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
            ow.setBlock(m.set(x + dx2, y, z + d + 2), fence, 2);
        }
        // грядки
        for (int dx2 = 1; dx2 <= 2; dx2++) for (int dz2 = 1; dz2 <= 2; dz2++) {
            ow.setBlock(m.set(x + dx2, y, z + d + 1), Blocks.FARMLAND.defaultBlockState(), 2);
            ow.setBlock(m.set(x + dx2, y + 1, z + d + 1), Blocks.WHEAT.defaultBlockState(), 2);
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
        for (int dy = 0; dy <= 9; dy++) ow.setBlock(m.set(x + 3, y, z + 1), Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, Direction.WEST), 2);
    }

    private static void smallTree(ServerLevel ow, int x, int y, int z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        // ствол 4
        for (int dy = 0; dy < 4; dy++) ow.setBlock(m.set(x, y + dy, z), Blocks.OAK_LOG.defaultBlockState(), 2);
        // листва
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 5; dy++) {
            if (Math.abs(dx) == 2 && Math.abs(dz) == 2 && dy > 3) continue;
            if (dx == 0 && dz == 0 && dy < 5) continue;
            BlockPos p = m.set(x + dx, y + dy, z + dz);
            if (ow.getBlockState(p).isAir()) ow.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState(), 2);
        }
    }

    /** Сторона здания, на которой делается вход. */
    private enum Side { NORTH, SOUTH, EAST, WEST }

    /**
     * Коробка здания с полом-крышей и окнами. Вход — по центру выбранной стороны,
     * чтобы вокзал стоял лицом к дороге, а не был «разрезан» дверью сбоку.
     */
    private static void building(ServerLevel ow, int x1, int y1, int z1, int x2, int y2, int z2,
                                  BlockState wall, BlockState roof, BlockState glass, Side entrance) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x1; x <= x2; x++) {
            for (int z = z1; z <= z2; z++) {
                boolean edge = x == x1 || x == x2 || z == z1 || z == z2;
                for (int y = y1; y <= y2; y++) {
                    ow.setBlock(m.set(x, y, z), edge ? wall : air, 2);
                }
                ow.setBlock(m.set(x, y2 + 1, z), roof, 2);
            }
        }
        // окна по длинным сторонам
        for (int x = x1 + 2; x <= x2 - 2; x += 3) {
            ow.setBlock(m.set(x, y1 + 1, z2), glass, 2);
            ow.setBlock(m.set(x, y1 + 1, z1), glass, 2);
        }
        for (int z = z1 + 2; z <= z2 - 2; z += 3) {
            ow.setBlock(m.set(x1, y1 + 1, z), glass, 2);
            ow.setBlock(m.set(x2, y1 + 1, z), glass, 2);
        }
        // вход по центру выбранной стороны
        int dx = (x1 + x2) / 2, dz = (z1 + z2) / 2;
        for (int y = y1; y <= y1 + 2 && y <= y2; y++) {
            switch (entrance) {
                case NORTH -> ow.setBlock(m.set(dx, y, z1), air, 2);
                case SOUTH -> ow.setBlock(m.set(dx, y, z2), air, 2);
                case WEST -> ow.setBlock(m.set(x1, y, dz), air, 2);
                case EAST -> ow.setBlock(m.set(x2, y, dz), air, 2);
            }
        }
    }

    /**
     * Верхний сплошной блок поверхности в точке. Чанк принудительно подгружается,
     * чтобы вдалёке не получить «0» вместо реальной высоты рельефа.
     */
    private static int surfaceY(ServerLevel ow, int x, int z) {
        ow.getChunk(x >> 4, z >> 4);
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        if (y < 8) y = ow.getSharedSpawnPos().getY();
        return y;
    }

    private static void label(ServerLevel ow, double x, double y, double z, String text) {
        // используем TextDisplay с фоном, чтобы не просвечивать сквозь стены
        try {
            var disp = EntityType.TEXT_DISPLAY.create(ow);
            if (disp == null) return;
            disp.moveTo(x, y, z, 0f, 0f);
            disp.setText(Component.literal(text).withStyle(ChatFormatting.GOLD));
            disp.setBillboardConstraints(net.minecraft.world.entity.Display.BillboardConstraints.CENTER);
            disp.setBackgroundColor(0x88000000);
            disp.setLineWidth(200);
            disp.setSeeThrough(false);
            disp.setShadow(false);
            disp.addTag(City.LABEL_TAG);
            disp.setInvulnerable(true);
            ow.addFreshEntity(disp);
        } catch (Exception e) {
            ArmorStand st = EntityType.ARMOR_STAND.create(ow);
            if (st == null) return;
            st.moveTo(x, y, z, 0f, 0f);
            st.setInvisible(true);
            st.setNoGravity(true);
            st.setInvulnerable(true);
            st.setCustomName(Component.literal(text).withStyle(ChatFormatting.GOLD));
            st.setCustomNameVisible(true);
            st.addTag(City.LABEL_TAG);
            ow.addFreshEntity(st);
        }
    }

    /** Строки для личного дела. */
    public static List<String> journalLines(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        out.add("Вокзал — у южной окраины, дорога от площади.");
        out.add(isTrainDay(p) ? "Поезд: сегодня ходит" : "Поезд: через " + daysToTrain(p) + " сут.");
        return out;
    }

    // ------------------------------------------------------------- сохранение

    static void reset() { RETURN_AT.clear(); }

    static void save(Persistence.Data d) {
        d.townVersion = townVersion;
        d.stationVersion = stationVersion;
        d.trainX = trainX;
        d.trainY = trainY;
        d.trainZ = trainZ;
    }

    static void load(Persistence.Data d) {
        townVersion = d.townVersion;
        stationVersion = d.stationVersion;
        trainX = d.trainX;
        trainY = d.trainY;
        trainZ = d.trainZ;
    }
}
