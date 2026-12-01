package ru.sovietcraft.player;

import java.util.HashMap;
import java.util.Map;

/** Временное индивидуальное состояние занятий, пересдач и посещаемости. */
public final class EducationState {
    private PersonalSession activeSession;
    private final Map<String, Long> lessonRetryAt = new HashMap<>();
    private long truancyDay = Long.MIN_VALUE;
    private int truancyCount;

    /** Возвращает активную сессию экзамена или урока, если она есть. */
    public PersonalSession activeSession() {
        return activeSession;
    }

    /** Устанавливает текущую сессию игрока. */
    public void setActiveSession(PersonalSession session) {
        activeSession = session;
    }

    /** Удаляет текущую сессию игрока. */
    public void clearActiveSession() {
        activeSession = null;
    }

    /** Возвращает время разрешённой пересдачи данного урока, либо ноль. */
    public long lessonRetryAt(String lessonId) {
        return lessonRetryAt.getOrDefault(lessonId, 0L);
    }

    /** Записывает время, когда урок можно пересдать без ускорения. */
    public void setLessonRetryAt(String lessonId, long value) {
        lessonRetryAt.put(lessonId, value);
    }

    /** Снимает таймер после досрочной оплаченной пересдачи. */
    public void clearLessonRetryAt(String lessonId) {
        lessonRetryAt.remove(lessonId);
    }

    /** Учитывает уход с урока и сообщает о третьем прогуле за игровые сутки. */
    public boolean recordTruancy(long day) {
        if (truancyDay != day) {
            truancyDay = day;
            truancyCount = 0;
        }
        return ++truancyCount == 3;
    }

    /** Сбрасывает временные образовательные данные профиля. */
    public void reset() {
        activeSession = null;
        lessonRetryAt.clear();
        truancyDay = Long.MIN_VALUE;
        truancyCount = 0;
    }
}
