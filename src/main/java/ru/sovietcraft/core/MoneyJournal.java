package ru.sovietcraft.core;

import ru.sovietcraft.player.Money;

import net.minecraft.server.level.ServerPlayer;

/** Запись движения рублей в журнал игрока: день берётся из игровых часов мира. */
public final class MoneyJournal {
    private MoneyJournal() { }

    /** Добавляет денежное движение в журнал игрока. */
    public static void add(ServerPlayer p, String text, Money amount) {
        Day day = new GameClock().day(p.getServer());
        SovietWorld.active().profile(p.getUUID()).ledger().add(day, text, amount);
    }
}
