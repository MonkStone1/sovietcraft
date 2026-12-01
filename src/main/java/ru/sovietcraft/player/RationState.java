package ru.sovietcraft.player;

import ru.sovietcraft.core.Day;

/** Профильные маркеры ежедневного пайка и лимита покупки дефицитных товаров. */
public final class RationState {
    private long issuedDay;
    private boolean hasIssuedDay;
    private long deficitDay;
    private int deficitBought;
    private boolean hasDeficitRecord;

    /** Проверяет, выдавался ли уже ежедневный паёк в указанные игровые сутки. */
    public boolean wasIssued(Day day) {
        return hasIssuedDay && issuedDay == day.value();
    }

    /** Запоминает, что ежедневный цикл уже обработал игрока. */
    public void recordIssued(Day day) {
        issuedDay = day.value();
        hasIssuedDay = true;
    }

    /** Возвращает число купленных дефицитных товаров без изменения состояния. */
    public int deficitBought(Day day) {
        return hasDeficitRecord && deficitDay == day.value() ? deficitBought : 0;
    }

    /** Подготавливает дневной счётчик к проверке лимита, как прежняя карта. */
    public int prepareDeficitPurchase(Day day) {
        if (!hasDeficitRecord || deficitDay != day.value()) {
            deficitDay = day.value();
            deficitBought = 0;
            hasDeficitRecord = true;
        }
        return deficitBought;
    }

    /** Записывает успешную покупку одного дефицитного товара. */
    public int recordDeficitPurchase(Day day) {
        prepareDeficitPurchase(day);
        return ++deficitBought;
    }

    /** Есть ли запись о ежедневной обработке, которую следует сохранить. */
    public boolean hasIssuedRecord() {
        return hasIssuedDay;
    }

    /** Возвращает сохранённые сутки последней ежедневной обработки. */
    public long issuedDay() {
        return issuedDay;
    }

    /** Есть ли запись лимита покупки, которую следует сохранить. */
    public boolean hasDeficitRecord() {
        return hasDeficitRecord;
    }

    /** Возвращает совместимое с v8 представление `{день, куплено}`. */
    public int[] savedDeficitPurchases() {
        return hasDeficitRecord ? new int[]{(int) deficitDay, deficitBought} : null;
    }

    /** Восстанавливает отметку ежедневной обработки из старого сохранения. */
    public void restoreIssued(long day) {
        issuedDay = day;
        hasIssuedDay = true;
    }

    /** Восстанавливает лимит покупки дефицитных товаров из старого сохранения. */
    public void restoreDeficitPurchases(int[] record) {
        if (record == null || record.length < 2) return;
        deficitDay = record[0];
        deficitBought = Math.max(0, record[1]);
        hasDeficitRecord = true;
    }

    /** Сбрасывает пайки и лимиты перед загрузкой нового мира или снимка. */
    public void reset() {
        issuedDay = 0;
        hasIssuedDay = false;
        deficitDay = 0;
        deficitBought = 0;
        hasDeficitRecord = false;
    }
}
