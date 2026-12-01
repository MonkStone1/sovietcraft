package ru.sovietcraft.player;

/** Прогресс игрока по текущему плану пятилетки. */
public final class PlanState {
    private int progress;
    private boolean hasProgressRecord;

    /** Возвращает накопленный объём по текущему плану. */
    public int progress() {
        return progress;
    }

    /** Добавляет положительный объём выполненной работы. */
    public int addProgress(int amount) {
        if (amount > 0) {
            progress += amount;
            hasProgressRecord = true;
        }
        return progress;
    }

    /** Сбрасывает прогресс при объявлении новой пятилетки. */
    public void reset() {
        progress = 0;
        hasProgressRecord = false;
    }

    /** Есть ли совместимая запись прогресса, которую нужно сохранить. */
    public boolean hasProgressRecord() {
        return hasProgressRecord;
    }

    /** Восстанавливает значение из прежнего плоского сохранения. */
    public void restore(int value) {
        progress = value;
        hasProgressRecord = true;
    }
}
