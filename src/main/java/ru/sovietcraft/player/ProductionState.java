package ru.sovietcraft.player;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Профильные счётчики качества и принятые рацпредложения в цехе. */
public final class ProductionState {
    private int day;
    private int acceptedToday;
    private int batchProgress;
    private int defects;
    private boolean hasStatsRecord;
    private final Set<String> proposedIdeas = new LinkedHashSet<>();
    private boolean hasProposedRecord;

    /** Подготавливает счётчики суток, сохраняя накопленные выговорные бракованные изделия. */
    public void prepareDay(long value) {
        int current = (int) value;
        if (!hasStatsRecord || day != current) {
            day = current;
            acceptedToday = 0;
            batchProgress = 0;
            hasStatsRecord = true;
        }
    }

    /** Число принятых изделий, использованное для дневного порога ГОСТ. */
    public int acceptedToday() {
        return acceptedToday;
    }

    /** Начисляет принятые изделия в дневной и партийный счётчики. */
    public void addAccepted(int amount) {
        acceptedToday += amount;
        batchProgress += amount;
    }

    /** Объём текущей бездефектной партии. */
    public int batchProgress() {
        return batchProgress;
    }

    /** Сбрасывает партийный счётчик после выплаты премии. */
    public void resetBatch() {
        batchProgress = 0;
    }

    /** Число бракованных изделий, накопленных до выговора. */
    public int defects() {
        return defects;
    }

    /** Начисляет обнаруженный брак. */
    public void addDefects(int amount) {
        defects += amount;
    }

    /** Сбрасывает счётчик после объявления выговора. */
    public void resetDefects() {
        defects = 0;
    }

    /** Есть ли статистика цеха для записи в старую схему сохранения. */
    public boolean hasStatsRecord() {
        return hasStatsRecord;
    }

    /** Возвращает прежнее представление статистики `{день, принято сегодня, партия, брак}`. */
    public int[] savedStats() {
        return hasStatsRecord ? new int[]{day, acceptedToday, batchProgress, defects} : null;
    }

    /** Восстанавливает статистику из старого сохранения. */
    public void restoreStats(int[] saved) {
        if (saved == null || saved.length < 4) return;
        day = saved[0];
        acceptedToday = saved[1];
        batchProgress = saved[2];
        defects = saved[3];
        hasStatsRecord = true;
    }

    /** Проверяет, внедрял ли игрок указанное рацпредложение. */
    public boolean hasIdea(String title) {
        return proposedIdeas.contains(title);
    }

    /** Добавляет внедрённое рацпредложение. */
    public void addIdea(String title) {
        proposedIdeas.add(title);
        hasProposedRecord = true;
    }

    /** Возвращает неизменяемый снимок рацпредложений. */
    public Set<String> proposedIdeas() {
        return Set.copyOf(proposedIdeas);
    }

    /** Есть ли запись о рацпредложениях для старого формата сохранения. */
    public boolean hasProposedRecord() {
        return hasProposedRecord;
    }

    /** Восстанавливает рацпредложения игрока из сохранения. */
    public void restoreIdeas(Collection<String> saved) {
        if (saved == null) return;
        proposedIdeas.clear();
        proposedIdeas.addAll(saved);
        hasProposedRecord = true;
    }

    /** Сбрасывает профильные данные цеха. */
    public void reset() {
        day = 0;
        acceptedToday = 0;
        batchProgress = 0;
        defects = 0;
        hasStatsRecord = false;
        proposedIdeas.clear();
        hasProposedRecord = false;
    }
}
