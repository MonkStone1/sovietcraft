package ru.sovietcraft.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import ru.sovietcraft.ui.Journal;

/** Портрет в фотоуголке: один из пяти видов по партийному рейтингу. */
final class PortraitRenderer {
    private static final int SKIN_TONE = JournalLayout.SKIN_TONE;
    /** Роспись звезды на ушанке: 7×7, '#' — красная клетка. */
    private static final String[] STAR = { "...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#." };

    private PortraitRenderer() { }

    static void draw(GuiGraphics g, Font font, Journal d, int x, int y, int w, int h) {
        ResourceLocation t = skin();
        if (d.rating <= -30) prison(g, font, d, t, x, y, w, h);
        else if (d.rating < 0) scared(g, t, x, y, w, h);
        else if (d.rating < 30) neutral(g, t, x, y, w, h);
        else if (d.rating < 80) profile(g, t, x, y, w, h);
        else bust(g, font, d, t, x, y, w, h);
    }

    private static ResourceLocation skin() {
        Minecraft mc = Minecraft.getInstance();
        try {
            if (mc.player != null) return mc.player.getSkin().texture();
        } catch (RuntimeException ignored) { }
        return ResourceLocation.withDefaultNamespace("textures/entity/player/wide/steve.png");
    }

    private static void face(GuiGraphics g, ResourceLocation t, int x, int y, int s, boolean hat) {
        RenderSystem.enableBlend();
        g.blit(t, x, y, s, s, 8f, 8f, 8, 8, 64, 64);
        if (hat) g.blit(t, x, y, s, s, 40f, 8f, 8, 8, 64, 64);
    }

