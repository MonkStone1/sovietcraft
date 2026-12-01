package ru.sovietcraft.education;

/** Последовательные этапы советской школы и университета. */
public enum Stage {
    SCHOOL_1("school", "Начальная школа"),
    SCHOOL_2("school", "Средняя школа"),
    SCHOOL_3("school", "Аттестат зрелости"),
    UNI_1("university", "Университет: общий курс"),
    UNI_2("university", "Университет: дипломный экзамен");

    public final String institution;
    public final String title;

    Stage(String institution, String title) {
        this.institution = institution;
        this.title = title;
    }

    /** Номер этапа, начиная с единицы. */
    public int number() {
        return ordinal() + 1;
    }
}
