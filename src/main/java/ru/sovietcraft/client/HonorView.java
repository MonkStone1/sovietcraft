package ru.sovietcraft.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import ru.sovietcraft.ui.Journal;

/** Вторая страница папки: доска почёта, транспорт и кампании. */
final class HonorView {
    private HonorView() { }

    static void draw(GuiGraphics g, Font font, Journal d) {
        Paper.sheet(g, 100, 6, 282, 150);
        Paper.label(g, font, "ДОСКА ПОЧЁТА", 105, 10);
        Paper.scaled(g, font, "лучшие по партийному рейтингу", 105, 20, 0.75f, JournalLayout.GRAY_INK);
        g.fill(104, 30, 378, 31, 0xFFB9A57A);
        if (d.honor.isEmpty()) {
            Paper.scaled(g, font, "Пока никто не отличился.", 105, 40, 0.9f, JournalLayout.GRAY_INK);
        }
        for (int i = 0; i < d.honor.size(); i++) {
            Journal.Honor h = d.honor.get(i);
            int y = 38 + i * 22;
            Paper.scaled(g, font, h.place + ".", 106, y + 2, 1.1f, JournalLayout.RED_INK);
            Paper.scaled(g, font, Paper.clip(font, h.name, 150, 1f), 122, y, 1f, JournalLayout.INK);
            Paper.scaled(g, font, String.valueOf(h.rating), 300, y, 1f,
                h.rating < 0 ? JournalLayout.RED_INK : JournalLayout.GREEN_INK);
            Paper.scaled(g, font, Paper.clip(font, h.rank, 70, 0.75f), 322, y + 1, 0.75f, JournalLayout.GRAY_INK);
            g.fill(104, y + 18, 378, y + 19, 0x22000000);
        }
        Paper.sheet(g, 100, 160, 282, 52);
        Paper.label(g, font, "ТРАНСПОРТ И КАМПАНИИ", 105, 164);
        int y = 176;
        for (String line : d.transport) {
            y += Paper.wrapped(g, font, line, 105, y, 272, 0.85f, JournalLayout.INK, 2) * 8 + 1;
        }
        Paper.wrapped(g, font, d.campaign, 105, y, 272, 0.85f, JournalLayout.RED_INK, 2);
    }
}
