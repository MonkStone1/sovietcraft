package ru.sovietcraft.client.fx;

/** Анимация стола домино: только что выставленная кость всплывает и дорастает до места. */
public final class DominoFx {
    public static final long APPEAR_MS = 300L;

    private DominoFx() { }

    /** 0 — кость только пришла, 1 — уже лежит на сукне. */
    public static float appear(long now, long start) {
        return Math.max(0f, Math.min(1f, (now - start) / (float) APPEAR_MS));
    }

    /** Масштаб всплывающей кости: 0.4 → 1.0. */
    public static float scale(float k) {
        return 0.4f + 0.6f * k;
    }

    /** Вертикальный сдвиг всплывающей кости: −18 → 0. */
    public static float rise(float k) {
        return -(1f - k) * 18f;
    }
}
