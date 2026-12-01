package ru.sovietcraft.city;

/** Именованный шаг городской стройки для диагностики и проверок порядка. */
public record BuildStep(String name, Runnable action) {
    /** Выполняет действие шага. */
    public void run() {
        action.run();
    }
}
