package ru.sovietcraft.persistence;

/** Один шаг миграции файла состояния: от версии {@link #fromVersion()} к следующей. */
public interface Migration {
    /** Версия файла, которую переводит этот шаг. */
    int fromVersion();

    /** Применяет шаг к загруженному состоянию. */
    void apply(WorldState state);
}
