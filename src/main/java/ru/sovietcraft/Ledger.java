package ru.sovietcraft;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.core.Day;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.PlayerProfile;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Переходный фасад журнала рублей; данные принадлежат профилям игроков. */
@Deprecated
public final class Ledger {
    /** Запись с прежними полями для совместимости с Gson и сохранёнными мирами. */
    public static final class Entry {
        public int day;
        public String text;
        public int amount;
    }

    private Ledger() { }

    /** Добавляет денежное движение в журнал игрока. */
    public static void add(ServerPlayer p, String text, Money amount) {
        Day day = new GameClock().day(p.getServer());
        SovietWorld.active().profile(p.getUUID()).ledger().add(day, text, amount);
    }

    /** @deprecated Передавайте типизированную сумму {@link Money}. */
    @Deprecated
    public static void add(ServerPlayer p, String text, int amount) {
        add(p, text, Money.of(amount));
    }

    /** Возвращает записи журнала в прежнем DTO-формате. */
    public static List<Entry> list(UUID id) {
        List<Entry> result = new ArrayList<>();
        for (ru.sovietcraft.player.Ledger.Entry source : SovietWorld.active().profile(id).ledger().entries()) {
            Entry entry = new Entry();
            entry.day = source.day();
            entry.text = source.text();
            entry.amount = source.amount();
            result.add(entry);
        }
        return result;
    }

    public static void save(WorldState d) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) {
            List<ru.sovietcraft.player.Ledger.Entry> entries = profile.ledger().entries();
            if (entries.isEmpty()) continue;
            List<Entry> saved = new ArrayList<>();
            for (ru.sovietcraft.player.Ledger.Entry source : entries) {
                Entry entry = new Entry();
                entry.day = source.day();
                entry.text = source.text();
                entry.amount = source.amount();
                saved.add(entry);
            }
            d.ledger().map().put(profile.id().toString(), saved);
        }
    }

    public static void load(WorldState d) {
        d.ledger().map().forEach((id, saved) -> {
            List<ru.sovietcraft.player.Ledger.Entry> entries = new ArrayList<>();
            for (Entry source : saved) entries.add(new ru.sovietcraft.player.Ledger.Entry(
                source.day, source.text, source.amount));
            SovietWorld.active().profile(UUID.fromString(id)).ledger().restore(entries);
        });
    }
}
