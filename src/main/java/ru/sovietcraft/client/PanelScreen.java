package ru.sovietcraft.client;

import ru.sovietcraft.ui.Panel;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Универсальное окно мода: бумага, заголовок, текст с прокруткой и кнопки.
 * Стол домино живёт отдельно в {@link DominoScreen}, общая рамка — в {@link PanelFrame}.
 */
public class PanelScreen extends Screen {
    private Panel panel;
    private List<FormattedCharSequence> lines = new ArrayList<>();
    private int px, py, pw, ph, bodyTop;
    private int scrollOffset = 0, maxScroll = 0, visibleLines = 0;

    public PanelScreen(Panel panel) {
        super(Component.literal(panel.title == null ? "" : panel.title));
        this.panel = panel;
    }

    /** Сервер прислал новое содержимое — полностью перестраиваем окно под новый Panel. */
    public void update(Panel p) {
        this.panel = p;
        this.scrollOffset = 0;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        pw = Math.min(PanelFrame.PANEL_W, width - 20);
        int textW = pw - 20;

        int cols = panel.buttons.size() > 4 ? 2 : 1;
        int rows = (panel.buttons.size() + cols - 1) / cols;
        int header = PanelFrame.header(panel);
        int step = 24;
        int buttonsH = rows * step;

        lines = new ArrayList<>();
        for (String para : panel.body) {
            if (para == null || para.isBlank()) lines.add(FormattedCharSequence.EMPTY);
            else lines.addAll(font.split(Component.literal(para), textW));
        }
        int maxBodyH = Math.max(30, height - 20 - header - buttonsH - 16);
        int maxLines = Math.max(1, maxBodyH / 10);
        visibleLines = Math.min(lines.size(), maxLines);
        maxScroll = Math.max(0, lines.size() - visibleLines);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
        int bodyH = visibleLines * 10;

        ph = header + bodyH + DominoLayout.BUTTONS_GAP + buttonsH + DominoLayout.BOTTOM_PAD;

        px = (width - pw) / 2;
        py = Math.max(2, (height - ph) / 2);
        if (py + ph > height - 2) py = Math.max(0, height - ph - 2);
        bodyTop = py + header;

        // кнопки всегда внизу панели, ниже текста — так они не налезают на строки
        for (Button widget : PanelFrame.buttons(font, panel, px, py, pw, ph, cols, step, buttonsH,
            this::onPressed)) {
            addRenderableWidget(widget);
        }
    }

    private void onPressed(Panel.Btn b) {
        if (PanelFrame.press(b)) onClose();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0) {
            int step = (int) Math.signum(scrollY);
            if (step != 0) {
                scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - step));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ------------------------------------------------------------- rendering

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        PanelFrame.background(g, font, panel, px, py, pw, ph);

        int y = bodyTop;
        int end = Math.min(lines.size(), scrollOffset + visibleLines);
        for (int i = scrollOffset; i < end; i++) {
            g.drawString(font, lines.get(i), px + 10, y, 0xFF2B2118, false);
            y += 10;
        }
        if (maxScroll > 0) {
            int trackH = visibleLines * 10;
            int barX = px + pw - 7;
            g.fill(barX, bodyTop, barX + 3, bodyTop + trackH, 0x337A6E5A);
            int barH = Math.max(10, trackH * visibleLines / lines.size());
            int barY = bodyTop + (trackH - barH) * scrollOffset / maxScroll;
            g.fill(barX, barY, barX + 3, barY + barH, 0xFF7A6E5A);
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
