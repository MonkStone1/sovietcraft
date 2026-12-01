package ru.sovietcraft.persistence;

import java.util.List;

/** Последовательность миграций формата файла состояния. Версия файла при этом не растёт скачком. */
public final class Migrations {
    /** Актуальная версия файла: v8 — уроки живут в Career. */
    public static final int CURRENT_VERSION = 8;

    private static final List<Migration> STEPS = List.of(new V6ToV7(), new V7ToV8());

    private Migrations() { }

    /**
     * Приводит загруженное состояние к актуальной версии: заполняет отсутствующие
     * коллекции и применяет недостающие шаги по порядку.
     */
    public static void apply(WorldState state) {
        state.normalizeCollections();
        for (Migration step : STEPS) {
            if (state.version() > step.fromVersion()) continue;   // файл уже новее этого шага
            step.apply(state);
            if (state.version() < step.fromVersion() + 1) state.version(step.fromVersion() + 1);
        }
    }
}
