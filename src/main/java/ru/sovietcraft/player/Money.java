package ru.sovietcraft.player;

/** Денежная сумма в рублях. */
public record Money(int rubles) {
    /** Нулевая сумма. */
    public static final Money ZERO = new Money(0);

    /** Создаёт денежную сумму в рублях. */
    public static Money of(int rubles) {
        return rubles == 0 ? ZERO : new Money(rubles);
    }

    /** Возвращает сумму, увеличенную на указанное количество рублей. */
    public Money plus(int amount) {
        return of(rubles + amount);
    }

    /** Возвращает сумму, уменьшенную на указанное количество рублей. */
    public Money minus(int amount) {
        return of(rubles - amount);
    }
}
