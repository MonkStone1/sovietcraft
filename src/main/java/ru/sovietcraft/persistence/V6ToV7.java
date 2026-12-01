package ru.sovietcraft.persistence;

import ru.sovietcraft.city.City;

/**
 * Миграция файла версий до 7 к формату v7: появились очередь на жильё, почта,
 * лавочка и плакаты, а миры без города помечаются пропущенными.
 */
public final class V6ToV7 implements Migration {
    /** Версия файла, которую переводит шаг. */
    @Override
    public int fromVersion() {
        return 6;
    }

    /** Дополняет отсутствующие коллекции и помечает старые миры без города. */
    @Override
    public void apply(WorldState state) {
        state.normalizeCollections();
        if (state.version() < 6) state.city().state(City.SKIPPED);
    }
}
