package ru.sovietcraft.ui;

import java.util.List;
import java.util.Objects;

/**
 * Единственный способ собрать {@link Panel}: кнопка всегда несёт типизированную
 * {@link Command}, поэтому пустой action в новом коде не компилируется.
 * На провод по-прежнему уходят строки action/arg — контракт клиента не меняется.
 */
public final class PanelBuilder {
    private final Panel panel;

    private PanelBuilder(String title) {
        this.panel = new Panel(title);
    }

    /** Начинает окно с заголовком. */
    public static PanelBuilder of(String title) {
        return new PanelBuilder(title);
    }

    /** Добавляет строки основного текста окна. */
    public PanelBuilder text(String... lines) {
        panel.body.addAll(List.of(lines));
        return this;
    }

    /** Задаёт строку прогресса под заголовком (необязательную). */
    public PanelBuilder progress(String value) {
        panel.progress = value;
        return this;
    }

    /** Прикрепляет состояние партии в домино к окну. */
    public PanelBuilder domino(Panel.Domino state) {
        panel.domino = state;
        return this;
    }

    /** Добавляет кнопку, отправляющую типизированную команду. */
    public PanelBuilder button(String label, Command command) {
        return button(label, command, true, null);
    }

    /** Добавляет кнопку с явной доступностью. */
    public PanelBuilder button(String label, Command command, boolean enabled) {
        return button(label, command, enabled, null);
    }

    /** Добавляет кнопку с доступностью и подсказкой. */
    public PanelBuilder button(String label, Command command, boolean enabled, String hint) {
        Objects.requireNonNull(command, "кнопка панели без типизированной команды");
        Panel.Btn button = new Panel.Btn();
        button.label = label;
        button.action = command.kind().wireName();
        button.arg = command.argument();
        button.enabled = enabled;
        button.hint = hint;
        panel.buttons.add(button);
        return this;
    }

    /** Добавляет стандартную кнопку «Закрыть». */
    public PanelBuilder close() {
        return button("Закрыть", Command.of(Command.Kind.CLOSE));
    }

    /** Возвращает собранное окно для отправки клиенту. */
    public Panel build() {
        return panel;
    }
}
