package ru.sovietcraft.persistence;

/** Запись журнала рублей в файле мира: имена полей совпадают с прежним JSON-контрактом. */
public final class LedgerEntry {
    private int day;
    private String text = "";
    private int amount;

    /** Конструктор для Gson. */
    public LedgerEntry() {
    }

    /** Создаёт запись журнала. */
    public LedgerEntry(int day, String text, int amount) {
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
