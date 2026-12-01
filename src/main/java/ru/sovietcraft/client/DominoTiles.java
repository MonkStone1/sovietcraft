package ru.sovietcraft.client;

import net.minecraft.client.gui.GuiGraphics;
import ru.sovietcraft.ui.Panel;

/** Кисти стола домино: кость, рука и подсветка концов цепочки. Координаты считает DominoLayout. */
final class DominoTiles {
    private DominoTiles() { }

    /** Толстая рамка вокруг крайней кости: сюда можно (или нельзя) доклеить свою. */
    static void outer(GuiGraphics g, int[] r, boolean ok) {
        if (r == null) return;
        int x = r[0] - 1, y = r[1] - 1, w = r[2] + 2, h = r[3] + 2;
        int color = ok ? 0xFF44FF66 : 0xFFFF5555;
        for (int t = 0; t < 2; t++) {
            g.fill(x, y + t, x + w, y + t + 1, color);
            g.fill(x, y + h - 1 - t, x + w, y + h - t, color);
            g.fill(x + t, y, x + t + 1, y + h, color);
            g.fill(x + w - 1 - t, y, x + w - t, y + h, color);
        }
    }

    /** Кость в руке (и под курсором) — всегда «стоя»: половины сверху и снизу. */
    static void hand(GuiGraphics g, int x, int y, int w, int h, Panel.Tile t, boolean highlight) {
        tile(g, x, y, w, h, t, 2, highlight);
    }

    /** Рисует кость по порядку половин: 0 — a слева, 1 — a справа, 2 — a сверху, 3 — a снизу. */
    static void tile(GuiGraphics g, int x, int y, int w, int h,
                      Panel.Tile t, int orient, boolean highlight) {
        g.fill(x, y, x + w, y + h, 0xFF2B2118);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, highlight ? 0xFFFFE9A8 : 0xFFF1E6C8);
        boolean vertical = orient >= 2;
        int a = t.a, b = t.b;
        if (orient == 1) { a = t.b; b = t.a; }
        if (orient == 3) { a = t.b; b = t.a; }
        if (vertical) {
            g.fill(x + 2, y + h / 2, x + w - 2, y + h / 2 + 1, 0xFF8C7A5A);
            pips(g, x, y, w, h / 2, a);
            pips(g, x, y + h / 2, w, h - h / 2, b);
        } else {
            g.fill(x + w / 2, y + 2, x + w / 2 + 1, y + h - 2, 0xFF8C7A5A);
            pips(g, x, y, w / 2, h, a);
            pips(g, x + w / 2, y, w - w / 2, h, b);
        }
        if (highlight) {
            g.fill(x, y, x + w, y + 1, 0xFFFFD700);
            g.fill(x, y + h - 1, x + w, y + h, 0xFFFFD700);
            g.fill(x, y, x + 1, y + h, 0xFFFFD700);
            g.fill(x + w - 1, y, x + w, y + h, 0xFFFFD700);
        }
    }

    private static void pips(GuiGraphics g, int x, int y, int w, int h, int n) {
        int cx = x + w / 2, cy = y + h / 2;
        int dx = Math.max(2, w / 4), dy = Math.max(2, h / 4);
        switch (n) {
            case 0 -> { }
            case 1 -> pip(g, cx, cy);
            case 2 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy + dy); }
            case 3 -> { pip(g, cx - dx, cy - dy); pip(g, cx, cy); pip(g, cx + dx, cy + dy); }
            case 4 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            case 5 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy); pip(g, cx, cy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            case 6 -> { pip(g, cx - dx, cy - dy); pip(g, cx + dx, cy - dy);
                        pip(g, cx - dx, cy); pip(g, cx + dx, cy);
                        pip(g, cx - dx, cy + dy); pip(g, cx + dx, cy + dy); }
            default -> { }
        }
    }

    private static void pip(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 1, y + 1, 0xFF2B2118);
    }
}
