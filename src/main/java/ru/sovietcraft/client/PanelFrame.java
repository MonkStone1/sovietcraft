package ru.sovietcraft.client;

import ru.sovietcraft.net.Net;
import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Panel;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Общая рамка панелей: бумага, шапка с названием, кнопки и отправка команд на сервер. */
final class PanelFrame {
    static final int PANEL_W = 300;
    /** Партии в домино нужно больше места по ширине: сукно и рука по 7 костей. */
    static final int DOMINO_PANEL_W = 340;
    private static final ResourceLocation PAPER = ResourceLocation.fromNamespaceAndPath("sovietcraft",
        "textures/gui/paper.png");
    private static final int PAPER_W = 1024, PAPER_H = 512;

    private PanelFrame() { }

    /** Высота шапки: название и, если есть, строка прогресса. */
    static int header(Panel panel) {
        return 28 + (panel.progress != null ? 12 : 0);
    }

    /** Кусок текстуры бумаги под окно: свой сдвиг UV, чтобы листы не повторялись. */
    static void sheet(GuiGraphics g, int x, int y, int w, int h) {
        int uw = Math.min(w, PAPER_W), vh = Math.min(h, PAPER_H);
        int u = Math.floorMod(x * 7, Math.max(1, PAPER_W - uw));
        int v = Math.floorMod(y * 13, Math.max(1, PAPER_H - vh));
        RenderSystem.enableBlend();
        g.blit(PAPER, x, y, w, h, u, v, uw, vh, PAPER_W, PAPER_H);
    }

    /** Золотая рамка, бумага, тонкая шапка, название и строка прогресса. */
    static void background(GuiGraphics g, Font font, Panel panel, int px, int py, int pw, int ph) {
        g.fill(px - 2, py - 2, px + pw + 2, py + ph + 2, 0xFFD4AF37);
        sheet(g, px, py, pw, ph);
        g.fill(px, py, px + pw, py + 22, 0x557A1A1F);
        int maxW = pw - 16;
        String title = panel.title == null ? "" : panel.title;
        int tw = font.width(title);
        if (tw <= maxW) {
            g.drawCenteredString(font, Component.literal(title), px + pw / 2, py + 7, 0xFF8C1C13);
        } else {
            float k = (float) maxW / tw;
            PoseStack ps = g.pose();
            ps.pushPose();
            ps.translate(px + pw / 2f, py + 7, 0);
            ps.scale(k, k, 1f);
            g.drawString(font, title, (int) (-tw / 2f), 0, 0xFF8C1C13, false);
            ps.popPose();
        }
        if (panel.progress != null) {
            PoseStack ps = g.pose();
            ps.pushPose();
            float k = 0.85f;
            int w0 = font.width(panel.progress);
            if (w0 * k > pw - 16) k = (pw - 16f) / w0;
            float w = w0 * k;
            ps.translate(px + pw / 2 - w / 2f, py + 26, 0);
            ps.scale(k, k, 1f);
            g.drawString(font, panel.progress, 0, 0, 0xFF7A6E5A, false);
            ps.popPose();
        }
    }

    /** Подпись кнопки не должна вылезать за её края: ужимаем с многоточием. */
    static String fit(Font font, String label, int maxW) {
        if (label == null) return "";
        if (font.width(label) <= maxW) return label;
        String ell = "…";
        String s = label;
        while (s.length() > 1 && font.width(s + ell) > maxW) s = s.substring(0, s.length() - 1);
        return s + ell;
    }

    /**
     * Кнопки панели: всегда внизу окна, ниже текста и списка игроков.
     * Возвращает виджеты — добавить их на экран должен вызывающий.
     */
    static List<Button> buttons(Font font, Panel panel, int px, int py, int pw, int ph,
                                int cols, int step, int buttonsH, Consumer<Panel.Btn> onPress) {
        List<Button> buttons = new ArrayList<>();
        int by = py + ph - DominoLayout.BOTTOM_PAD - buttonsH;
        int bw = cols == 1 ? pw - 40 : (pw - 50) / 2;
        for (int i = 0; i < panel.buttons.size(); i++) {
            Panel.Btn b = panel.buttons.get(i);
            int x = px + 20 + (i % cols) * (bw + 10);
            int y = by + (i / cols) * step;
            Button widget = Button.builder(Component.literal(fit(font, b.label, bw - 8)), btn -> onPress.accept(b))
                .bounds(x, y, bw, 20).build();
            widget.active = b.enabled;
            if (b.hint != null && !b.hint.isEmpty()) {
                widget.setTooltip(Tooltip.create(Component.literal(b.hint)));
            }
            buttons.add(widget);
        }
        return buttons;
    }

    /** Отправляет команду кнопки на сервер; true — после отправки окно надо закрыть. */
    static boolean press(Panel.Btn b) {
        Command command = Command.parse(b.action, b.arg == null ? "" : b.arg).orElse(null);
        if (command == null) return false;   // неизвестное действие игнорируем, как и сервер
        switch (command.kind()) {
            case CLOSE -> {
                return true;
            }
            case DOMINO_LEAVE -> {
                ClientPlayNetworking.send(Net.payload(command));
                return true;
            }
            default -> {
                ClientPlayNetworking.send(Net.payload(command));
                return false;
            }
        }
    }
}
