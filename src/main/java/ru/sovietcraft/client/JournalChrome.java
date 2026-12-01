package ru.sovietcraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import ru.sovietcraft.ui.Journal;

/** Обложка «Личного дела»: папка, вкладки, наклейка с номером и правая колонка. */
final class JournalChrome {
    private JournalChrome() { }

    static void folder(GuiGraphics g) {
        Paper.folder(g, JournalLayout.CW, JournalLayout.CH);
    }

    /** Вкладки «Досье» и «Почёт» на верхней кромке папки. */
    static void tabs(GuiGraphics g, Font font, int page, int cx, int cy) {
        int x = JournalLayout.TAB_X, y = JournalLayout.TAB_Y, w = JournalLayout.TAB_W, h = JournalLayout.TAB_H;
        tab(g, font, x, y, w, h, "ДОСЬЕ", page == 0, cx, cy);
        tab(g, font, x + w + 4, y, w, h, "ПОЧЁТ", page == 1, cx, cy);
    }

    private static void tab(GuiGraphics g, Font font, int x, int y, int w, int h, String text, boolean active,
                            int cx, int cy) {
        boolean hover = JournalLayout.in(cx, cy, x, y, w, h);
        g.fill(x, y, x + w, y + h, active ? 0xFFE6D6AA : hover ? 0xFFF3E9D0 : 0xFFDCC79A);
        g.fill(x, y, x + w, y + 1, 0xFF6A4A20);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF6A4A20);
        g.fill(x, y, x + 1, y + h, 0xFF6A4A20);
        g.fill(x + w - 1, y, x + w, y + h, 0xFF6A4A20);
        Paper.centered(g, font, text, x + w / 2, y + 2, 0.8f,
            active ? JournalLayout.RED_INK : JournalLayout.GRAY_INK);
    }

    /** Наклейка «ДЕЛО № …» внизу папки. */
    static void sticker(GuiGraphics g, Font font, Journal d) {
        int w = 96, x = (JournalLayout.CW - w) / 2, y = 245;
        RenderSystem.enableBlend();
        g.blit(Paper.LABEL, x, y, w, 12, 0f, 0f, Paper.LABEL_W, Paper.LABEL_H, Paper.LABEL_W, Paper.LABEL_H);
        Paper.centered(g, font, "ДЕЛО № " + d.caseNo, JournalLayout.CW / 2, y + 2, 0.95f, JournalLayout.INK);
    }

    /** Правый столбец: фото, скрепка, ник и кнопки «Скрыть»/«Закрыть». */
    static Component[] rightColumn(GuiGraphics g, Font font, Journal d, int cx, int cy) {
        Paper.photo(g, JournalLayout.PRX, JournalLayout.PRY, JournalLayout.PRW, JournalLayout.PRH);
        PortraitRenderer.draw(g, font, d, JournalLayout.PRX + 3, JournalLayout.PRY + 3,
            JournalLayout.PRW - 6, JournalLayout.PRH - 6);
        g.fill(JournalLayout.PRX + 8, JournalLayout.PRY - 2, JournalLayout.PRX + 11, JournalLayout.PRY + 9,
            0xFF8E959E);      // скрепка
        g.fill(JournalLayout.PRX + 9, JournalLayout.PRY, JournalLayout.PRX + 10, JournalLayout.PRY + 7, 0xFFC9CED6);

        Paper.sheet(g, JournalLayout.NNX, JournalLayout.NNY, JournalLayout.NNW, JournalLayout.NNH);
        float k = Math.min(1f, (JournalLayout.NNW - 8f) / Math.max(1, font.width(d.name)));
        Paper.centered(g, font, d.name, JournalLayout.NNX + JournalLayout.NNW / 2,
            JournalLayout.NNY + 4 + (int) ((1f - k) * 4), k, JournalLayout.INK);

        boolean hoverHud = JournalLayout.in(cx, cy, JournalLayout.BTX, JournalLayout.BTY,
            JournalLayout.BTW, JournalLayout.BTH);
        button(g, font, JournalLayout.BTX, JournalLayout.BTY, JournalLayout.BTW, JournalLayout.BTH,
            ClientState.hudVisible ? "Скрыть" : "Показать", hoverHud);
        boolean hoverClose = JournalLayout.in(cx, cy, JournalLayout.CBX, JournalLayout.CBY,
            JournalLayout.CBW, JournalLayout.CBH);
        button(g, font, JournalLayout.CBX, JournalLayout.CBY, JournalLayout.CBW, JournalLayout.CBH,
            "Закрыть", hoverClose);

        if (hoverHud) {
            return new Component[]{
                Component.literal("Панель на экране (HUD)").withStyle(ChatFormatting.GOLD),
                Component.literal(ClientState.hudVisible ? "Нажмите, чтобы скрыть" : "Нажмите, чтобы показать")
                    .withStyle(ChatFormatting.GRAY)
            };
        }
        if (hoverClose) {
            return new Component[]{Component.literal("Закрыть личное дело (J / Esc)").withStyle(ChatFormatting.GRAY)};
        }
        return null;
    }

    private static void button(GuiGraphics g, Font font, int x, int y, int w, int h, String text, boolean hover) {
        g.fill(x, y, x + w, y + h, hover ? 0xFFE6D6AA : 0xFFF3E9D0);
        g.fill(x, y, x + w, y + 1, 0xFF6A4A20);
        g.fill(x, y + h - 1, x + w, y + h, 0xFF6A4A20);
        g.fill(x, y, x + 1, y + h, 0xFF6A4A20);
        g.fill(x + w - 1, y, x + w, y + h, 0xFF6A4A20);
        Paper.centered(g, font, text, x + w / 2, y + 5, 1f, JournalLayout.INK);
    }
}
