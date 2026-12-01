package ru.sovietcraft.core;

import net.minecraft.server.MinecraftServer;

/** Преобразует серверные тики в игровые сутки и периодические сигналы. */
public final class GameClock {
    /** Возвращает текущие сутки основного мира. */
    public Day day(MinecraftServer server) {
        return Day.of(server.overworld().getDayTime() / 24_000L);
    }

    /** Возвращает время суток основного мира, от нуля до 23999 тиков. */
    public long timeOfDay(MinecraftServer server) {
        return server.overworld().getDayTime() % 24_000L;
    }

    /** Возвращает true на каждом указанном числе тиков. */
    public boolean every(MinecraftServer server, int ticks) {
        return server.getTickCount() % ticks == 0;
    }
}
