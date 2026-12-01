package ru.sovietcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import ru.sovietcraft.ui.Journal;

import java.util.ArrayList;
import java.util.List;

/** Зачётка: список конспектов, всплывающее окно с текстом и его прокрутка. */
final class NotesView {
    private static final int LIST_STEP = 13;
    private static final int OVERLAY_X = 56, OVERLAY_Y = 20, OVERLAY_W = 344, OVERLAY_H = 218;

    private NotesView() { }

    /** Сколько строк конспектов видно в модуле. */
    static int visibleRows() {
        return (JournalLayout.NH - 18) / LIST_STEP;
    }

    static int maxScroll(Journal d) {
        return Math.max(0, d.notes.size() - visibleRows());
    }

    /** Рисует список конспектов; возвращает подсказку по строке под курсором. */
    static Component[] draw(GuiGraphics g, Font font, Journal d, int scroll, int cx, int cy) {
        int x = JournalLayout.NX, y0 = JournalLayout.NY, w = JournalLayout.NW, h = JournalLayout.NH;
        Paper.sheet(g, x, y0, w, h);
        Paper.label(g, font, "ЗАЧЁТКА", x + 5, y0 + 4);
        int visible = visibleRows();
        int start = Math.max(0, Math.min(scroll, maxScroll(d)));
        Component[] tip = null;
        for (int i = 0; i < visible; i++) {
            int idx = start + i;
            if (idx >= d.notes.size()) break;
            Journal.Note n = d.notes.get(idx);
            int y = y0 + 16 + i * LIST_STEP;
            boolean hover = JournalLayout.in(cx, cy, x + 2, y - 2, w - 4, LIST_STEP);
            if (hover && n.status > 0) g.fill(x + 2, y - 2, x + w - 2, y + 11, 0x22000000);
            int sq = n.status == 2 ? 0xFF4E9A3A : n.status == 1 ? 0xFFC9A227 : 0xFFA9A18A;
            g.fill(x + 6, y + 1, x + 11, y + 6, sq);
            Paper.scaled(g, font, Paper.clip(font, n.shortTitle, w - 20, 0.9f), x + 15, y + 1, 0.9f,
                n.status > 0 ? JournalLayout.INK : JournalLayout.GRAY_INK);
            if (hover) {
                tip = new Component[]{
                    Component.literal(n.title).withStyle(ChatFormatting.GOLD),
                    Component.literal(n.status == 2 ? "Зачёт стоит" : n.status == 1 ? "Изучается сейчас" : "Ещё не открыт")
                        .withStyle(n.status > 0 ? ChatFormatting.GREEN : ChatFormatting.RED),
                    Component.literal(n.status > 0 ? "Нажмите, чтобы прочитать" : "").withStyle(ChatFormatting.GRAY)
                };
            }
        }
        return tip;
    }

    /** Клик по строке списка: индекс конспекта или −1. */
    static int hitRow(Journal d, int scroll, int cx, int cy) {
        int visible = visibleRows();
        int start = Math.max(0, Math.min(scroll, maxScroll(d)));
        for (int i = 0; i < visible; i++) {
            int idx = start + i;
            if (idx >= d.notes.size()) break;
            int y = JournalLayout.NY + 16 + i * LIST_STEP;
            if (d.notes.get(idx).status > 0
                && JournalLayout.in(cx, cy, JournalLayout.NX + 2, y - 2, JournalLayout.NW - 4, LIST_STEP)) {
                return idx;
            }
        }
        return -1;
    }

    /** Строки конспекта с переносами; пустая строка источника — пустая строка вывода. */
    static List<FormattedCharSequence> bodyLines(Font font, Journal.Note n, int maxW) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (int i = 0; i < n.lines.size(); i++) {
            String line = n.lines.get(i);
            if (line == null || line.isBlank()) {
                out.add(FormattedCharSequence.EMPTY);
            } else {
                out.addAll(font.split(Component.literal(line), maxW));
            }
            if (i + 1 < n.lines.size()) out.add(FormattedCharSequence.EMPTY);
        }
        return out;
    }

    /** Сколько строк текста помещается в окно конспекта. */
    static int overlayRows() {
        return (OVERLAY_H - 36 - 18) / 9;
    }

    static int textMaxScroll(Font font, Journal.Note n) {
        return Math.max(0, bodyLines(font, n, OVERLAY_W - 34).size() - overlayRows());
    }

    /** Всплывающее окно конспекта поверх папки. */
    static void drawOverlay(GuiGraphics g, Font font, Journal.Note n, int textScroll) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(0, 0, 500);
        g.fill(0, 0, JournalLayout.CW, JournalLayout.CH, 0xB0000000);
        int x = OVERLAY_X, y = OVERLAY_Y, w = OVERLAY_W, h = OVERLAY_H;
        Paper.sheet(g, x, y, w, h);
        Paper.scaled(g, font, n.title, x + 12, y + 10, 1.3f, JournalLayout.RED_INK);
        g.fill(x + 10, y + 28, x + w - 10, y + 29, 0xFFB9A57A);
        List<FormattedCharSequence> all = bodyLines(font, n, w - 34);
        int topY = y + 36;
        int visibleRows = overlayRows();
        int maxScroll = Math.max(0, all.size() - visibleRows);
        int start = Math.max(0, Math.min(textScroll, maxScroll));
        int end = Math.min(all.size(), start + visibleRows);
        int yy = topY;
        for (int i = start; i < end; i++) {
            g.drawString(font, all.get(i), x + 14, yy, JournalLayout.INK, false);
            yy += 9;
        }
        if (maxScroll > 0) {
            int trackH = visibleRows * 9;
            int barX = x + w - 12;
            g.fill(barX, topY, barX + 3, topY + trackH, 0x337A6E5A);
            int barH = Math.max(10, trackH * visibleRows / all.size());
            int barY = topY + (trackH - barH) * start / maxScroll;
            g.fill(barX, barY, barX + 3, barY + barH, 0xFF7A6E5A);
        }
        String hint = maxScroll > 0 ? "Колёсико — листать · Нажмите, чтобы закрыть" : "Нажмите, чтобы закрыть";
        Paper.centered(g, font, hint, x + w / 2, y + h - 12, 0.85f, JournalLayout.GRAY_INK);
        ps.popPose();
    }
}
