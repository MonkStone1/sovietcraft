package ru.sovietcraft;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

/** Описание окна: заголовок, текст, кнопки. Строится на сервере, рисуется клиентским PanelScreen. */
public final class Panel {
    public static final class Btn {
        public String label = "";
        public String action = "";
        public String arg = "";
        public String hint;
        public boolean enabled = true;
    }

    private static final Gson GSON = new Gson();

    public String title = "";
    public String progress;
    public List<String> body = new ArrayList<>();
    public List<Btn> buttons = new ArrayList<>();
    /** Если задано — рисуем партию в домино вместо обычного текста. */
    public Domino domino;

    public static final class Tile {
        public int a, b;
        public Tile() { }
        public Tile(int a, int b) { this.a = a; this.b = b; }
    }

    public static final class Pos {
        public int x, y;
        public Pos() { }
        public Pos(int x, int y) { this.x = x; this.y = y; }
    }

    /** Состояние партии для клиента: доска, рука, игроки, доступные действия. */
    public static final class Domino {
        public List<Tile> hand = new ArrayList<>();
        public List<Tile> board = new ArrayList<>();
        public List<Pos> boardPos = new ArrayList<>();
        /**
         * Где вторая половина кости от её клетки: 0 — дубль, -1/+1 — справа/слева,
         * -2/+2 — снизу/сверху. Половина a лежит в самой клетке, b — в соседней.
         */
        public List<Integer> boardSpan = new ArrayList<>();
        public Pos leftPlace;
        public Pos rightPlace;
        /** Порядок половин кости: 0 — a слева, 1 — a справа, 2 — a сверху, 3 — a снизу. */
        public List<Integer> boardOrient = new ArrayList<>();
        public int gridW = 15, gridH = 11;
        public int leftEnd = -1, rightEnd = -1;
        public int boneyard;
        public int round, target = 101;
        public boolean over;
        public String result = "";
        public boolean canDraw, canPass;
        public boolean yourTurn;
        public Tile forcedFirst;
        public List<PlayerInfo> players = new ArrayList<>();
        public String phase = "";
        public int turnPlayer = -1;
    }

    public static final class PlayerInfo {
        public String name = "";
        public int hand;
        public int score;
        public boolean bot;
        public boolean turn;
        public boolean you;
    }

    public Panel() { }
    public Panel(String title) { this.title = title; }

    public Panel text(String... lines) {
        for (String l : lines) body.add(l);
        return this;
    }

    public Panel button(String label, String action, String arg, boolean enabled, String hint) {
        Btn b = new Btn();
        b.label = label; b.action = action; b.arg = arg; b.enabled = enabled; b.hint = hint;
        buttons.add(b);
        return this;
    }

    public Panel button(String label, String action, String arg) { return button(label, action, arg, true, null); }
    public Panel close() { return button("Закрыть", "close", ""); }

    public String toJson() { return GSON.toJson(this); }
    public static Panel fromJson(String json) { return GSON.fromJson(json, Panel.class); }
}
