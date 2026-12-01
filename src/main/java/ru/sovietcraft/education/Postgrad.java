package ru.sovietcraft.education;

/** Учёные степени: аспирантура, кандидат наук и доктор наук. */
public enum Postgrad {
    ASPIRANT("Аспирантура", "Аспирант"),
    CANDIDATE("Докторантура: кандидат наук", "Кандидат наук"),
    DOCTOR("Докторантура: доктор наук", "Доктор наук");

    public final String title;
    public final String shortTitle;

    Postgrad(String title, String shortTitle) {
        this.title = title;
        this.shortTitle = shortTitle;
    }

    /** Уровень степени, начиная с единицы. */
    public int level() {
        return ordinal() + 1;
    }

    /** Числовой код для старого формата экзамена. */
    public int number() {
        return 100 + ordinal();
    }

    /** Возвращает степень по уровню или null, если уровень вне диапазона. */
    public static Postgrad ofLevel(int level) {
        return level >= 1 && level <= values().length ? values()[level - 1] : null;
    }
}
