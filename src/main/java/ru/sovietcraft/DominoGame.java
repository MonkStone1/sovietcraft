package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Партия в домино на одном столе: лобби, боты, друзья, круги до 101 очка.
 * Состояние живёт в памяти сервера; каждый игрок видит только свою руку.
 */
public final class DominoGame {
    public static final int TARGET = 101;
    private static final int MAX_PIP = 6;
    private static final int RANGE = 6;
    private static final int GRID_W = 9;
    private static final int GRID_H = 9;
    private static final int GRID_CX = GRID_W / 2;
    private static final int GRID_CY = GRID_H / 2;

    public static final class Pos {
        public int x, y;
        public Pos() { }
        public Pos(int x, int y) { this.x = x; this.y = y; }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Pos p)) return false;
            return x == p.x && y == p.y;
        }
        @Override public int hashCode() { return x * 31 + y; }
    }

    public enum Phase { LOBBY, PLAYING, ROUND_END, GAME_OVER }

    public static final class Tile {
        public int a, b;
        public Tile() { }
        public Tile(int a, int b) { this.a = a; this.b = b; }
        public int pips() { return a + b; }
        public boolean isDouble() { return a == b; }
    }

    public static final class Player {
        public final UUID id;
        public String name;
        public boolean bot;
        public final List<Tile> hand = new ArrayList<>();
        public int score;
        public int eggs;

        public Player(UUID id, String name, boolean bot) {
            this.id = id;
            this.name = name;
            this.bot = bot;
        }
    }

    private final MinecraftServer server;
    private final BlockPos pos;
    private final RandomSource rnd;
    private final List<Player> players = new ArrayList<>();
    private final List<Tile> bazaar = new ArrayList<>();
    private final List<Tile> board = new ArrayList<>();
    private final List<Pos> boardCoords = new ArrayList<>();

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

    // визуальная сетка: центр, концы и направления разрастания
    private int leftGX = GRID_CX, leftGY = GRID_CY;
    private int rightGX = GRID_CX, rightGY = GRID_CY;
    private int leftDirX = -1, leftDirY = 0;
    private int rightDirX = 1, rightDirY = 0;
    private boolean leftUpNext = true;
    private boolean rightDownNext = true;

    public DominoGame(MinecraftServer server, BlockPos pos) {
        this.server = server;
        this.pos = pos;
        this.rnd = RandomSource.create();
    }

    public BlockPos getPos() { return pos; }
    public Phase getPhase() { return phase; }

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
                Party.say(p, "За столом уже четверо.", ChatFormatting.RED);
                return false;
            }
            players.add(new Player(p.getUUID(), p.getName().getString(), false));
            if (initiator == null) initiator = p.getUUID();
            return true;
        }
        if (indexOf(p.getUUID()) >= 0) {
            Player existing = players.get(indexOf(p.getUUID()));
            existing.bot = false;
            return true;
        }
        Party.say(p, "За этим столом партия уже идёт.", ChatFormatting.RED);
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
        sendAll();
    }

    public void ready(ServerPlayer p) {
        if (phase != Phase.LOBBY || !isInitiator(p)) return;
        if (players.size() < 2) {
            Party.say(p, "Нужно хотя бы двое. Позовите соседей к столу.", ChatFormatting.YELLOW);
            return;
        }
        if (!friendsMode) friendsMode = true;
        beginMatch();
    }

    private void beginMatch() {
        for (Player pl : players) { pl.score = 0; pl.eggs = 0; }
        round = 1;
        previousWinner = 0;
        gameLoser = -1;
        setupRound();
        sendAll();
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

        for (Player pl : players) pl.hand.clear();
        for (int i = 0; i < handSize; i++)
            for (Player pl : players) pl.hand.add(all.remove(0));

        bazaar.clear();
        bazaar.addAll(all);
        board.clear();
        boardCoords.clear();
        left = right = -1;
        passCount = 0;
        forcedFirst = null;
        result = "";
        gameLoser = -1;
        // сброс визуальной сетки — первая кость ляжет ровно в центр зелёного сукна
        leftGX = rightGX = GRID_CX;
        leftGY = rightGY = GRID_CY;
        leftDirX = -1; leftDirY = 0;
        rightDirX = 1; rightDirY = 0;
        leftUpNext = true;
        rightDownNext = true;

        if (round == 1) {
            chooseStarter();
        } else {
            turn = Math.floorMod(previousWinner, n);
            forcedFirst = null;
        }

        phase = Phase.PLAYING;
        botDelay = current().bot ? 20 : 0;
    }

    /** Первый ход: дубль 1-1, затем 2-2 … 6-6, иначе наибольшая сумма (0-0 не участвует). */
    private void chooseStarter() {
        for (int d = 1; d <= MAX_PIP; d++) {
            for (int i = 0; i < players.size(); i++) {
                Tile t = findTile(players.get(i).hand, d, d);
                if (t != null) { turn = i; forcedFirst = t; return; }
            }
        }

        int best = 0, bestSum = -1;
        Tile bestTile = null;
        for (int i = 0; i < players.size(); i++) {
            for (Tile t : players.get(i).hand) {
                if (t.a == 0 && t.b == 0) continue;
                if (t.pips() > bestSum) { bestSum = t.pips(); best = i; bestTile = t; }
            }
        }
        turn = best;
        forcedFirst = bestTile;
    }

    private static Tile findTile(List<Tile> list, int a, int b) {
        for (Tile t : list) if (t.a == a && t.b == b) return t;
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
            if (t.a == left || t.b == left || t.a == right || t.b == right) return true;
        return false;
    }

    private boolean canPlace(Tile t, boolean leftSide) {
        if (forcedFirst != null && !same(t, forcedFirst)) return false;
        if (board.isEmpty()) return true;
        int end = leftSide ? left : right;
        return t.a == end || t.b == end;
    }

    private static boolean same(Tile a, Tile b) { return a.a == b.a && a.b == b.b; }

    // ------------------------------------------------------------------ действия

    public boolean place(ServerPlayer viewer, int index, boolean leftSide) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (index < 0 || index >= me.hand.size()) return false;
        if (!canPlace(me.hand.get(index), leftSide)) return false;
        placeInternal(me, index, leftSide);
        return true;
    }

    private boolean occupied(int x, int y) {
        for (Pos p : boardCoords) if (p.x == x && p.y == y) return true;
        return false;
    }

    private Pos nextLeftPos() {
        int nx = leftGX + leftDirX;
        int ny = leftGY + leftDirY;
        boolean out = nx < 0 || nx >= GRID_W || ny < 0 || ny >= GRID_H || occupied(nx, ny);
        if (out) {
            int vy = leftUpNext ? -1 : 1;
            int candX = leftGX;
            int candY = leftGY + vy;
            boolean candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            if (!candOk) {
                vy = -vy;
                candY = leftGY + vy;
                candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            }
            if (candOk) {
                nx = candX; ny = candY;
                leftUpNext = !leftUpNext;
                leftDirX = -leftDirX;
                leftDirY = 0;
            } else {
                // крайний случай — просто разворачиваемся
                leftDirX = -leftDirX;
                nx = leftGX + leftDirX;
                ny = leftGY;
            }
        }
        return new Pos(nx, ny);
    }

    private Pos nextRightPos() {
        int nx = rightGX + rightDirX;
        int ny = rightGY + rightDirY;
        boolean out = nx < 0 || nx >= GRID_W || ny < 0 || ny >= GRID_H || occupied(nx, ny);
        if (out) {
            int vy = rightDownNext ? 1 : -1;
            int candX = rightGX;
            int candY = rightGY + vy;
            boolean candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            if (!candOk) {
                vy = -vy;
                candY = rightGY + vy;
                candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            }
            if (candOk) {
                nx = candX; ny = candY;
                rightDownNext = !rightDownNext;
                rightDirX = -rightDirX;
                rightDirY = 0;
            } else {
                rightDirX = -rightDirX;
                nx = rightGX + rightDirX;
                ny = rightGY;
            }
        }
        return new Pos(nx, ny);
    }

    private Pos peekLeftPlace() {
        if (board.isEmpty()) return new Pos(GRID_CX, GRID_CY);
        int nx = leftGX + leftDirX;
        int ny = leftGY + leftDirY;
        boolean out = nx < 0 || nx >= GRID_W || ny < 0 || ny >= GRID_H || occupied(nx, ny);
        if (out) {
            int vy = leftUpNext ? -1 : 1;
            int candX = leftGX;
            int candY = leftGY + vy;
            boolean candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            if (!candOk) {
                vy = -vy;
                candY = leftGY + vy;
                candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            }
            if (candOk) { nx = candX; ny = candY; }
            else { nx = leftGX - leftDirX; ny = leftGY; }
        }
        return new Pos(nx, ny);
    }

    private Pos peekRightPlace() {
        if (board.isEmpty()) return new Pos(GRID_CX, GRID_CY);
        int nx = rightGX + rightDirX;
        int ny = rightGY + rightDirY;
        boolean out = nx < 0 || nx >= GRID_W || ny < 0 || ny >= GRID_H || occupied(nx, ny);
        if (out) {
            int vy = rightDownNext ? 1 : -1;
            int candX = rightGX;
            int candY = rightGY + vy;
            boolean candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            if (!candOk) {
                vy = -vy;
                candY = rightGY + vy;
                candOk = candY >= 0 && candY < GRID_H && !occupied(candX, candY);
            }
            if (candOk) { nx = candX; ny = candY; }
            else { nx = rightGX - rightDirX; ny = rightGY; }
        }
        return new Pos(nx, ny);
    }

    private void placeInternal(Player me, int index, boolean leftSide) {
        Tile t = me.hand.get(index);
        if (board.isEmpty()) {
            board.add(new Tile(t.a, t.b));
            boardCoords.add(new Pos(GRID_CX, GRID_CY));
            leftGX = rightGX = GRID_CX;
            leftGY = rightGY = GRID_CY;
            left = t.a;
            right = t.b;
        } else if (leftSide) {
            Tile placed = t.b == left ? new Tile(t.a, t.b) : new Tile(t.b, t.a);
            Pos np = nextLeftPos();
            board.add(0, placed);
            boardCoords.add(0, np);
            // обновляем направление после фактической вставки (peek уже перевернул)
            // nextLeftPos уже переключил leftDir при обходе края, нужно зафиксировать новый конец
            leftGX = np.x; leftGY = np.y;
            left = placed.a;
        } else {
            Tile placed = t.a == right ? new Tile(t.a, t.b) : new Tile(t.b, t.a);
            Pos np = nextRightPos();
            board.add(placed);
            boardCoords.add(np);
            rightGX = np.x; rightGY = np.y;
            right = placed.b;
        }

        me.hand.remove(index);
        forcedFirst = null;
        passCount = 0;

        if (me.hand.isEmpty()) {
            endRound(players.indexOf(me));
            return;
        }
        nextTurn();
        sendAll();
    }

    public boolean draw(ServerPlayer viewer) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (bazaar.size() <= 1 || hasMove(me.hand)) return false;
        me.hand.add(bazaar.remove(0));
        sendAll();
        return true;
    }

    public boolean pass(ServerPlayer viewer) {
        if (phase != Phase.PLAYING || indexOf(viewer.getUUID()) != turn) return false;
        Player me = current();
        if (hasMove(me.hand) || bazaar.size() > 1) return false;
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
        sendAll();
    }

    private void nextTurn() {
        turn = (turn + 1) % players.size();
        botDelay = current().bot ? 20 : 0;
    }

    /** Вызывается каждый серверный тик: мужики думают с задержкой. */
    public void tick() {
        if (phase != Phase.PLAYING || !current().bot) return;
        if (botDelay > 0) { botDelay--; return; }
        botAct();
    }

    private void botAct() {
        Player me = current();

        for (int i = 0; i < me.hand.size(); i++) {
            Tile t = me.hand.get(i);
            boolean canLeft = canPlace(t, true);
            boolean canRight = canPlace(t, false);
            if (canLeft || canRight) {
                boolean side = canLeft && (!canRight || rnd.nextBoolean());
                placeInternal(me, i, side);
                return;
            }
        }

        if (bazaar.size() > 1) {
            me.hand.add(bazaar.remove(0));
            botDelay = 10;
            sendAll();
            return;
        }
        passInternal();
    }

    // ------------------------------------------------------------------ завершение

    private void endRound(int winner) {
        previousWinner = winner;
        Player w = players.get(winner);
        w.eggs = 0;
        ServerPlayer winnerPlayer = server != null ? server.getPlayerList().getPlayer(w.id) : null;
        if (winnerPlayer != null) Bench.reward(winnerPlayer);
        for (int i = 0; i < players.size(); i++)
            if (i != winner) applyLoss(players.get(i));

        if (checkGameOver()) {
            phase = Phase.GAME_OVER;
            result = "Козёл — " + players.get(gameLoser).name + " (" + players.get(gameLoser).score + " очков).";
        } else {
            phase = Phase.ROUND_END;
            result = w.name + " выиграл круг. Штрафы записаны.";
        }
        sendAll();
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
            if (pips(p) == min) p.eggs = 0;
            else applyLoss(p);
        }

        if (checkGameOver()) {
            phase = Phase.GAME_OVER;
            result = "«Рыба!» Козёл — " + players.get(gameLoser).name + " (" + players.get(gameLoser).score + " очков).";
        } else {
            phase = Phase.ROUND_END;
            result = "«Рыба!» Ни у кого нет хода. Штрафы записаны.";
        }
        sendAll();
    }

    private void applyLoss(Player p) {
        int penalty = pips(p);
        if (p.hand.size() == 1) {
            Tile t = p.hand.get(0);
            if (t.a == 0 && t.b == 0) penalty = 25;
            else if (t.a == 6 && t.b == 6) penalty = 50;
        }
        p.score += penalty + p.eggs;
        p.eggs = penalty < 13 ? penalty : 0;
    }

    private static int pips(Player p) {
        int sum = 0;
        for (Tile t : p.hand) sum += t.pips();
        return sum;
    }

    private boolean checkGameOver() {
        int max = -1, idx = -1;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).score > max) { max = players.get(i).score; idx = i; }
        }
        if (max >= TARGET) { gameLoser = idx; return true; }
        return false;
    }

    public void nextRound(ServerPlayer viewer) {
        if (phase != Phase.ROUND_END) return;
        if (!players.stream().anyMatch(pl -> pl.id.equals(viewer.getUUID()))) return;
        round++;
        setupRound();
        sendAll();
    }

    public void newGame(ServerPlayer viewer) {
        if (!isInitiator(viewer)) return;
        for (Player pl : players) { pl.score = 0; pl.eggs = 0; }
        round = 1;
        previousWinner = 0;
        gameLoser = -1;
        setupRound();
        sendAll();
    }

    /** Игрок вышел: в лобби удаляем, в партии заменяем ботом, чтобы стол не встал. */
    public void disconnected(UUID id) {
        if (phase == Phase.LOBBY) {
            players.removeIf(pl -> pl.id.equals(id));
            if (idEquals(initiator, id) && !players.isEmpty()) initiator = players.get(0).id;
        } else {
            for (Player pl : players) {
                if (pl.id.equals(id) && !pl.bot) {
                    pl.bot = true;
                    pl.name = pl.name + " (вышел)";
                }
            }
            if (idEquals(initiator, id)) {
                for (Player pl : players) {
                    if (!pl.bot) { initiator = pl.id; break; }
                }
            }
        }
        sendAll();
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
            sendAll();
            return false;
        }
        players.remove(idx);
        if (players.isEmpty()) return true;
        if (idEquals(initiator, viewer.getUUID())) {
            for (Player pl : players) if (!pl.bot) { initiator = pl.id; break; }
        }
        if (turn >= players.size()) turn = turn % Math.max(1, players.size());
        sendAll();
        return false;
    }

    // ------------------------------------------------------------------ панель

    public Panel toPanel(ServerPlayer viewer) {
        int vi = indexOf(viewer.getUUID());
        if (vi < 0) return null;

        Panel p = new Panel("Домино");

        if (phase == Phase.LOBBY) {
            p.progress = "Сбор у стола";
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
                    p.button("Играть с мужиками", "domino_lobby_bots", "");
                    p.button("Играть с друзьями", "domino_lobby_friends", "");
                }
                p.button("Готово", "domino_ready", "", players.size() >= 2,
                    players.size() >= 2 ? null : "Нужно хотя бы двое");
            }
            // если в комнате с друзьями никого нет — можно выйти из лобби
            if (players.size() == 1 && contains(viewer.getUUID())) {
                p.button("Покинуть стол", "domino_leave", "");
            } else if (friendsMode && players.size() == 1) {
                p.button("Покинуть стол", "domino_leave", "");
            }
            p.close();
            return p;
        }

        Panel.Domino d = new Panel.Domino();
        Player me = players.get(vi);
        for (Tile t : me.hand) d.hand.add(new Panel.Tile(t.a, t.b));
        for (Tile t : board) d.board.add(new Panel.Tile(t.a, t.b));
        for (Pos pc : boardCoords) d.boardPos.add(new Panel.Pos(pc.x, pc.y));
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
        d.canDraw = d.yourTurn && bazaar.size() > 1 && !hasMove(me.hand);
        d.canPass = d.yourTurn && bazaar.size() <= 1 && !hasMove(me.hand);
        d.forcedFirst = forcedFirst != null ? new Panel.Tile(forcedFirst.a, forcedFirst.b) : null;

        for (int i = 0; i < players.size(); i++) {
            Player pl = players.get(i);
            Panel.PlayerInfo info = new Panel.PlayerInfo();
            info.name = pl.name;
            info.hand = pl.hand.size();
            info.score = pl.score;
            info.bot = pl.bot;
            info.turn = phase == Phase.PLAYING && i == turn;
            info.you = i == vi;
            d.players.add(info);
        }
        p.domino = d;

        switch (phase) {
            case PLAYING -> {
                p.progress = "Круг " + round + ". Ход: " + current().name;
                p.button("Взять", "domino_draw", "", d.canDraw,
                    d.canDraw ? null : "Брать можно только без хода и не последнюю костяшку");
                p.button("Пас", "domino_pass", "", d.canPass,
                    d.canPass ? null : "Пасовать можно только без хода и с пустым базаром");
            }
            case ROUND_END -> {
                p.progress = "Круг " + round + " окончен";
                p.button("Следующий круг", "domino_next", "");
            }
            default -> {
                p.progress = "Партия окончена";
                if (isInitiator(viewer)) p.button("Новая партия", "domino_again", "");
            }
        }
        // выйти из стола когда в комнате никого нет (друзья)
        if (players.size() == 1 && contains(viewer.getUUID())) {
            p.button("Покинуть стол", "domino_leave", "");
        }
        p.close();
        return p;
    }

    private String nameOf(UUID id) {
        for (Player p : players) if (p.id.equals(id)) return p.name;
        return "—";
    }

    public void sendAll() {
        if (server == null) return;
        for (Player pl : players) {
            if (pl.bot) continue;
            ServerPlayer sp = server.getPlayerList().getPlayer(pl.id);
            if (sp == null) continue;
            Panel p = toPanel(sp);
            if (p != null) Ui.send(sp, p);
        }
    }
}