    /** ≤ −30: силуэт за решёткой, табличка с номером дела (намёк на ссылку). */
    private static void prison(GuiGraphics g, Font font, Journal d, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFF84848E, 0xFF4A4A54);
        g.setColor(0.03f, 0.03f, 0.04f, 1f);
        face(g, t, x + 14, y + 10, 28, true);
        g.setColor(1f, 1f, 1f, 1f);
        g.fill(x + 22, y + 36, x + 34, y + 42, 0xFF0C0C0E);
        g.fill(x + 8, y + 42, x + w - 8, y + h, 0xFF0C0C0E);
        for (int bx = x + 3; bx < x + w; bx += 9) {
            g.fill(bx, y, bx + 3, y + h, 0xFF7C7C86);
            g.fill(bx, y, bx + 1, y + h, 0xFFB4B4BE);
        }
        g.fill(x, y + 5, x + w, y + 8, 0xFF6A6A74);
        g.fill(x, y + h - 24, x + w, y + h - 21, 0xFF6A6A74);
        g.fill(x + 8, y + h - 16, x + w - 8, y + h - 3, 0xFFEDEDED);
        g.fill(x + 8, y + h - 16, x + w - 8, y + h - 15, 0xFF555555);
        Paper.centered(g, font, "№ " + d.caseNo, x + w / 2, y + h - 12, 0.9f, JournalLayout.INK);
    }

    /** −29…−1: испуганное лицо, косящий глаз (ожидание обыска). */
    private static void scared(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFDDE3D6, 0xFFBFC8B8);
        g.fill(x + 6, y + 46, x + w - 6, y + h, 0xFF59606B);
        g.fill(x + 22, y + 42, x + 34, y + 47, SKIN_TONE);
        int fx = x + 12, fy = y + 10;
        face(g, t, fx, fy, 32, true);
        int brow = 0xFF3B2A1A;
        g.fill(fx + 3, fy + 13, fx + 13, fy + 14, brow);                   // левый глаз: широко раскрыт
        g.fill(fx + 3, fy + 14, fx + 13, fy + 22, 0xFFFFFFFF);
        g.fill(fx + 9, fy + 16, fx + 13, fy + 20, 0xFF1B1B2A);             // зрачок смотрит в сторону
        g.fill(fx + 19, fy + 17, fx + 29, fy + 20, brow);                  // правый глаз: прищурен
        g.fill(fx + 20, fy + 18, fx + 28, fy + 19, 0xFFFFFFFF);
        g.fill(fx + 26, fy + 18, fx + 28, fy + 19, 0xFF1B1B2A);
        g.fill(fx + 3, fy + 10, fx + 8, fy + 12, brow);                    // брови «домиком»
        g.fill(fx + 8, fy + 8, fx + 13, fy + 10, brow);
        g.fill(fx + 19, fy + 8, fx + 24, fy + 10, brow);
        g.fill(fx + 24, fy + 10, fx + 29, fy + 12, brow);
        g.fill(fx + 11, fy + 24, fx + 21, fy + 30, 0xFF3A1010);            // открытый рот
        g.fill(fx + 13, fy + 27, fx + 19, fy + 30, 0xFF9C3A3A);
        g.fill(fx + 33, fy + 6, fx + 36, fy + 11, 0xFF7EC8FF);             // капля пота
        g.fill(fx + 34, fy + 4, fx + 35, fy + 6, 0xFF7EC8FF);
    }

    /** 0…29: обычная физиономия в ушанке. */
    private static void neutral(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFE8DDBA, 0xFFD2C49A);
        g.fill(x + 6, y + 50, x + w - 6, y + h, 0xFF4E5B45);
        g.fill(x + 22, y + 46, x + 34, y + 51, SKIN_TONE);
        int fx = x + 12, fy = y + 16;
        face(g, t, fx, fy, 32, false);
        int fur = 0xFF74665A, light = 0xFF93857A, dark = 0xFF52463C;
        g.fill(fx - 3, fy - 9, fx + 35, fy + 3, fur);
        g.fill(fx - 3, fy + 3, fx + 35, fy + 6, light);
        g.fill(fx - 4, fy + 3, fx + 2, fy + 22, fur);
        g.fill(fx - 4, fy + 20, fx + 2, fy + 24, dark);
        g.fill(fx + 30, fy + 3, fx + 36, fy + 22, fur);
        g.fill(fx + 30, fy + 20, fx + 36, fy + 24, dark);
        g.fill(fx + 2, fy - 11, fx + 30, fy - 9, light);
        for (int j = 0; j < 7; j++)
            for (int i = 0; i < 7; i++)
                if (STAR[j].charAt(i) == '#') g.fill(fx + 13 + i, fy - 8 + j, fx + 14 + i, fy - 7 + j, 0xFFC8102E);
    }

    /** 30…79: строгий профиль в костюме, взгляд в светлое будущее. */
    private static void profile(GuiGraphics g, ResourceLocation t, int x, int y, int w, int h) {
        g.fillGradient(x, y, x + w, y + h, 0xFFFFF6C8, 0xFFFFD98A);
        int sx = x + w - 12, sy = y + 12;                                   // солнце и лучи
        for (int dy = -6; dy <= 6; dy++) {
            int dx = (int) Math.round(Math.sqrt(36.0 - dy * dy));
            g.fill(sx - dx, sy + dy, sx + dx, sy + dy + 1, 0xFFFFE066);
        }
        int ray = 0xFFFFD23F;
        g.fill(sx + 9, sy, sx + 14, sy + 1, ray);
        g.fill(sx - 14, sy, sx - 9, sy + 1, ray);
        g.fill(sx, sy + 9, sx + 1, sy + 14, ray);
        g.fill(sx, sy - 14, sx + 1, sy - 9, ray);
        for (int i = 0; i < 4; i++) {
            g.fill(sx + 7 + i, sy + 7 + i, sx + 8 + i, sy + 8 + i, ray);
            g.fill(sx - 8 - i, sy + 7 + i, sx - 7 - i, sy + 8 + i, ray);
            g.fill(sx + 7 + i, sy - 8 - i, sx + 8 + i, sy - 7 - i, ray);
            g.fill(sx - 8 - i, sy - 8 - i, sx - 7 - i, sy - 7 - i, ray);
        }
        g.fill(x + 20, y + 42, x + 30, y + 47, SKIN_TONE);                  // шея
        g.fill(x + 2, y + 46, x + w - 2, y + h, 0xFF2C3650);                // костюм
        g.fill(x + 17, y + 46, x + 27, y + h, 0xFF3A4766);
        g.fill(x + 29, y + 46, x + 39, y + h, 0xFF3A4766);
        g.fill(x + 24, y + 46, x + 32, y + 58, 0xFFF4F4F4);                 // рубашка
        g.fill(x + 27, y + 47, x + 29, y + 66, 0xFFC8102E);                 // галстук
        g.fill(x + 26, y + 46, x + 30, y + 50, 0xFFA00D24);
        g.fill(x + 14, y + 54, x + 17, y + 57, 0xFFC8102E);                 // значок
        g.fill(x + 15, y + 55, x + 16, y + 56, 0xFFF2C94C);
        RenderSystem.enableBlend();                                         // голова в профиль, лицом вправо
        g.blit(t, x + 9, y + 14, 30, 30, 0f, 8f, 8, 8, 64, 64);
        g.blit(t, x + 9, y + 14, 30, 30, 32f, 8f, 8, 8, 64, 64);
    }

    /** ≥ 80: бронзовый (или золотой, от 150) бюст на постаменте. */
    private static void bust(GuiGraphics g, Font font, Journal d, ResourceLocation t, int x, int y, int w, int h) {
        boolean gold = d.rating >= 150;
        float r = gold ? 1.0f : 0.80f, gr = gold ? 0.84f : 0.50f, b = gold ? 0.32f : 0.25f;
        int overlay = gold ? 0x55F2C230 : 0x55B8733A;
        int m1 = gold ? 0xFFE0A82A : 0xFFB8733A, m2 = gold ? 0xFFB5841A : 0xFF8A5226;

        g.fillGradient(x, y, x + w, y + h, 0xFF4A3030, 0xFF1E1414);
        g.fill(x + 6, y + h - 22, x + w - 6, y + h, 0xFF8E8E96);            // постамент
        g.fill(x + 6, y + h - 22, x + w - 6, y + h - 20, 0xFFB5B5BD);
        g.fill(x + 14, y + h - 16, x + w - 14, y + h - 6, gold ? 0xFFD4A017 : 0xFF9A6A3A);
        Paper.centered(g, font, "№ " + d.caseNo, x + w / 2, y + h - 13, 0.8f, JournalLayout.INK);
        g.fill(x + 10, y + h - 26, x + w - 10, y + h - 22, 0xFF6E6E76);

        int fx = x + 15, fy = y + 6;
        g.fill(fx + 8, fy + 26, fx + 18, fy + 31, m2);                      // шея
        for (int i = 0; i < 10; i++) {                                      // плечи
            int e = Math.min(i * 2, 18);
            g.fill(fx + 8 - e, fy + 30 + i, fx + 18 + e, fy + 31 + i, i < 5 ? m1 : m2);
        }
        g.setColor(r, gr, b, 1f);
        face(g, t, fx, fy, 26, false);
        g.setColor(1f, 1f, 1f, 1f);
        g.fill(fx, fy, fx + 26, fy + 26, overlay);
        g.fill(fx + 3, fy + 3, fx + 6, fy + 22, 0x55FFFFFF);
    }
}
