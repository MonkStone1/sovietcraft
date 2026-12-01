package ru.sovietcraft;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;

import ru.sovietcraft.core.GameClock;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import ru.sovietcraft.blocks.BenchBlock;
import ru.sovietcraft.ui.Ui;
import ru.sovietcraft.world.domino.DominoGame;
import ru.sovietcraft.world.domino.DominoSessions;
import ru.sovietcraft.world.domino.DominoTables;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Лавочка и доминошный стол: семечки, газета, партия в домино. По одному бонусу каждого вида в сутки
 * (итого не больше 3), бонус — +1 к партийному рейтингу, только в обычном режиме.
 */
public final class Bench {
    private static final int SEEDS = 1, PAPER = 2, DOMINO = 4;

    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final Map<UUID, Long> day = new HashMap<>();
        private final Map<UUID, Integer> used = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }
    private Bench() { }

    static {
        // оболочка: игра не знает про сеть, отправку панелей стола делает Bench
        DominoGame.presenter(g -> g.forEachViewer(Ui::send));
    }

    private static DominoTables tables() {
        return SovietWorld.active().registry(DominoTables.class, DominoTables::new);
    }

    private static DominoSessions sessions() {
        return SovietWorld.active().registry(DominoSessions.class, DominoSessions::new);
    }

    private static boolean claim(ServerPlayer p, int kind) {
        long day = new GameClock().day(p.getServer()).value();
        Long d = state().day.get(p.getUUID());
        if (d == null || d != day) { state().day.put(p.getUUID(), day); state().used.put(p.getUUID(), 0); }
        int mask = state().used.getOrDefault(p.getUUID(), 0);
        if ((mask & kind) != 0) return false;
        state().used.put(p.getUUID(), mask | kind);
        return true;
    }

    /** Предмет в руке при ПКМ по лавочке или столу. */
    public static void withItem(ServerPlayer p, ItemStack stack) {
        if (stack.is(Items.PUMPKIN_SEEDS)) {
            if (!claim(p, SEEDS)) { Chat.bar(p, "На сегодня семечек достаточно."); return; }
            stack.shrink(1);
            p.getFoodData().eat(2, 0.25f);
            if (!PlayerAccess.exempt(p)) SovietWorld.active().profile(p.getUUID()).changeRating(1);
            Chat.bar(p, "Вы лузгаете семечки на лавочке. Рейтинг +1.");
        } else if (stack.is(Items.PAPER)) {
            if (!claim(p, PAPER)) { Chat.bar(p, "Сегодняшнюю «Правду» вы уже прочли."); return; }
            stack.shrink(1);
            if (!PlayerAccess.exempt(p)) SovietWorld.active().profile(p.getUUID()).changeRating(1);
            Chat.say(p, "Вы прочитали «Правду». Передовица — о досрочном выполнении пятилетки. Рейтинг +1.", ChatFormatting.GRAY);
        } else {
            Chat.bar(p, "Не мусорьте!");
        }
    }

    /** Пустая рука по лавочке: сесть. Встать — Shift. */
    public static void sit(ServerPlayer p, BlockState state, BlockPos pos) {
        if (p.isPassenger() || p.isShiftKeyDown()) return;
        Direction facing = state.getValue(BenchBlock.FACING);
        Seat seat = new Seat(ModEntities.SEAT, p.level());
        // Верх лавочки — 15/16; ягодицы сидящего игрока выше точки посадки на 12/16.
        seat.setPos(pos.getX() + 0.5, pos.getY() + 0.1875, pos.getZ() + 0.5);
        if (!p.level().addFreshEntity(seat)) return;
        p.startRiding(seat, true);
        p.setYRot(facing.toYRot());
    }

    /** ПКМ по доминошному столу: создать/войти в партию. */
    public static void onTable(ServerPlayer p, BlockPos pos) {
        DominoGame g = tables().getOrCreate(p.getServer(), pos);
        if (!g.join(p)) return;
        sessions().put(p.getUUID(), g);
        g.refresh();
    }

    private static DominoGame session(ServerPlayer p) { return sessions().get(p.getUUID()); }

    private static boolean near(ServerPlayer p, DominoGame g) {
        if (g == null || !g.isNear(p)) {
            Chat.say(p, "Вы отошли от стола.", ChatFormatting.RED);
            return false;
        }
        return true;
    }

    public static void place(ServerPlayer p, String arg) {
        DominoGame g = session(p);
        if (!near(p, g)) return;
        try {
            int c = arg.indexOf(':');
            int index = Integer.parseInt(arg.substring(0, c));
            g.place(p, index, arg.substring(c + 1).equals("L"));
        } catch (RuntimeException ignored) { }
    }

    public static void draw(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.draw(p);
    }

    public static void pass(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.pass(p);
    }

    public static void lobbyBots(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.startBots(p);
    }

    public static void lobbyFriends(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.setFriends(p);
    }

    public static void ready(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.ready(p);
    }

    public static void nextRound(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.nextRound(p);
    }

    public static void newDomino(ServerPlayer p) {
        DominoGame g = session(p);
        if (near(p, g)) g.newGame(p);
    }

    public static void leave(ServerPlayer p) {
        DominoGame g = sessions().get(p.getUUID());
        if (g == null) {
            // искать по всем столам где игрок числится (на случай рассинхрона)
            g = tables().containing(p.getUUID());
            if (g == null) return;
        }
        boolean empty = g.leave(p);
        sessions().remove(p.getUUID());
        if (empty || g.isEmpty()) tables().remove(g);
        Chat.say(p, "Вы покинули стол.", ChatFormatting.GRAY);
    }

    /** Бонус за победу в круге — раз в сутки. */
    public static void reward(ServerPlayer p) {
        if (claim(p, DOMINO) && !PlayerAccess.exempt(p)) {
            SovietWorld.active().profile(p.getUUID()).changeRating(1);
            Chat.bar(p, "Победа в домино. Рейтинг +1.");
        }
    }

    /** Серверный тик: мужики ходят с задержкой. */
    public static void tick() {
        for (DominoGame g : tables().games()) g.tick();
    }

    /** Игрок вышел: убираем его из лобби или заменяем ботом. */
    public static void disconnected(ServerPlayer p) {
        DominoGame g = sessions().remove(p.getUUID());
        if (g != null) g.disconnected(p.getUUID());
    }

    // --------------------------------------------------------------- сохранение

    public static void reset() {
        state().day.clear();
        state().used.clear();
        tables().clear();
        sessions().clear();
    }

    public static void save(WorldState d) {
        d.bench().days().clear();
        d.bench().counts().clear();
        state().day.forEach((k, v) -> d.bench().days().put(k.toString(), v));
        state().used.forEach((k, v) -> d.bench().counts().put(k.toString(), v));
    }

    public static void load(WorldState d) {
        reset();
        d.bench().days().forEach((k, v) -> state().day.put(UUID.fromString(k), v));
        d.bench().counts().forEach((k, v) -> state().used.put(UUID.fromString(k), v));
    }
}
