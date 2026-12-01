package ru.sovietcraft;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.economy.Talons;

/** Переходный адаптер между старым плоским DTO и данными экономики. */
public final class TalonsPersistence {
    private TalonsPersistence() { }

    public static void save(WorldState data) {
        Talons.saveBought(data.economy().bought());
    }

    public static void load(WorldState data) {
        Talons.loadBought(data.economy().bought());
    }
}
