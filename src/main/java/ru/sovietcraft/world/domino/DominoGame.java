package ru.sovietcraft.world.domino;

import ru.sovietcraft.ui.Panel;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Партия в домино на одном столе: лобби, боты, друзья, круги до 101 очка.
 * Состояние живёт в памяти сервера; каждый игрок видит только свою руку.
 */
public final class DominoGame {
    public static final int TARGET = 101;
    static final int MAX_PIP = 6;
    static final int RANGE = 6;
    /**
     * Сетка сукна в «половинках» костяшки: кость 2:1 занимает две соседние клетки,
     * дубль — одну. Так цепочка на сукне выглядит как на настоящем столе.
     */
    static final int GRID_W = 12;
    static final int GRID_H = 9;
    static final int GRID_CX = GRID_W / 2;
    static final int GRID_CY = GRID_H / 2;
    /** Раскладка дубля: квадрат поперёк линии, торчит на полклетки в обе стороны. */
    static final int DOUBLE = 3;

    /** Клетка стыка на сукне: значение, поэтому запись. */
    public record Pos(int x, int y) { }

    public enum Phase { LOBBY, PLAYING, ROUND_END, GAME_OVER }

    /** Кость «a:b»: значение, поэтому запись. */
    public record Tile(int a, int b) {
        public int pips() { return a + b; }
        public boolean isDouble() { return a == b; }
    }

    public static final class Player {
        public final UUID id;
        private String name;
        private boolean bot;
        private final List<Tile> hand = new ArrayList<>();
        private int score;
        private int eggs;

        public Player(UUID id, String name, boolean bot) {
            this.id = id;
            this.name = name;
            this.bot = bot;
        }

        /** Возвращает имя игрока за столом. */
        public String name() { return name; }

        /** Задаёт имя игрока за столом. */
        public void name(String value) { name = value; }

        /** Управляется ли рука ботом. */
        public boolean bot() { return bot; }

        /** Переключает бота (человек занял место). */
        public void bot(boolean value) { bot = value; }

        /** Возвращает руку игрока; менять можно только через этот список. */
        public List<Tile> hand() { return hand; }

        /** Возвращает счёт круга в очках. */
        public int score() { return score; }

        /** Начисляет очки за круг. */
        public void addScore(int value) { score += value; }

        /** Возвращает накопленные «козлы» (штрафные яйца). */
        public int eggs() { return eggs; }

        /** Сбрасывает очки и яйца к новой партии. */
        public void clearScore() {
            score = 0;
            eggs = 0;
        }

        /** Сбрасывает накопленные яйца. */
        public void clearEggs() { eggs = 0; }

        /** Записывает накопленные яйца за круг. */
        public void setEggs(int value) { eggs = value; }
    }

    final MinecraftServer server;
    final BlockPos pos;
    final RandomSource rnd;
    final List<Player> players = new ArrayList<>();
    final List<Tile> bazaar = new ArrayList<>();
    final List<Tile> board = new ArrayList<>();
    final List<Pos> boardCoords = new ArrayList<>();
    /**
     * Раскладка кости на сукне: -1 — вторая половина справа, +1 — слева,
     * -2 — снизу, +2 — сверху, DOUBLE — дубль (одна клетка, торчит поперёк линии).
     */
    final List<Integer> boardSpan = new ArrayList<>();
    /** Порядок половин: 0 — a слева, 1 — a справа, 2 — a сверху, 3 — a снизу. */
    final List<Integer> boardOrient = new ArrayList<>();

    Phase phase = Phase.LOBBY;
    UUID initiator;
    boolean friendsMode;
    int turn;
    int round;
    int previousWinner;
    int passCount;
    int botDelay;
    Tile forcedFirst;
    int left = -1, right = -1;
    String result = "";
    int gameLoser = -1;

    public DominoGame(MinecraftServer server, BlockPos pos) {
        this.server = server;
        this.pos = pos;
        this.rnd = RandomSource.create();
    }

    public BlockPos getPos() { return pos; }

    public boolean isNear(ServerPlayer p) {
        return p.blockPosition().distSqr(pos) <= RANGE * RANGE;
    }

    public boolean isInitiator(ServerPlayer p) {
        return initiator != null && initiator.equals(p.getUUID());
    }

    /** Посадка за стол и лобби живут в DominoLobby; публичный вход остаётся у стола. */
    public boolean join(ServerPlayer p) { return DominoLobby.join(this, p); }

    public void startBots(ServerPlayer p) { DominoLobby.startBots(this, p); }

    public void setFriends(ServerPlayer p) { DominoLobby.setFriends(this, p); }

    public void ready(ServerPlayer p) { DominoLobby.ready(this, p); }

    Player current() { return players.get(turn); }

    int indexOf(UUID id) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).id.equals(id)) return i;
        return -1;
    }

    boolean hasMove(List<Tile> list) {
        if (list.isEmpty()) return false;
        if (board.isEmpty()) return true;
        for (Tile t : list)
            if (t.a() == left || t.b() == left || t.a() == right || t.b() == right) return true;
        return false;
    }

    boolean canPlace(Tile t, boolean leftSide) {
        if (forcedFirst != null && !same(t, forcedFirst)) return false;
        if (board.isEmpty()) return true;
        int end = leftSide ? left : right;
        return t.a() == end || t.b() == end;
    }

    static boolean same(Tile a, Tile b) { return a.a() == b.a() && a.b() == b.b(); }

    /** Ходы и выход за стол — в DominoTurns/DominoSeats, у стола остаётся вход. */
    public boolean place(ServerPlayer viewer, int index, boolean leftSide) {
        return DominoTurns.place(this, viewer, index, leftSide);
    }

    public boolean draw(ServerPlayer viewer) { return DominoTurns.draw(this, viewer); }

    public boolean pass(ServerPlayer viewer) { return DominoTurns.pass(this, viewer); }

    public void nextRound(ServerPlayer viewer) { DominoSeats.nextRound(this, viewer); }

    public void newGame(ServerPlayer viewer) { DominoSeats.newGame(this, viewer); }

    public void disconnected(UUID id) { DominoSeats.disconnected(this, id); }

    public boolean leave(ServerPlayer viewer) { return DominoSeats.leave(this, viewer); }

    /** Вызывается каждый серверный тик: мужики думают с задержкой. */
    public void tick() {
        if (phase != Phase.PLAYING || !current().bot()) return;
        if (botDelay > 0) { botDelay--; return; }
        DominoBot.act(this);
    }

    public boolean contains(UUID id) { return indexOf(id) >= 0; }
    public boolean isEmpty() { return players.isEmpty(); }

    /** Окно стола собирает DominoPanel; игра отдаёт только состояние. */
    public Panel toPanel(ServerPlayer viewer) { return DominoPanel.toPanel(this, viewer); }

    /** Оболочка подписывается здесь: сама игра не знает, как доставить окно игроку. */
    private static Consumer<DominoGame> presenter;

    /** Устанавливает получателя обновлений стола; вызывает оболочка при инициализации. */
    public static void presenter(Consumer<DominoGame> sink) {
        presenter = sink;
    }

    /** Сообщает оболочке, что состояние стола изменилось. */
    public void refresh() {
        if (presenter != null) presenter.accept(this);
    }

    /** Передаёт панель каждого живого зрителя получателю: отправку решает оболочка. */
    public void forEachViewer(BiConsumer<ServerPlayer, Panel> action) {
        if (server == null) return;
        for (Player pl : players) {
            if (pl.bot()) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(pl.id);
            if (sp == null) continue;
            Panel p = toPanel(sp);
            if (p != null) action.accept(sp, p);
        }
    }
}
