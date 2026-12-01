package ru.sovietcraft.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.ui.Journal;

/** Модули первой страницы досье: баланс, репутация, пятилетка, учёба, купоны и прописка. */
final class DossierView {
    private DossierView() { }

    static void balance(GuiGraphics g, Font font, Journal d) {
        Paper.sheet(g, JournalLayout.BX, JournalLayout.BY, JournalLayout.BW, JournalLayout.BH);
        Paper.label(g, font, "БАЛАНС", JournalLayout.BX + 5, JournalLayout.BY + 4);
        Paper.scaled(g, font, Paper.num(d.rubles) + " р.", JournalLayout.BX + 6, JournalLayout.BY + 15, 1.5f,
            JournalLayout.INK);
        g.renderItem(new ItemStack(ModItems.RUBLE), JournalLayout.BX + JournalLayout.BW - 22, JournalLayout.BY + 14);
    }

    static int ratingColor(Journal d) {
        return d.rating < 0 ? JournalLayout.RED_INK
            : d.rating < 30 ? JournalLayout.INK
            : d.rating < 80 ? JournalLayout.GREEN_INK : 0xFF9A6A00;
    }

    /** Репутация: число, чин и шкала с метками; возвращает подсказку при наведении. */
    static Component[] reputation(GuiGraphics g, Font font, Journal d, int cx, int cy) {
        int x = JournalLayout.RX, y0 = JournalLayout.RY, w = JournalLayout.RW, h = JournalLayout.RH;
        Paper.sheet(g, x, y0, w, h);
        Paper.label(g, font, "РЕПУТАЦИЯ", x + 5, y0 + 4);
        String v = (d.rating > 0 ? "+" : "") + d.rating;
        Paper.scaled(g, font, v, x + 6, y0 + 13, 1.25f, ratingColor(d));
        int rx = x + 6 + (int) (font.width(v) * 1.25f) + 5;
        Paper.scaled(g, font, Paper.clip(font, d.rank, x + w - 5 - rx, 0.8f), rx, y0 + 15, 0.8f,
            JournalLayout.GRAY_INK);

        int bx = x + 6, bw = w - 12, by = y0 + 26;
        g.fill(bx, by, bx + bw, by + 4, 0xFFCDBF9C);
        float t = Math.max(0f, Math.min(1f, (d.rating + 60) / 220f));
        int color = d.rating < 0 ? 0xFFB3261E : d.rating < 30 ? 0xFFC9A227 : d.rating < 80 ? 0xFF4E9A3A : 0xFFD4A017;
        g.fill(bx, by, bx + (int) (bw * t), by + 4, color);
        for (int mark : new int[] { -30, 0, 30, 80 }) {
            int mxp = bx + (int) (bw * (mark + 60) / 220f);
            g.fill(mxp, by - 1, mxp + 1, by + 5, 0x88000000);
        }
        if (!JournalLayout.in(cx, cy, x, y0, w, h)) return null;
        return new Component[]{
            Component.literal("Партийный рейтинг: " + d.rating).withStyle(ChatFormatting.GOLD),
            Component.literal(d.rank).withStyle(ChatFormatting.WHITE),
            Component.literal("Метки: −30, 0, 30, 80").withStyle(ChatFormatting.GRAY)
        };
    }

    static void plan(GuiGraphics g, Font font, Journal d) {
        int x = JournalLayout.PX, y0 = JournalLayout.PY, w = JournalLayout.PW, h = JournalLayout.PH;
        Paper.sheet(g, x, y0, w, h);
        Paper.label(g, font, "ПЯТИЛЕТКА" + (d.planNo > 0 ? " №" + d.planNo : ""), x + 5, y0 + 4);
        Paper.wrapped(g, font, d.planTitle, x + 5, y0 + 14, w - 10, 0.9f, JournalLayout.INK, 2);

        int by = y0 + 34, bw = w - 10;
        g.fill(x + 5, by, x + 5 + bw, by + 8, 0xFFCDBF9C);
        if (d.planTarget > 0) {
            float t = Math.min(1f, d.planProgress / (float) d.planTarget);
            g.fill(x + 5, by, x + 5 + (int) (bw * t), by + 8, 0xFF4E9A3A);
            Paper.centered(g, font, d.planProgress + " / " + d.planTarget, x + w / 2, by + 1, 0.8f, JournalLayout.INK);
        }
        if (!d.planDays.isEmpty()) Paper.scaled(g, font, d.planDays, x + 5, y0 + 45, 0.9f, JournalLayout.INK);
        g.fill(x + 4, y0 + 56, x + w - 4, y0 + 57, 0xFFB9A57A);
        Paper.wrapped(g, font, d.subbotnik, x + 5, y0 + 60, w - 10, 0.85f, JournalLayout.RED_INK, 2);
    }

    static void education(GuiGraphics g, Font font, Journal d) {
        int x = JournalLayout.EX, y0 = JournalLayout.EY, w = JournalLayout.EW, h = JournalLayout.EH;
        Paper.sheet(g, x, y0, w, h);
        Paper.label(g, font, "ОБРАЗОВАНИЕ И РАБОТА", x + 5, y0 + 4);
        float k = 0.8f;
        int y = y0 + 14, left = (h - 16) / 8;
        for (String s : d.education) {
            int n = Paper.wrapped(g, font, s, x + 5, y, w - 10, k, JournalLayout.INK, left);
            y += n * 8;
            left -= n;
        }
        if (left > 0) {
            g.fill(x + 4, y + 1, x + w - 4, y + 2, 0xFFB9A57A);
            y += 4;
            left--;
        }
        for (String s : d.job) {
            int n = Paper.wrapped(g, font, s, x + 5, y, w - 10, k, JournalLayout.BLUE_INK, left);
            y += n * 8;
            left -= n;
        }
    }

    static void coupons(GuiGraphics g, Font font, Journal d) {
        int x = JournalLayout.KX, y0 = JournalLayout.KY;
        Paper.sheet(g, x, y0, JournalLayout.KW, JournalLayout.KH);
        Paper.label(g, font, "КУПОНЫ", x + 5, y0 + 3);
        coupon(g, font, ModItems.TALON, d.talons, x + 6);
        coupon(g, font, ModItems.TALON_GOODS, d.talonsGoods, x + 54);
        coupon(g, font, ModItems.TALON_TRANSPORT, d.talonsTransport, x + 102);
    }

    private static void coupon(GuiGraphics g, Font font, Item item, int n, int x) {
        g.renderItem(new ItemStack(item), x, JournalLayout.KY + 10);
        Paper.scaled(g, font, String.valueOf(n), x + 20, JournalLayout.KY + 14, 0.9f, JournalLayout.INK);
    }

    static void housing(GuiGraphics g, Font font, Journal d) {
        int x = JournalLayout.HX, y0 = JournalLayout.HY, w = JournalLayout.HW;
        Paper.sheet(g, x, y0, w, JournalLayout.HH);
        Paper.label(g, font, "ПРОПИСКА", x + 5, y0 + 4);
        if (!d.housing.isEmpty()) {
            Paper.scaled(g, font, Paper.clip(font, d.housing.get(0), w - 10, 0.85f), x + 5, y0 + 11, 0.85f,
                JournalLayout.INK);
        }
        if (d.housing.size() > 1) {
            Paper.scaled(g, font, Paper.clip(font, d.housing.get(1), w - 10, 0.75f), x + 5, y0 + 19, 0.75f,
                JournalLayout.GRAY_INK);
        }
    }
}
