package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import ru.sovietcraft.blocks.BenchBlock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Лавочка и доминошный стол: семечки, газета, партия в домино. По одному бонусу каждого вида в сутки
 * (итого не больше 3), бонус — +1 к партийному рейтингу, только в обычном режиме.
 */
public final class Bench {
    private static final int SEEDS = 1, PAPER = 2, DOMINO = 4;

    private static final Map<UUID, Long> DAY = new HashMap<>();
    private static final Map<UUID, Integer> USED = new HashMap<>();
    /** Столы с партиями: ключ — позиция доминошного стола. */
    private static final Map<BlockPos, DominoGame> TABLES = new HashMap<>();
    /** За каким столом сидит игрок. */
    private static final Map<UUID, DominoGame> SESSION = new HashMap<>();

    private Bench() { }

    private static boolean claim(ServerPlayer p, int kind) {
        long day = p.getServer().overworld().getDayTime() / 24000L;
        Long d = DAY.get(p.getUUID());
        if (d == null || d != day) { DAY.put(p.getUUID(), day); USED.put(p.getUUID(), 0); }
        int mask = USED.getOrDefault(p.getUUID(), 0);
        if ((mask & kind) != 0) return false;
        USED.put(p.getUUID(), mask | kind);
        return true;
    }

    /** Предмет в руке при ПКМ по лавочке или столу. */
    public static void withItem(ServerPlayer p, ItemStack stack) {
        if (stack.is(Items.PUMPKIN_SEEDS)) {
            if (!claim(p, SEEDS)) { Party.bar(p, "На сегодня семечек достаточно."); return; }
            stack.shrink(1);
            p.getFoodData().eat(2, 0.25f);
            if (!Party.exempt(p)) Party.add(p, 1);
            Party.bar(p, "Вы лузгаете семечки на лавочке. Рейтинг +1.");
        } else if (stack.is(Items.PAPER)) {
            if (!claim(p, PAPER)) { Party.bar(p, "Сегодняшнюю «Правду» вы уже прочли."); return; }
            stack.shrink(1);
            if (!Party.exempt(p)) Party.add(p, 1);
            Party.say(p, "Вы прочитали «Правду». Передовица — о досрочном выполнении пятилетки. Рейтинг +1.", ChatFormatting.GRAY);
        } else {
            Party.bar(p, "Не мусорьте!");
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
        DominoGame g = TABLES.get(pos);
        if (g == null) {
            g = new DominoGame(p.getServer(), pos);
            TABLES.put(pos, g);
        }
        if (!g.join(p)) return;
        SESSION.put(p.getUUID(), g);
        g.sendAll();
    }

    private static DominoGame session(ServerPlayer p) { return SESSION.get(p.getUUID()); }

    private static boolean near(ServerPlayer p, DominoGame g) {
        if (g == null || !g.isNear(p)) {
            Party.say(p, "Вы отошли от стола.", ChatFormatting.RED);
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
        DominoGame g = SESSION.get(p.getUUID());
        if (g == null) {
            // искать по всем столам где игрок числится (на случай рассинхрона)
            for (DominoGame gg : TABLES.values()) if (gg.contains(p.getUUID())) { g = gg; break; }
            if (g == null) return;
        }
        boolean empty = g.leave(p);
        SESSION.remove(p.getUUID());
        if (empty || g.isEmpty()) {
            TABLES.remove(g.getPos());
            Party.say(p, "Вы покинули стол.", ChatFormatting.GRAY);
            return;
        }
        Party.say(p, "Вы покинули стол.", ChatFormatting.GRAY);
    }

    /** Бонус за победу в круге — раз в сутки. */
    static void reward(ServerPlayer p) {
        if (claim(p, DOMINO) && !Party.exempt(p)) {
            Party.add(p, 1);
            Party.bar(p, "Победа в домино. Рейтинг +1.");
        }
    }

    /** Серверный тик: мужики ходят с задержкой. */
    public static void tick() {
        for (DominoGame g : TABLES.values()) g.tick();
    }

    /** Игрок вышел: убираем его из лобби или заменяем ботом. */
    public static void disconnected(ServerPlayer p) {
        DominoGame g = SESSION.remove(p.getUUID());
        if (g != null) g.disconnected(p.getUUID());
    }

    // --------------------------------------------------------------- сохранение

    static void reset() { DAY.clear(); USED.clear(); TABLES.clear(); SESSION.clear(); }

    static void save(Persistence.Data d) {
        d.benchDay.clear();
        d.benchCount.clear();
        DAY.forEach((k, v) -> d.benchDay.put(k.toString(), v));
        USED.forEach((k, v) -> d.benchCount.put(k.toString(), v));
    }

    static void load(Persistence.Data d) {
        reset();
        if (d.benchDay != null) d.benchDay.forEach((k, v) -> DAY.put(UUID.fromString(k), v));
        if (d.benchCount != null) d.benchCount.forEach((k, v) -> USED.put(UUID.fromString(k), v));
    }
}
