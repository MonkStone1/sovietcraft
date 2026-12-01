package ru.sovietcraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import ru.sovietcraft.ui.Journal;

/** Награды: сетка 8×2 медалей с прогрессом и страницами. */
final class MedalGrid {
    private MedalGrid() { }

    static int pages(Journal d) {
        return Math.max(1, (d.medals.size() + JournalLayout.MEDALS_PER_PAGE - 1) / JournalLayout.MEDALS_PER_PAGE);
    }

    /** Рисует страницу медалей; возвращает подсказку по медали под курсором. */
    static Component[] draw(GuiGraphics g, Font font, Journal d, int page, int cx, int cy) {
        int x0 = JournalLayout.MX, y0 = JournalLayout.MY, w = JournalLayout.MW, h = JournalLayout.MH;
        Paper.sheet(g, x0, y0, w, h);
        int pages = pages(d);
        int shown = Math.floorMod(page, pages);
        Paper.label(g, font, "НАГРАДЫ" + (pages > 1 ? " " + (shown + 1) + "/" + pages : ""), x0 + 5, y0 + 4);
        int got = 0;
        for (Journal.Medal m : d.medals) if (m.earned) got++;
        String cnt = "получено " + got + " из " + d.medals.size();
        Paper.scaled(g, font, cnt, x0 + w - 5 - (int) (font.width(cnt) * 0.75f), y0 + 4, 0.75f,
            JournalLayout.GRAY_INK);

        RenderSystem.enableBlend();
        Component[] tip = null;
        int from = shown * JournalLayout.MEDALS_PER_PAGE;
        for (int i = 0; i < JournalLayout.MEDALS_PER_PAGE; i++) {
            int idx = from + i;
            if (idx >= d.medals.size()) break;
            Journal.Medal m = d.medals.get(idx);
            int x = x0 + 6 + (i % 8) * 34, y = y0 + 12 + (i / 8) * 37;
            ResourceLocation tex = ResourceLocation.fromNamespaceAndPath("sovietcraft",
                "textures/gui/medals/" + m.id + (m.earned ? "" : "_off") + ".png");
            boolean hover = JournalLayout.in(cx, cy, x - 1, y - 1, 34, 38);
            if (hover) g.fill(x - 1, y - 1, x + 33, y + 37, 0x22000000);
            g.blit(tex, x, y, 32, 32, 0f, 0f, 32, 32, 32, 32);

            int bw = 28;
            g.fill(x + 2, y + 33, x + 2 + bw, y + 36, 0xFFCDBF9C);
            float t = m.goal <= 0 ? 0f : Math.min(1f, m.progress / (float) m.goal);
            g.fill(x + 2, y + 33, x + 2 + (int) (bw * t), y + 36, m.earned ? 0xFF4E9A3A : 0xFF8A93B0);

            if (hover) {
                tip = new Component[]{
                    Component.literal(m.title).withStyle(m.earned ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                    Component.literal(m.desc).withStyle(ChatFormatting.WHITE),
                    Component.literal("Прогресс: " + m.progress + " / " + m.goal).withStyle(ChatFormatting.YELLOW),
                    Component.literal(m.earned ? "Получена" : "Не получена")
                        .withStyle(m.earned ? ChatFormatting.GREEN : ChatFormatting.RED)
                };
            }
        }
        return tip;
    }

    /** Клик по шапке модуля перелистывает страницы. */
    static boolean hitsHeader(int cx, int cy) {
        return JournalLayout.in(cx, cy, JournalLayout.MX, JournalLayout.MY, JournalLayout.MW, 12);
    }

    static int nextPage(Journal d, int page, int step) {
        return Math.floorMod(page + step, pages(d));
    }
}
