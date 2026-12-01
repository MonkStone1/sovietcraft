package ru.sovietcraft.education;

/** Университетский факультет и его короткие названия для интерфейса и конспекта. */
public enum Faculty {
    MINING("Горный факультет", "Горное дело", "Горное дело"),
    AGRO("Агрономический факультет", "Агрономия", "Агрономия"),
    BUILD("Строительный факультет", "Строительство", "Стройка");

    public final String title;
    public final String shortTitle;
    public final String noteTitle;

    Faculty(String title, String shortTitle, String noteTitle) {
        this.title = title;
        this.shortTitle = shortTitle;
        this.noteTitle = noteTitle;
    }

    /** Разбирает прежнее строковое значение факультета; неизвестное имя даёт null. */
    public static Faculty of(String name) {
        try {
            return name == null ? null : valueOf(name);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
