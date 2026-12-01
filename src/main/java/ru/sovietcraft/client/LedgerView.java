package ru.sovietcraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import ru.sovietcraft.ui.Journal;

/** Ведомость: штрафы, зарплаты и траты со скроллом и подсказкой по обрезанной записи. */
final class LedgerView {
    private LedgerView() { }

    /** Сколько записей влезает в лист. */
    static int rows() {
        return (JournalLayout.LH - 36) / 19;
    }

    static int maxScroll(Journal d) {
        return Math.max(0, d.log.size() - rows());
    }

    /** Рисует ведомость; возвращает подсказку, если курсор стоит на обрезанной записи. */
    static Component[] draw(GuiGraphics g, Font font, Journal d, int scroll, int cx, int cy) {
        int x = JournalLayout.LX, y0 = JournalLayout.LY, w = JournalLayout.LW, h = JournalLayout.LH;
        Paper.sheet(g, x, y0, w, h);
        Paper.label(g, font, "ВЕДОМОСТЬ", x + 5, y0 + 5);
        Paper.scaled(g, font, "штрафы, зарплаты,", x + 5, y0 + 14, 0.75f, JournalLayout.GRAY_INK);
        Paper.scaled(g, font, "траты", x + 5, y0 + 21, 0.75f, JournalLayout.GRAY_INK);
        g.fill(x + 4, y0 + 29, x + w - 4, y0 + 30, 0xFFB9A57A);

        if (d.log.isEmpty()) {
            Paper.scaled(g, font, "Записей пока нет.", x + 5, y0 + 36, 0.85f, JournalLayout.GRAY_INK);
            return null;
        }
        int rows = rows();
        int maxScroll = maxScroll(d);
        int start = Math.max(0, Math.min(scroll, maxScroll));
        Component[] tip = null;
        for (int i = 0; i < rows; i++) {
            int idx = start + i;
            if (idx >= d.log.size()) break;
            Journal.Entry e = d.log.get(idx);
            int y = y0 + 33 + i * 19;
            Paper.text(g, font, (e.amount > 0 ? "+" : "") + e.amount + " р.", x + 5, y,
                e.amount > 0 ? JournalLayout.GREEN_INK : JournalLayout.RED_INK);
            String day = "сут. " + e.day;
            Paper.scaled(g, font, day, x + w - 5 - (int) (font.width(day) * 0.75f), y + 1, 0.75f,
                JournalLayout.GRAY_INK);
            String shown = Paper.clip(font, e.text, w - 10, 0.9f);
            Paper.scaled(g, font, shown, x + 5, y + 9, 0.9f, JournalLayout.INK);
            g.fill(x + 4, y + 18, x + w - 4, y + 19, 0x22000000);
            if (!shown.equals(e.text) && JournalLayout.in(cx, cy, x, y, w, 19)) tip = new Component[]{Component.literal(e.text)};
        }
        if (maxScroll > 0) {
            int trackH = h - 38;
            int barH = Math.max(10, trackH * rows / d.log.size());
            int barY = y0 + 33 + (trackH - barH) * start / maxScroll;
            g.fill(x + w - 3, y0 + 33, x + w - 1, y0 + 33 + trackH, 0x22000000);
            g.fill(x + w - 3, barY, x + w - 1, barY + barH, 0xFF8C6A3F);
        }
        return tip;
    }
}
