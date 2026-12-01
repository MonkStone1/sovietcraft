package ru.sovietcraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Кисти «Личного дела»: лист бумаги, фотобумага, папка и масштабированный текст. */
final class Paper {
    // текстуры бумаги/фотобумаги/наклейки (генерируются gen_paper.py)
    static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/paper.png");
    static final ResourceLocation PHOTO = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/photo.png");
    static final ResourceLocation LABEL = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/label.png");
    static final ResourceLocation FOLDER = ResourceLocation.fromNamespaceAndPath("sovietcraft", "textures/gui/folder.png");
    static final int FOLDER_W = 256, FOLDER_H = 256;
    static final int PAPER_W = 1024, PAPER_H = 512;
    static final int PHOTO_W = 124, PHOTO_H = 156;
    static final int LABEL_W = 192, LABEL_H = 24;

    private Paper() { }

    /** Кусок бумаги под модуль: тень, текстура со своим сдвигом UV и лёгкий кант. */
    static void sheet(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x66000000);
        int uw = Math.min(w, PAPER_W), vh = Math.min(h, PAPER_H);
        int u = Math.floorMod(x * 7, Math.max(1, PAPER_W - uw));
        int v = Math.floorMod(y * 13, Math.max(1, PAPER_H - vh));
        RenderSystem.enableBlend();
        g.blit(PAPER, x, y, w, h, u, v, uw, vh, PAPER_W, PAPER_H);
        g.fill(x, y, x + w, y + 1, 0x33FFFAEC);
        g.fill(x, y + h - 1, x + w, y + h, 0x33B9A57A);
    }

    /** Фотобумага для портрета. */
    static void photo(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x66000000);
        RenderSystem.enableBlend();
        g.blit(PHOTO, x, y, w, h, 0f, 0f, PHOTO_W, PHOTO_H, PHOTO_W, PHOTO_H);
    }

    static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
        g.drawString(font, s, x, y, color, false);
    }

    static void scaled(GuiGraphics g, Font font, String s, int x, int y, float k, int color) {
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale(k, k, 1f);
        g.drawString(font, s, 0, 0, color, false);
        ps.popPose();
    }

    static void centered(GuiGraphics g, Font font, String s, int centerX, int y, float k, int color) {
        scaled(g, font, s, centerX - (int) (font.width(s) * k / 2f), y, k, color);
    }

    /** Заголовок модуля: мелкий красный капс. */
    static void label(GuiGraphics g, Font font, String s, int x, int y) {
        scaled(g, font, s, x, y, 0.75f, JournalLayout.RED_INK);
    }

    /** Выводит абзац с переносом; возвращает число нарисованных строк. */
    static int wrapped(GuiGraphics g, Font font, String s, int x, int y, int w, float k, int color, int maxLines) {
        if (s == null || s.isEmpty() || maxLines <= 0) return 0;
        List<FormattedCharSequence> lines = font.split(Component.literal(s), (int) (w / k));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(x, y, 0);
        ps.scale(k, k, 1f);
        int n = 0;
        for (FormattedCharSequence l : lines) {
            if (n >= maxLines) break;
            g.drawString(font, l, 0, n * 9, color, false);
            n++;
        }
        ps.popPose();
        return n;
    }

    /** Обрезает строку по ширине модуля с многоточием. */
    static String clip(Font font, String s, int wPx, float k) {
        int max = (int) (wPx / k);
        if (font.width(s) <= max) return s;
        return font.plainSubstrByWidth(s, max - font.width("…")) + "…";
    }

    /** Числа в русской записи: 12 345. */
    static String num(int n) {
        return String.format("%,d", n).replace(',', ' ');
    }

    /** Сама папка: картон с кромками. */
    static void folder(GuiGraphics g, int w, int h) {
        RenderSystem.enableBlend();
        g.blit(FOLDER, 0, 0, w, h, 0, 0, FOLDER_W, FOLDER_H, FOLDER_W, FOLDER_H);
        g.fill(0, 0, w, 3, 0x33D8B574);
        g.fill(0, h - 4, w, h, 0x66A97F42);
        g.fill(0, 0, 3, h, 0x22806A4A);
        g.fill(w - 3, 0, w, h, 0x22806A4A);
    }
}
