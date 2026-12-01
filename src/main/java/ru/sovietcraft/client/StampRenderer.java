package ru.sovietcraft.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Круглая печать «ЗАВЕРЕНО»: цвет и слово зависят от партийного рейтинга. */
final class StampRenderer {
    /** Центр печати в координатах холста. */
    private static final int X = 419, Y = 214;
    private static final String[] STAR = { "...#...", "..###..", "#######", ".#####.", "..###..", ".##.##.", ".#...#." };

    private StampRenderer() { }

    static int color(int rating) {
        return rating < 0 ? 0xCCB3261E : rating >= 80 ? 0xCC9A6A00 : 0xCC1F3A8A;
    }

    static String word(int rating) {
        return rating < 0 ? "НАДЗОР" : rating >= 80 ? "ОБРАЗЦОВЫЙ" : "ЗАВЕРЕНО";
    }

    /** @param phase 0 — печати ещё нет, 1 — уже стоит на месте (упругий отскок 1.45 → 1.0). */
    static void draw(GuiGraphics g, Font font, int rating, float phase) {
        int color = color(rating);
        String word = word(rating);
        float bounce = phase >= 1f ? 1f : 1f + 0.45f * (1f - phase) * (1f - phase);
        float rot = -14f + (phase >= 1f ? 0f : 6f * (1f - phase) * (float) Math.sin(phase * 20.0));
        PoseStack ps = g.pose();
        ps.pushPose();
        ps.translate(X, Y, 0);
        ps.mulPose(Axis.ZP.rotationDegrees(rot));
        ps.scale(bounce, bounce, 1f);
        ring(g, 0, 0, 26, 24, color);
        ring(g, 0, 0, 20, 19, color);
        Paper.centered(g, font, "СССР", 0, -15, 0.8f, color);
        for (int j = 0; j < 7; j++)
            for (int i = 0; i < 7; i++)
                if (STAR[j].charAt(i) == '#') g.fill(-7 + i * 2, -9 + j * 2, -5 + i * 2, -7 + j * 2, color);
        Paper.centered(g, font, word, 0, 6, word.length() > 8 ? 0.6f : 0.8f, color);
        ps.popPose();
    }

    private static void ring(GuiGraphics g, int x, int y, int rOut, int rIn, int color) {
        for (int dy = -rOut; dy <= rOut; dy++) {
            int xo = (int) Math.round(Math.sqrt((double) rOut * rOut - (double) dy * dy));
            if (Math.abs(dy) <= rIn) {
                int xi = (int) Math.round(Math.sqrt((double) rIn * rIn - (double) dy * dy));
                g.fill(x - xo, y + dy, x - xi, y + dy + 1, color);
                g.fill(x + xi, y + dy, x + xo, y + dy + 1, color);
            } else {
                g.fill(x - xo, y + dy, x + xo, y + dy + 1, color);
            }
        }
    }
}
