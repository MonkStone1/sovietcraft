package ru.sovietcraft.core;

/** Игровые сутки как отдельное значение, а не произвольное число тиков. */
public record Day(long value) {
    /** Создаёт значение игровых суток. */
    public static Day of(long value) {
        return new Day(value);
    }

    /** Возвращает сутки со сдвигом на указанное число дней. */
    public Day plusDays(long days) {
        return new Day(value + days);
    }
}
