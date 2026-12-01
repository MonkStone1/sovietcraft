package ru.sovietcraft.player;

/** Значение партийного рейтинга и его словесное звание. */
public record Rating(int value) {
    /** Порог лишения пайка и признания врагом народа. */
    public static final int STARVATION_THRESHOLD = -30;
    /** Порог, необходимый для партбилета. */
    public static final int CARD_RATING = 80;
    /** Нулевой рейтинг нового игрока. */
    public static final Rating ZERO = new Rating(0);

    /** Возвращает рейтинг с учётом изменения. */
    public Rating plus(int delta) {
        return new Rating(value + delta);
    }

    /** Возвращает звание, соответствующее значению рейтинга. */
    public String rank() {
        return rank(value);
    }

    /** Возвращает звание для совместимого целочисленного API. */
    public static String rank(int rating) {
        if (rating <= STARVATION_THRESHOLD) return "Враг народа (лишён пайка)";
        if (rating < 0) return "Неблагонадёжный";
        if (rating < 30) return "Беспартийный";
        if (rating < CARD_RATING) return "Комсомолец";
        return "Член партии";
    }
}
