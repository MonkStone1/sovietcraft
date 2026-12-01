package ru.sovietcraft.player;

import ru.sovietcraft.core.Day;

import java.util.ArrayList;
import java.util.List;

/** Журнал движения рублей, принадлежащий профилю одного игрока. */
public final class Ledger {
    private static final int MAX_ENTRIES = 40;

    private final List<Entry> entries = new ArrayList<>();

    /** Добавляет ненулевую сумму в начало журнала и сохраняет не более сорока записей. */
    public void add(Day day, String text, Money amount) {
        if (amount.rubles() == 0) return;
        entries.add(0, new Entry((int) day.value(), text, amount.rubles()));
        while (entries.size() > MAX_ENTRIES) entries.remove(entries.size() - 1);
    }

    /** Возвращает неизменяемый снимок записей, новые расположены первыми. */
    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    /** Восстанавливает журнал из загруженных записей. */
    public void restore(List<Entry> saved) {
        entries.clear();
        entries.addAll(saved);
    }

    /** Одна запись движения рублей. Имена полей совпадают с прежним JSON-контрактом. */
    public static final class Entry {
        private int day;
        private String text;
        private int amount;

        /** Конструктор для Gson. */
        public Entry() {
        }

        /** Создаёт запись журнала. */
        public Entry(int day, String text, int amount) {
            this.day = day;
            this.text = text;
            this.amount = amount;
        }

        /** Возвращает игровые сутки записи. */
        public int day() {
            return day;
        }

        /** Возвращает описание движения. */
        public String text() {
            return text;
        }

        /** Возвращает сумму в рублях. */
        public int amount() {
            return amount;
        }
    }
}
