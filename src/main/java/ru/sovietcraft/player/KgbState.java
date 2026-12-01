package ru.sovietcraft.player;

/** Сохраняемый персональный счётчик нарушений для повторных проверок КГБ. */
public final class KgbState {
    private int offenses;
    private boolean hasOffenseRecord;

    /** Записывает очередное подтверждённое нарушение. */
    public int recordOffense() {
        hasOffenseRecord = true;
        return ++offenses;
    }

    /** Обнуляет счётчик после ссылки, оставляя запись для совместимого сохранения. */
    public void resetOffenses() {
        offenses = 0;
        hasOffenseRecord = true;
    }

    /** Возвращает число нарушений. */
    public int offenses() {
        return offenses;
    }

    /** Есть ли значение, которое нужно записать в старое хранилище. */
    public boolean hasOffenseRecord() {
        return hasOffenseRecord;
    }

    /** Восстанавливает счётчик из прежней плоской схемы. */
    public void restoreOffenses(int value) {
        offenses = value;
        hasOffenseRecord = true;
    }

    /** Сбрасывает счётчик перед загрузкой другого мира или снимка. */
    public void reset() {
        offenses = 0;
        hasOffenseRecord = false;
    }
}
