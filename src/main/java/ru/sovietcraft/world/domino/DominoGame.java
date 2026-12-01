package ru.sovietcraft.world.domino;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Panel;

import ru.sovietcraft.Bench;
import ru.sovietcraft.core.Chat;

import net.minecraft.ChatFormatting;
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
    private static final int MAX_PIP = 6;
    private static final int RANGE = 6;
    /**
     * Сетка сукна в «половинках» костяшки: кость 2:1 занимает две соседние клетки,
     * дубль — одну. Так цепочка на сукне выглядит как на настоящем столе.
     */
    private static final int GRID_W = 12;
    private static final int GRID_H = 9;
    private static final int GRID_CX = GRID_W / 2;
    private static final int GRID_CY = GRID_H / 2;
    /** Раскладка дубля: квадрат поперёк линии, торчит на полклетки в обе стороны. */
    private static final int DOUBLE = 3;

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

    private final MinecraftServer server;
    private final BlockPos pos;
    private final RandomSource rnd;
    private final List<Player> players = new ArrayList<>();
    private final List<Tile> bazaar = new ArrayList<>();
    private final List<Tile> board = new ArrayList<>();
    private final List<Pos> boardCoords = new ArrayList<>();
    /**
     * Раскладка кости на сукне: -1 — вторая половина справа, +1 — слева,
     * -2 — снизу, +2 — сверху, DOUBLE — дубль (одна клетка, торчит поперёк линии).
     */
    private final List<Integer> boardSpan = new ArrayList<>();
    /** Порядок половин: 0 — a слева, 1 — a справа, 2 — a сверху, 3 — a снизу. */
    private final List<Integer> boardOrient = new ArrayList<>();

    private Phase phase = Phase.LOBBY;
    private UUID initiator;
    private boolean friendsMode;
    private int turn;
    private int round;
    private int previousWinner;
    private int passCount;
    private int botDelay;
    private Tile forcedFirst;
    private int left = -1, right = -1;
    private String result = "";
    private int gameLoser = -1;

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

    /** Присоединиться к столу или продолжить свою партию. */
    public boolean join(ServerPlayer p) {
        if (phase == Phase.LOBBY) {
            if (indexOf(p.getUUID()) >= 0) return true;
            if (players.size() >= 4) {
                Chat.say(p, "За столом уже четверо.", ChatFormatting.RED);
                return false;
            }
            players.add(new Player(p.getUUID(), p.getName().getString(), false));
            if (initiator == null) initiator = p.getUUID();
            return true;
        }
        if (indexOf(p.getUUID()) >= 0) {
            Player existing = players.get(indexOf(p.getUUID()));
            existing.bot(false);
            return true;
        }
        Chat.say(p, "За этим столом партия уже идёт.", ChatFormatting.RED);
        return false;
    }

    public void startBots(ServerPlayer p) {
        if (phase != Phase.LOBBY || !isInitiator(p) || friendsMode) return;
        int n = 1;
        while (players.size() < 4) {
            players.add(new Player(UUID.randomUUID(), "Мужик " + n++, true));
        }
        beginMatch();
    }

    public void setFriends(ServerPlayer p) {
        if (phase != Phase.LOBBY || !isInitiator(p)) return;
        friendsMode = true;
        refresh();
    }

    public void ready(ServerPlayer p) {
        if (phase != Phase.LOBBY || !isInitiator(p)) return;
        if (players.size() < 2) {
            Chat.say(p, "Нужно хотя бы двое. Позовите соседей к столу.", ChatFormatting.YELLOW);
            return;
        }
        if (!friendsMode) friendsMode = true;
        beginMatch();
    }

    private void beginMatch() {
        for (Player pl : players) pl.clearScore();
        round = 1;
        previousWinner = 0;
        gameLoser = -1;
        setupRound();
        refresh();
    }

    private void setupRound() {
        int n = players.size();
        int handSize = n == 2 ? 7 : 5;

        List<Tile> all = allTiles();
        for (int i = all.size() - 1; i > 0; i--) {
            int j = rnd.nextInt(i + 1);
            Tile tmp = all.get(i);
            all.set(i, all.get(j));
            all.set(j, tmp);
        }

        for (Player pl : players) pl.hand().clear();
        for (int i = 0; i < handSize; i++)
            for (Player pl : players) pl.hand().add(all.remove(0));

        bazaar.clear();
        bazaar.addAll(all);
        board.clear();
        boardCoords.clear();
        boardSpan.clear();
        boardOrient.clear();
        left = right = -1;
        passCount = 0;
        forcedFirst = null;
        result = "";
        gameLoser = -1;

        if (round == 1) {
            chooseStarter();
        } else {
            turn = Math.floorMod(previousWinner, n);
            forcedFirst = null;
        }

        phase = Phase.PLAYING;
        botDelay = current().bot() ? 20 : 0;
    }

    /** Первый ход: дубль 1-1, затем 2-2 … 6-6, иначе наибольшая сумма (0-0 не участвует). */
    private void chooseStarter() {
        for (int d = 1; d <= MAX_PIP; d++) {
            for (int i = 0; i < players.size(); i++) {
                Tile t = findTile(players.get(i).hand(), d, d);
                if (t != null) { turn = i; forcedFirst = t; return; }
            }
        }

        int best = 0, bestSum = -1;
        Tile bestTile = null;
        for (int i = 0; i < players.size(); i++) {
            for (Tile t : players.get(i).hand()) {
                if (t.a() == 0 && t.b() == 0) continue;
                if (t.pips() > bestSum) { bestSum = t.pips(); best = i; bestTile = t; }
            }
        }
        turn = best;
        forcedFirst = bestTile;
    }

    private static Tile findTile(List<Tile> list, int a, int b) {
        for (Tile t : list) if (t.a() == a && t.b() == b) return t;
        return null;
    }

    private static List<Tile> allTiles() {
        List<Tile> all = new ArrayList<>();
        for (int a = 0; a <= MAX_PIP; a++)
            for (int b = a; b <= MAX_PIP; b++) all.add(new Tile(a, b));
        return all;
    }

    private Player current() { return players.get(turn); }

    private int indexOf(UUID id) {
        for (int i = 0; i < players.size(); i++) if (players.get(i).id.equals(id)) return i;
        return -1;
    }

    private boolean hasMove(List<Tile> list) {
        if (list.isEmpty()) return false;
        if (board.isEmpty()) return true;
        for (Tile t : list)
            if (t.a() == left || t.b() == left || t.a() == right || t.b() == right) return true;
        return false;
    }

    private boolean canPlace(Tile t, boolean leftSide) {
        if (forcedFirst != null && !same(t, forcedFirst)) return false;
        if (board.isEmpty()) return true;
        int end = leftSide ? left : right;
        return t.a() == end || t.b() == end;
    }

    private static boolean same(Tile a, Tile b) { return a.a() == b.a() && a.b() == b.b(); }

    // ------------------------------------------------------------------ действия

    public boolean place(ServerPlayer viewer, int index, boolean leftSide) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (index < 0 || index >= me.hand().size()) return false;
        if (!canPlace(me.hand().get(index), leftSide)) return false;
        placeInternal(me, index, leftSide);
        return true;
    }

    /** Сколько клеток занимает кость вдоль линии: обычная 2:1 — две, дубль — одну. */
    private static int cells(Tile t) { return t.isDouble() ? 1 : 2; }

    /**
     * Раскладываем цепочку по дорожке-змейке: ряды идут вплотную, поэтому на повороте
     * кость ложится вертикально и цепочка остаётся непрерывной.
     *
     * Дорожка всегда одна и та же (фиксированные сетка и длина ряда), а цепочка
     * едет по ней так, чтобы её середина оставалась у центра сукна. Поэтому кости
     * не «прыгают» по столу при ходе с любого конца и не вылезают за поле.
     *
     * Кость 2:1 занимает две клетки дорожки подряд, дубль — одну и торчит поперёк.
     */
    private void layout() {
        boardCoords.clear();
        boardSpan.clear();
        boardOrient.clear();
        if (board.isEmpty()) return;

        int total = 0;
        for (Tile t : board) total += cells(t);
        int pathLen = GRID_W * GRID_H;
        if (total > pathLen) total = pathLen;

        // середина цепочки — у центра сукна, лишнее упирается в край дорожки
        int start = Math.max(0, Math.min(pathLen - total, pathLen / 2 - total / 2));
        // клетки дорожки разбиты на пары (x, x+1); кость 2:1 не должна «перегнуться»
        // через поворот ряда, поэтому начало сдвигаем на чётную клетку
        if (start % 2 != 0 && start + total < pathLen) start++;

        int cell = start;
        for (int i = 0; i < board.size(); i++) {
            Tile t = board.get(i);
            int row = cell / GRID_W;
            int col = cell % GRID_W;
            int x = row % 2 == 0 ? col : GRID_W - 1 - col;
            int y = Math.min(GRID_H - 1, row);
            boardCoords.add(new Pos(x, y));

            if (t.isDouble()) {
                // дубль лежит поперёк линии и второй клетки вдоль ряда не занимает
                boardSpan.add(DOUBLE);
                boardOrient.add(0);
            } else {
                // вторая половина — следующая клетка дорожки
                int next = Math.min(pathLen - 1, cell + 1);
                int nrow = next / GRID_W;
                int ncol = next % GRID_W;
                int nx = nrow % 2 == 0 ? ncol : GRID_W - 1 - ncol;
                int ny = Math.min(GRID_H - 1, nrow);
                if (ny > y) {
                    boardSpan.add(-2);          // половина снизу
                    boardOrient.add(2);         // a сверху
                } else if (nx > x) {
                    boardSpan.add(-1);          // половина справа
                    boardOrient.add(0);         // a слева
                } else {
                    boardSpan.add(1);           // половина слева
                    boardOrient.add(1);         // a справа
                }
            }
            cell += cells(t);
        }
    }

    /**
     * Крайние кости цепочки — их и подсвечиваем: сюда кладут следующую.
     * Возвращаем клетку первой кости слева и последней справа.
     */
    private Pos peekLeftPlace() {
        if (board.isEmpty() || boardCoords.isEmpty()) return new Pos(GRID_CX, GRID_CY);
        Pos head = boardCoords.get(0);
        return new Pos(head.x, head.y);
    }

    private Pos peekRightPlace() {
        if (board.isEmpty() || boardCoords.isEmpty()) return new Pos(GRID_CX, GRID_CY);
        Pos tail = boardCoords.get(boardCoords.size() - 1);
        return new Pos(tail.x, tail.y);
    }

    private void placeInternal(Player me, int index, boolean leftSide) {
        Tile t = me.hand().get(index);
        if (board.isEmpty()) {
            board.add(new Tile(t.a(), t.b()));
            left = t.a();
            right = t.b();
        } else if (leftSide) {
            // b — половина, которая примыкает к цепочке, a — внешняя
            Tile placed = t.a() == left ? new Tile(t.b(), t.a()) : new Tile(t.a(), t.b());
            board.add(0, placed);
            left = placed.a();
        } else {
            Tile placed = t.b() == right ? new Tile(t.a(), t.b()) : new Tile(t.b(), t.a());
            board.add(placed);
            right = placed.b();
        }

        me.hand().remove(index);
        forcedFirst = null;
        passCount = 0;
        layout();

        if (me.hand().isEmpty()) {
            endRound(players.indexOf(me));
            return;
        }
        nextTurn();
        refresh();
    }

    public boolean draw(ServerPlayer viewer) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (bazaar.size() <= 1 || hasMove(me.hand())) return false;
        me.hand().add(bazaar.remove(0));
        refresh();
        return true;
    }

    public boolean pass(ServerPlayer viewer) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (hasMove(me.hand()) || bazaar.size() > 1) return false;
        passInternal();
        return true;
    }

    private void passInternal() {
        passCount++;
        if (passCount >= players.size()) {
            endBlocked();
            return;
        }
        nextTurn();
        refresh();
    }

    private void nextTurn() {
        turn = (turn + 1) % players.size();
        botDelay = current().bot() ? 20 : 0;
    }

    /** Вызывается каждый серверный тик: мужики думают с задержкой. */
    public void tick() {
        if (phase != Phase.PLAYING || !current().bot()) return;
        if (botDelay > 0) { botDelay--; return; }
        botAct();
    }

    private void botAct() {
        Player me = current();

        for (int i = 0; i < me.hand().size(); i++) {
            Tile t = me.hand().get(i);
            boolean canLeft = canPlace(t, true);
            boolean canRight = canPlace(t, false);
            if (canLeft || canRight) {
                boolean side = canLeft && (!canRight || rnd.nextBoolean());
                placeInternal(me, i, side);
                return;
            }
        }

        if (bazaar.size() > 1) {
            me.hand().add(bazaar.remove(0));
            botDelay = 10;
            refresh();
            return;
        }
        passInternal();
    }

    // ------------------------------------------------------------------ завершение

    private void endRound(int winner) {
        previousWinner = winner;
        Player w = players.get(winner);
        w.clearEggs();
        ServerPlayer winnerPlayer = server != null ? server.getPlayerList().getPlayer(w.id) : null;
        if (winnerPlayer != null) Bench.reward(winnerPlayer);
        for (int i = 0; i < players.size(); i++)
            if (i != winner) applyLoss(players.get(i));

        if (checkGameOver()) {
            phase = Phase.GAME_OVER;
            result = "Козёл — " + players.get(gameLoser).name() + " (" + players.get(gameLoser).score() + " очков).";
        } else {
            phase = Phase.ROUND_END;
            result = w.name() + " выиграл круг. Штрафы записаны.";
        }
        refresh();
    }

    private void endBlocked() {
        int min = Integer.MAX_VALUE;
        int minIndex = 0;
        for (int i = 0; i < players.size(); i++) {
            int p = pips(players.get(i));
            if (p < min) { min = p; minIndex = i; }
        }
        previousWinner = minIndex;

        for (Player p : players) {
            if (pips(p) == min) p.clearEggs();
            else applyLoss(p);
        }

        if (checkGameOver()) {
            phase = Phase.GAME_OVER;
            result = "«Рыба!» Козёл — " + players.get(gameLoser).name() + " (" + players.get(gameLoser).score() + " очков).";
        } else {
            phase = Phase.ROUND_END;
            result = "«Рыба!» Ни у кого нет хода. Штрафы записаны.";
        }
        refresh();
    }

    private void applyLoss(Player p) {
        int penalty = pips(p);
        if (p.hand().size() == 1) {
            Tile t = p.hand().get(0);
            if (t.a() == 0 && t.b() == 0) penalty = 25;
            else if (t.a() == 6 && t.b() == 6) penalty = 50;
        }
        p.addScore(penalty + p.eggs());
        p.setEggs(penalty < 13 ? penalty : 0);
    }

    private static int pips(Player p) {
        int sum = 0;
        for (Tile t : p.hand()) sum += t.pips();
        return sum;
    }

    private boolean checkGameOver() {
        int max = -1, idx = -1;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).score() > max) { max = players.get(i).score(); idx = i; }
        }
        if (max >= TARGET) { gameLoser = idx; return true; }
        return false;
    }

    public void nextRound(ServerPlayer viewer) {
        if (phase != Phase.ROUND_END) return;
        if (!players.stream().anyMatch(pl -> pl.id.equals(viewer.getUUID()))) return;
        round++;
        setupRound();
        refresh();
    }

    public void newGame(ServerPlayer viewer) {
        if (!isInitiator(viewer)) return;
        for (Player pl : players) pl.clearScore();
        round = 1;
        previousWinner = 0;
        gameLoser = -1;
        setupRound();
        refresh();
    }

    /** Игрок вышел: в лобби удаляем, в партии заменяем ботом, чтобы стол не встал. */
    public void disconnected(UUID id) {
        if (phase == Phase.LOBBY) {
            players.removeIf(pl -> pl.id.equals(id));
            if (idEquals(initiator, id) && !players.isEmpty()) initiator = players.get(0).id;
        } else {
            for (Player pl : players) {
                if (pl.id.equals(id) && !pl.bot()) {
                    pl.bot(true);
                    pl.name(pl.name() + " (вышел)");
                }
            }
            if (idEquals(initiator, id)) {
                for (Player pl : players) {
                    if (!pl.bot()) { initiator = pl.id; break; }
                }
            }
        }
        refresh();
    }

    public boolean contains(UUID id) { return indexOf(id) >= 0; }
    public boolean isEmpty() { return players.isEmpty(); }

    private static boolean idEquals(UUID a, UUID b) { return a != null && a.equals(b); }

    /** Добровольный выход — в лобби удаляем, в партии убираем; возвращает true если стол опустел. */
    public boolean leave(ServerPlayer viewer) {
        int idx = indexOf(viewer.getUUID());
        if (idx < 0) return false;
        if (phase == Phase.LOBBY) {
            players.remove(idx);
            if (idEquals(initiator, viewer.getUUID()) && !players.isEmpty()) initiator = players.get(0).id;
            if (players.isEmpty()) return true;
            refresh();
            return false;
        }
        players.remove(idx);
        boolean anyHuman = false;
        for (Player pl : players) if (!pl.bot()) { anyHuman = true; break; }
        if (!anyHuman) {
            players.clear();
            return true;
        }
        if (idEquals(initiator, viewer.getUUID())) {
            for (Player pl : players) if (!pl.bot()) { initiator = pl.id; break; }
        }
        if (idx < turn) turn--;
        if (turn >= players.size()) turn = 0;
        if (idx < previousWinner) previousWinner--;
        if (previousWinner >= players.size()) previousWinner = 0;
        if (gameLoser == idx) gameLoser = -1;
        else if (idx < gameLoser) gameLoser--;
        refresh();
        return false;
    }

    // ------------------------------------------------------------------ панель

    public Panel toPanel(ServerPlayer viewer) {
        int vi = indexOf(viewer.getUUID());
        if (vi < 0) return null;

        PanelBuilder p = PanelBuilder.of("Домино");

        if (phase == Phase.LOBBY) {
            p.progress("Сбор у стола");
            p.text("Начинающий: " + (initiator != null ? nameOf(initiator) : "—"));
            StringBuilder sb = new StringBuilder("Игроки (" + players.size() + "/4): ");
            for (int i = 0; i < players.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(players.get(i).name);
            }
            p.text(sb.toString());
            p.text(friendsMode ? "Режим: с друзьями" : "Режим: пока не выбран");

            if (isInitiator(viewer)) {
                if (!friendsMode) {
                    p.button("Играть с мужиками", Command.of(Kind.DOMINO_LOBBY_BOTS));
                    p.button("Играть с друзьями", Command.of(Kind.DOMINO_LOBBY_FRIENDS));
                }
                p.button("Готово", Command.of(Kind.DOMINO_READY), players.size() >= 2, players.size() >= 2 ? null : "Нужно хотя бы двое");
            }
            // если в комнате с друзьями никого нет — можно выйти из лобби
            if (players.size() == 1 && contains(viewer.getUUID())) {
                p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
            } else if (friendsMode && players.size() == 1) {
                p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
            }
            p.close();
            return p.build();
        }

        Panel.Domino d = new Panel.Domino();
        Player me = players.get(vi);
        for (Tile t : me.hand()) d.hand.add(new Panel.Tile(t.a(), t.b()));
        for (Tile t : board) d.board.add(new Panel.Tile(t.a(), t.b()));
        for (Pos pc : boardCoords) d.boardPos.add(new Panel.Pos(pc.x, pc.y));
        d.boardSpan.addAll(boardSpan);
        d.boardOrient.addAll(boardOrient);
        d.gridW = GRID_W;
        d.gridH = GRID_H;
        if (board.isEmpty()) {
            d.leftPlace = new Panel.Pos(GRID_CX, GRID_CY);
            d.rightPlace = new Panel.Pos(GRID_CX, GRID_CY);
        } else {
            Pos lp = peekLeftPlace();
            Pos rp = peekRightPlace();
            d.leftPlace = new Panel.Pos(lp.x, lp.y);
            d.rightPlace = new Panel.Pos(rp.x, rp.y);
        }
        d.leftEnd = left;
        d.rightEnd = right;
        d.boneyard = bazaar.size();
        d.round = round;
        d.target = TARGET;
        d.over = phase == Phase.ROUND_END || phase == Phase.GAME_OVER;
        d.result = result;
        d.phase = phase.name();
        d.turnPlayer = turn;
        d.yourTurn = phase == Phase.PLAYING && turn == vi;
        d.canDraw = d.yourTurn && bazaar.size() > 1 && !hasMove(me.hand());
        d.canPass = d.yourTurn && bazaar.size() <= 1 && !hasMove(me.hand());
        d.forcedFirst = forcedFirst != null ? new Panel.Tile(forcedFirst.a(), forcedFirst.b()) : null;

        for (int i = 0; i < players.size(); i++) {
            Player pl = players.get(i);
            Panel.PlayerInfo info = new Panel.PlayerInfo();
            info.name = pl.name();
            info.hand = pl.hand().size();
            info.score = pl.score();
            info.bot = pl.bot();
            info.turn = phase == Phase.PLAYING && i == turn;
            info.you = i == vi;
            d.players.add(info);
        }
        p.domino(d);

        switch (phase) {
            case PLAYING -> {
                p.progress("Круг " + round + ". Ход: " + current().name);
                p.button("Взять", Command.of(Kind.DOMINO_DRAW), d.canDraw, d.canDraw ? null : "Брать можно только без хода и не последнюю костяшку");
                p.button("Пас", Command.of(Kind.DOMINO_PASS), d.canPass, d.canPass ? null : "Пасовать можно только без хода и с пустым базаром");
            }
            case ROUND_END -> {
                p.progress("Круг " + round + " окончен");
                p.button("Следующий круг", Command.of(Kind.DOMINO_NEXT));
            }
            default -> {
                p.progress("Партия окончена");
                if (isInitiator(viewer)) p.button("Новая партия", Command.of(Kind.DOMINO_AGAIN));
            }
        }
        // выйти из стола когда в комнате никого нет (друзья)
        if (players.size() == 1 && contains(viewer.getUUID())) {
            p.button("Покинуть стол", Command.of(Kind.DOMINO_LEAVE));
        }
        p.close();
        return p.build();
    }

    private String nameOf(UUID id) {
        for (Player p : players) if (p.id.equals(id)) return p.name;
        return "—";
    }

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
