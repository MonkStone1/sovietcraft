package ru.sovietcraft.world;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;


import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.city.City;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Вокзал города: касса, билеты и общие детали вокзальных построек. */
public final class Station {
    public static final int STATION_Z = 40;
    private static final int STATION_VERSION = 4;
    private static int stationVersion;
    public static final int TALON_PRICE = 2;   // рублей за транспортный талон
    public static final int TALON_DAILY = 6;   // не больше в одни руки за сутки

    private Station() { }

    public static Panel open(ServerPlayer p) {
        PanelBuilder pan = PanelBuilder.of("Вокзал");
        pan.text("Поезд до другого города отправляется раз в " + Train.TRAIN_DAYS
                 + " суток. Билет — " + Train.TRAIN_FARE_TALON + " транспортных талона или "
                 + Train.TRAIN_FARE_RUBLE + " р.",
            "Вокзал стоит у южной окраины города, от площади до него — прямая дорога.",
            "");
        if (SovietWorld.active().profile(p.getUUID()).transport().isAway()) {
            pan.text("Вы в другом городе. Поезд назад отправляется через "
                + (SovietWorld.active().profile(p.getUUID()).transport().returnAtTick()
                    - p.getServer().getTickCount()) / 20 + " с.");
            pan.button("Вернуться в город", Command.of(Kind.TRANSPORT, "home"));
        } else {
            pan.button("Купить транспортный талон · " + TALON_PRICE + " р.", Command.of(Kind.TRANSPORT, "buy"), Currency.balance(p) >= TALON_PRICE, "Талонов на руках: " + Wallet.count(p, ModItems.TALON_TRANSPORT));
            boolean trainDay = Train.isTrainDay(p);
            pan.button(trainDay ? "Ехать в другой город" : "Поезд (не ходит)", Command.of(Kind.TRANSPORT, "train"), trainDay, trainDay ? "Билет: " + Train.TRAIN_FARE_TALON + " транспортных талона или "
                    + Train.TRAIN_FARE_RUBLE + " р."
                    : "Сегодня поезд не ходит. Ближайший рейс — через " + Train.daysToTrain(p) + " сут.");
        }
        pan.close();
        return pan.build();
    }

    static Panel buyTalon(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int day = (int) (new GameClock().day(p.getServer()).value());
        if (c.counter("tt_day", -1) != day) { c.setCounter("tt_day", day); c.setCounter("tt_n", 0); }
        if (c.counter("tt_n", 0) >= TALON_DAILY) {
            Chat.say(p, "Касса: больше " + TALON_DAILY + " талонов в одни руки в сутки не отпускаем.", ChatFormatting.RED);
            return open(p);
        }
        if (!Wallet.take(p, ModItems.RUBLE, TALON_PRICE)) {
            Chat.say(p, "Транспортный талон стоит " + TALON_PRICE + " р.", ChatFormatting.RED);
            return open(p);
        }
        c.incrementCounter("tt_n");
        MoneyJournal.add(p, "Транспортный талон", Money.of(-TALON_PRICE));
        Wallet.give(p, new net.minecraft.world.item.ItemStack(ModItems.TALON_TRANSPORT));
        Chat.say(p, "Куплен транспортный талон (" + c.counter("tt_n", 0) + "/" + TALON_DAILY + " за сутки).", ChatFormatting.GREEN);
        return open(p);
    }

    static BlockPos stationPos(ServerLevel ow) {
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

    static void stationInterior(ServerLevel ow, int cx, int ground, int cz) {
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

    static void building(ServerLevel ow, int x1, int y1, int z1, int x2, int y2, int z2,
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

    static int surfaceY(ServerLevel ow, int x, int z) {
        ow.getChunk(x >> 4, z >> 4);
        int y = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        if (y < 8) y = ow.getSharedSpawnPos().getY();
        return y;
    }

    static void label(ServerLevel ow, double x, double y, double z, String text) {
        // используем TextDisplay с фоном, чтобы не просвечивать сквозь стены
        try {
            var disp = EntityType.TEXT_DISPLAY.create(ow);
            if (disp == null) return;
            disp.moveTo(x, y, z, 0f, 0f);
            disp.setText(Component.literal(text).withStyle(ChatFormatting.GOLD));
            disp.setBillboardConstraints(net.minecraft.world.entity.Display.BillboardConstraints.CENTER);
            disp.setBackgroundColor(0x88000000);
            disp.setLineWidth(200);
            // тень и «видно сквозь стены» выключены по умолчанию (флаги стиля TextDisplay = 0)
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

    enum Side { NORTH, SOUTH, EAST, WEST }

    /** Сохраняет исходный номер версии вокзала, не меняя ключ файла legacy. */
    public static void save(WorldState data) {
        data.city().stationVersion(stationVersion);
    }

    /** Загружает номер версии вокзала из существующего DTO. */
    public static void load(WorldState data) {
        stationVersion = data.city().stationVersion();
    }
}
