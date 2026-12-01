package ru.sovietcraft.work;


import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Реестр бригад одного мира с сохранением порядка создания. */
public final class BrigadeRegistry {
    private final Map<String, Brigade> brigades = new LinkedHashMap<>();

    /** Ищет бригаду по нормализованному ключу. */
    public Brigade get(String key) {
        return brigades.get(key);
    }

    /** Проверяет наличие бригады по нормализованному ключу. */
    public boolean contains(String key) {
        return brigades.containsKey(key);
    }

    /** Возвращает неизменяемый снимок бригад в порядке создания. */
    public Collection<Brigade> values() {
        return List.copyOf(brigades.values());
    }

    /** Добавляет бригаду под нормализованным ключом. */
    public void put(String key, Brigade brigade) {
        brigades.put(key, brigade);
    }

    /** Удаляет бригаду по нормализованному ключу. */
    public void remove(String key) {
        brigades.remove(key);
    }

    /** Снимок для записи в прежний DTO без изменения JSON-формы. */
    public Map<String, Brigade> snapshot() {
        return new LinkedHashMap<>(brigades);
    }

    /** Очищает мировой реестр перед загрузкой. */
    public void reset() {
        brigades.clear();
    }
}
