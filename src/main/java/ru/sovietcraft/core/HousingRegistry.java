package ru.sovietcraft.core;

import ru.sovietcraft.Housing;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Мировой реестр квартир и нумератор частных домов. */
public final class HousingRegistry {
    private final Map<Integer, Housing.Flat> flats = new HashMap<>();
    private int nextFlatId = 1;

    /** Возвращает квартиру по идентификатору либо null. */
    public Housing.Flat flat(int id) {
        return flats.get(id);
    }

    /** Возвращает неизменяемый снимок квартир мира. */
    public Collection<Housing.Flat> flats() {
        return List.copyOf(flats.values());
    }

    /** Добавляет или заменяет квартиру по её идентификатору. */
    public void put(Housing.Flat flat) {
        flats.put(flat.id, flat);
    }

    /** Удаляет квартиру по идентификатору. */
    public void remove(int id) {
        flats.remove(id);
    }

    /** Выделяет идентификатор следующего частного дома. */
    public int allocateFlatId() {
        return nextFlatId++;
    }

    /** Возвращает следующий идентификатор для legacy-сохранения. */
    public int nextFlatId() {
        return nextFlatId;
    }

    /** Сбрасывает реестр перед загрузкой сохранённого состояния. */
    public void reset(int savedNextId) {
        flats.clear();
        nextFlatId = Math.max(1, savedNextId);
    }

    /** Не даёт следующему идентификатору пересечь уже загруженный частный дом. */
    public void ensureNextFlatIdAfter(int flatId) {
        if (flatId < Housing.APT_ID_BASE) nextFlatId = Math.max(nextFlatId, flatId + 1);
    }
}
