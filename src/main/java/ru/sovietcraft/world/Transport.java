package ru.sovietcraft.world;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.ui.Panel;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Совместимая точка входа транспортной системы; ответственность разделена между Station, Train и Town. */
public final class Transport {
    public static final int TRAIN_FARE_TALON = Train.TRAIN_FARE_TALON;
    public static final int TRAIN_FARE_RUBLE = Train.TRAIN_FARE_RUBLE;
    public static final int TRAIN_DAYS = Train.TRAIN_DAYS;
    public static final long TRAIN_STAY_TICKS = Train.TRAIN_STAY_TICKS;
    public static final int TRAIN_DISTANCE = Train.TRAIN_DISTANCE;
    public static final int STATION_Z = Station.STATION_Z;
    public static final int TALON_PRICE = Station.TALON_PRICE;
    public static final int TALON_DAILY = Station.TALON_DAILY;

    private Transport() { }

    /** Открывает интерфейс кассы городского вокзала. */
    public static Panel open(ServerPlayer player) { return Station.open(player); }

    /** Передаёт транспортную команду поезду или кассе. */
    public static Panel ride(ServerPlayer player, String argument) { return Train.ride(player, argument); }

    /** Возвращает игроков из посёлка, когда наступил срок обратного рейса. */
    public static void tick(MinecraftServer server) { Train.tick(server); }

    /** Обеспечивает постройку городского вокзала. */
    public static void ensureStation(MinecraftServer server) { Station.ensureStation(server); }

    /** Строит посёлок до того, как туда впервые отправится игрок. */
    public static void ensureTownReady(MinecraftServer server) { Town.ensureTownReady(server); }

    /** Строки транспортного раздела личного дела. */
    public static List<String> journalLines(ServerPlayer player) { return Train.journalLines(player); }

    /** Сбрасывает только текущее состояние поездки игроков, как и старый Transport.reset(). */
    public static void reset() { Train.reset(); }

    /** Сохраняет городские версии построек и координаты посёлка под прежними JSON-ключами. */
    public static void save(WorldState data) {
        Station.save(data);
        Town.save(data);
    }

    /** Загружает городские версии построек и координаты посёлка под прежними JSON-ключами. */
    public static void load(WorldState data) {
        Station.load(data);
        Town.load(data);
    }
}
