package ru.sovietcraft.core;

import ru.sovietcraft.persistence.LedgerEntry;
import ru.sovietcraft.persistence.WorldState;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.Ledger;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Rating;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Переносит поля профилей — рейтинг, карьеру и журнал рублей — в подсостояния файла мира.
 * Раньше это делали переходные фасады {@code Party}, {@code Careers} и {@code Ledger};
 * порядок секций в JSON при этом не меняется.
 */
public final class ProfileStore {
    private ProfileStore() { }

    /** Сохраняет рейтинги: карта «id игрока → число». */
    public static void saveRatings(WorldState d) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) {
            if (profile.hasStoredRating()) d.ratings().map().put(profile.id().toString(), profile.rating().value());
        }
    }

    /** Раздаёт рейтинги профилям после загрузки. */
    public static void loadRatings(WorldState d) {
        d.ratings().map().forEach((key, value) ->
            SovietWorld.active().profile(UUID.fromString(key)).restoreRating(new Rating(value)));
    }

    /** Сохраняет карьеры и нумератор дел. */
    public static void saveCareers(WorldState d) {
        SovietWorld world = SovietWorld.active();
        d.careers().nextCase(world.nextCaseValue());
        for (PlayerProfile profile : world.profiles()) {
            if (profile.hasCareer()) d.careers().map().put(profile.id().toString(), profile.career());
        }
    }

    /** Восстанавливает карьеры из подсостояния мира; миграции уроков уже применены. */
    public static void loadCareers(WorldState d) {
        SovietWorld world = SovietWorld.active();
        int maxCase = 0;
        for (Map.Entry<String, Career> e : d.careers().map().entrySet()) {
            Career c = e.getValue() == null ? new Career() : e.getValue();
            c.normalizeAfterLoad();
            maxCase = Math.max(maxCase, c.caseNo());
            world.profile(UUID.fromString(e.getKey())).restoreCareer(c);
        }
        world.setNextCaseNumber(Math.max(Math.max(1, d.careers().nextCase()), maxCase + 1));
    }

    /** Сохраняет журналы рублей по игрокам. */
    public static void saveLedgers(WorldState d) {
        for (PlayerProfile profile : SovietWorld.active().profiles()) {
            List<Ledger.Entry> entries = profile.ledger().entries();
            if (entries.isEmpty()) continue;
            List<LedgerEntry> saved = new ArrayList<>();
            for (Ledger.Entry entry : entries) {
                saved.add(new LedgerEntry(entry.day(), entry.text(), entry.amount()));
            }
            d.ledger().map().put(profile.id().toString(), saved);
        }
    }

    /** Восстанавливает журналы рублей после загрузки. */
    public static void loadLedgers(WorldState d) {
        d.ledger().map().forEach((id, saved) -> {
            List<Ledger.Entry> entries = new ArrayList<>();
            for (LedgerEntry entry : saved) {
                entries.add(new Ledger.Entry(entry.day(), entry.text(), entry.amount()));
            }
            SovietWorld.active().profile(UUID.fromString(id)).ledger().restore(entries);
        });
    }
}
