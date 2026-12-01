package ru.sovietcraft.world;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.Medals;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import ru.sovietcraft.ui.Panel;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** Управляет отправлением поезда, оплатой проезда и сроком обратного рейса. */
public final class Train {
    public static final int TRAIN_FARE_TALON = 3;
    public static final int TRAIN_FARE_RUBLE = 6;
    public static final int TRAIN_DAYS = 2;
    public static final long TRAIN_STAY_TICKS = 20L * 60 * 10;
    public static final int TRAIN_DISTANCE = 1200;

    private Train() { }

    /** Обрабатывает команды «купить билет», «ехать» и «вернуться». */
    public static Panel ride(ServerPlayer p, String arg) {
        if ("home".equals(arg)) {
            if (SovietWorld.active().profile(p.getUUID()).transport().isAway()) goHome(p);   // только тем, кто уже в другом городе
            return null;
        }
        if (!Npcs.nearStation(p)) {
            Chat.say(p, "Билеты продаёт касса вокзала: подойдите к кассиру.", ChatFormatting.RED);
            return null;
        }
        if ("buy".equals(arg)) return Station.buyTalon(p);
        if (!"train".equals(arg)) return null;

        MinecraftServer server = p.getServer();
        if (!isTrainDay(p)) {
            Chat.say(p, "Сегодня поезд не ходит. Ближайший рейс через " + daysToTrain(p) + " сут.", ChatFormatting.RED);
            return Station.open(p);
        }
        if (SovietWorld.active().profile(p.getUUID()).transport().isAway()) {
            Chat.say(p, "Вы уже в другом городе. Дождитесь обратного рейса.", ChatFormatting.YELLOW);
            return null;
        }
        if (!pay(p)) return Station.open(p);
        Town.ensureTownReady(server);
        ServerLevel ow = server.overworld();
        ow.getChunk(Town.trainX >> 4, Town.trainZ >> 4);
        int y = Town.trainY != 0 ? Town.trainY : ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Town.trainX, Town.trainZ);
        if (y < ow.getMinBuildHeight() + 2) y = ow.getMinBuildHeight() + 2;
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < 6; dy++) {
            BlockPos chk = mp.set(Town.trainX, y + dy, Town.trainZ);
            if (ow.getBlockState(chk).isAir() && ow.getBlockState(chk.above()).isAir()) { y = y + dy; break; }
        }
        p.teleportTo(ow, Town.trainX + 0.5, y, Town.trainZ + 0.5, 0f, 0f);
        SovietWorld.active().profile(p.getUUID()).transport().depart(server.getTickCount() + TRAIN_STAY_TICKS);
        Medals.inc(p, "train");
        Chat.say(p, "Поезд «Другой город». Вы на вокзале посёлка в " + TRAIN_DISTANCE
            + " блоках от Союза. Через 10 минут рейс назад — не опаздывайте.", ChatFormatting.GOLD);
        return null;
    }

    static boolean isTrainDay(ServerPlayer p) {
        return new GameClock().day(p.getServer()).value() % TRAIN_DAYS == 0;
    }

    static int daysToTrain(ServerPlayer p) {
        long day = new GameClock().day(p.getServer()).value();
        return (int) ((TRAIN_DAYS - day % TRAIN_DAYS) % TRAIN_DAYS);
    }

    private static boolean pay(ServerPlayer p) {
        if (Wallet.count(p, ModItems.TALON_TRANSPORT) >= TRAIN_FARE_TALON) {
            Wallet.take(p, ModItems.TALON_TRANSPORT, TRAIN_FARE_TALON);
            return true;
        }
        if (Currency.balance(p) >= TRAIN_FARE_RUBLE) {
            Wallet.take(p, ModItems.RUBLE, TRAIN_FARE_RUBLE);
            MoneyJournal.add(p, "Проезд", Money.of(-TRAIN_FARE_RUBLE));
            return true;
        }
        Chat.say(p, "Билет стоит " + TRAIN_FARE_TALON + " транспортных талона или "
            + TRAIN_FARE_RUBLE + " р. Транспортные талоны — в кассе вокзала.", ChatFormatting.RED);
        return false;
    }

    private static void goHome(ServerPlayer p) {
        SovietWorld.active().profile(p.getUUID()).transport().returnToCity();
        BlockPos pos = Station.stationPos(p.getServer().overworld());
        p.teleportTo(p.getServer().overworld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        Chat.say(p, "Вы вернулись в город. Личное дело — клавиша J.", ChatFormatting.GREEN);
    }

    public static void tick(MinecraftServer server) {
        long now = server.getTickCount();
        for (var profile : SovietWorld.active().profiles()) {
            var travel = profile.transport();
            if (!travel.isAway() || now < travel.returnAtTick()) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(profile.id());
            travel.returnToCity();
            if (p == null) continue;
            BlockPos pos = Station.stationPos(server.overworld());
            p.teleportTo(server.overworld(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
            Chat.say(p, "Поезд назад прибыл. Вы снова в Союзе.", ChatFormatting.GREEN);
        }
    }

    public static List<String> journalLines(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        out.add("Вокзал — у южной окраины, дорога от площади.");
        out.add(isTrainDay(p) ? "Поезд: сегодня ходит" : "Поезд: через " + daysToTrain(p) + " сут.");
        return out;
    }

    public static void reset() {
        for (var profile : SovietWorld.active().profiles()) profile.transport().returnToCity();
    }

}
