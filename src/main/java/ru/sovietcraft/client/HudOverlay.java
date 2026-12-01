package ru.sovietcraft.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import ru.sovietcraft.ui.RatingLabel;

/** Небольшая панель в левом верхнем углу: рубли, талоны, рейтинг, должность. */
final class HudOverlay {
    static void render(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!ClientState.known || !ClientState.hudVisible || mc.player == null || mc.options.hideGui) return;
        Font f = mc.font;

        String[] lines = {
            "Рублей: " + ClientState.rubles,
            "Талонов: " + ClientState.talons,
            "Рейтинг: " + ClientState.rating + " (" + RatingLabel.rank(ClientState.rating) + ")",
            "Должность: " + ClientState.job
        };
        int w = 0;
        for (String l : lines) w = Math.max(w, f.width(l));
        int h = lines.length * 10 + 4;

        g.fill(2, 2, 2 + w + 8, 2 + h, 0x90000000);
        g.fill(2, 2, 4, 2 + h, 0xFFD4AF37);
        int y = 5;
        int[] colors = { 0xFFF2C94C, 0xFFEADFB9, 0xFFFFFFFF, 0xFFB7D7FF };
        for (int i = 0; i < lines.length; i++) {
            g.drawString(f, lines[i], 8, y, colors[i], true);
            y += 10;
        }
    }
}
