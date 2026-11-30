package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Бригада и бригадный подряд: 3–5 человек, общий план, общая премия или общий выговор.
 * Рейтинг бригады отдельный; три выполненных плана — «Бригада коммунистического труда».
 */
public final class Brigade {
    public static final int MIN_MEMBERS = 3;
    public static final int MAX_MEMBERS = 5;
    public static final int CREATE_FEE = 10;
    public static final int WIN_RATING = 10;
    public static final int WIN_PAY = 30;

    /** Данные бригады (сериализуются в состояние мира). */
    public static final class B {
        public String name = "";
        public UUID leader;
        public Set<String> members = new LinkedHashSet<>();
        public int rating;
        public int wins;
    }

    private static final Map<String, B> MAP = new LinkedHashMap<>();

    private Brigade() { }

    private static String key(String name) { return name.toLowerCase(java.util.Locale.ROOT); }

    public static B of(UUID id) {
        for (B b : MAP.values()) if (b.members.contains(id.toString())) return b;
        return null;
    }

    public static B of(ServerPlayer p) { return of(p.getUUID()); }

    public static List<B> all() { return new ArrayList<>(MAP.values()); }

    public static int size(B b) { return b == null ? 0 : b.members.size(); }

    private static String nameOf(UUID id, MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p != null ? p.getGameProfile().getName() : id.toString().substring(0, 8);
    }

    // ------------------------------------------------------------------ окно

    public static void open(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        Panel pan = new Panel("Бригада коммунистического труда");
        B mine = of(p);
        if (mine != null) {
            pan.text("Ваша бригада: «" + mine.name + "».",
                     "Бригадир: " + nameOf(mine.leader, server) + "; состав: " + mine.members.size() + "/" + MAX_MEMBERS + ".",
                     "Рейтинг бригады: " + mine.rating + "; выполнено планов: " + mine.wins + ".",
                     "", "План бригады — сумма планов участников. Выполнили все — премия каждому ("
                       + WIN_PAY + " р., рейтинг +" + WIN_RATING + "). Не выполнили и наполовину — выговор всем.");
            pan.button("Выйти из бригады", "brigade_leave", "", true,
                       mine.leader.equals(p.getUUID()) ? "Бригадир уходит — бригада расформировывается." : null);
        } else {
            pan.text("Бригада — 3–5 человек. Вступление бесплатное, создание — " + CREATE_FEE + " р.",
                     "Состав бригады: " + (MAP.isEmpty() ? "бригад пока нет" : ""));
            for (B b : MAP.values()) {
                if (b.members.size() >= MAX_MEMBERS) continue;
                pan.button("Вступить: " + b.name + " (" + b.members.size() + "/" + MAX_MEMBERS + ")",
                           "brigade_join", b.name, true,
                           "Рейтинг бригады: " + b.rating + "; планов выполнено: " + b.wins + ".");
            }
            boolean canPay = Currency.balance(p) >= CREATE_FEE;
            pan.button("Создать бригаду · " + CREATE_FEE + " р.", "brigade_create", "", canPay,
                       canPay ? "Введите название в чате: /ussr brigade <название>" : "Не хватает денег.");
        }
        pan.close();
        Ui.send(p, pan);
    }

    // --------------------------------------------------------------- действия

    public static void create(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.HR)) {
            Party.say(p, "Бригаду создают в отделе кадров.", ChatFormatting.RED);
            open(p);
            return;
        }
        String name = arg == null ? "" : arg.trim();
        if (name.isEmpty()) name = "Бригада №" + (MAP.size() + 1);
        if (name.length() < 3 || name.length() > 24 || !name.matches("[\\p{L}\\p{N} _\\-]+")) {
            Party.say(p, "Название бригады: 3–24 символа (буквы, цифры, пробел, дефис).", ChatFormatting.RED);
            open(p);
            return;
        }
        if (of(p) != null) {
            Party.say(p, "Вы уже состоите в бригаде.", ChatFormatting.RED);
            open(p);
            return;
        }
        B existing = MAP.get(key(name));
        if (existing != null) {
            Party.say(p, "Бригада с таким названием уже есть.", ChatFormatting.RED);
            open(p);
            return;
        }
        if (!Party.take(p, ModItems.RUBLE, CREATE_FEE)) {
            Party.say(p, "Создание бригады стоит " + CREATE_FEE + " р.", ChatFormatting.RED);
            open(p);
            return;
        }
        Ledger.add(p, "Создание бригады", -CREATE_FEE);
        B b = new B();
        b.name = name;
        b.leader = p.getUUID();
        b.members.add(p.getUUID().toString());
        MAP.put(key(name), b);
        Careers.get(p).brigade = name;
        Party.say(p, "Бригада «" + name + "» создана. Бригадир — вы. Нужно ещё " + (MIN_MEMBERS - 1) + " чел.", ChatFormatting.GREEN);
        open(p);
    }

    public static void join(ServerPlayer p, String arg) {
        B b = arg == null ? null : MAP.get(key(arg));
        if (b == null) { Party.say(p, "Такой бригады нет.", ChatFormatting.RED); open(p); return; }
        if (of(p) != null) { Party.say(p, "Вы уже в бригаде.", ChatFormatting.RED); open(p); return; }
        if (b.members.size() >= MAX_MEMBERS) { Party.say(p, "В бригаде уже " + MAX_MEMBERS + " человек.", ChatFormatting.RED); open(p); return; }
        b.members.add(p.getUUID().toString());
        Careers.get(p).brigade = b.name;
        Party.say(p, "Вы вступили в бригаду «" + b.name + "». Общий план — общая ответственность.", ChatFormatting.GREEN);
        open(p);
    }

    public static void leave(ServerPlayer p) {
        B b = of(p);
        if (b == null) { open(p); return; }
        b.members.remove(p.getUUID().toString());
        Careers.get(p).brigade = null;
        if (b.members.isEmpty()) {
            MAP.remove(key(b.name));
            Party.say(p, "Бригада «" + b.name + "» расформирована.", ChatFormatting.YELLOW);
        } else if (b.leader.equals(p.getUUID())) {
            b.leader = UUID.fromString(b.members.iterator().next());
            Party.say(p, "Вы вышли из бригады. Бригадиром стал " + nameOf(b.leader, p.getServer()) + ".", ChatFormatting.YELLOW);
        } else {
            Party.say(p, "Вы вышли из бригады «" + b.name + "».", ChatFormatting.YELLOW);
        }
        open(p);
    }

    // ----------------------------------------------------------------- итоги

    /** Вызывается из FivePlan.settle: общий план бригады. */
    public static void settle(MinecraftServer server, int need) {
        for (B b : MAP.values()) {
            int online = 0, done = 0, half = 0, sum = 0;
            for (String s : b.members) {
                UUID id = UUID.fromString(s);
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p == null || Party.exempt(p)) continue;
                online++;
                int pr = FivePlan.progressOf(id);
                sum += pr;
                if (pr >= need) done++;
                if (pr >= need / 2) half++;
            }
            if (online < 2) continue;   // бригада должна работать вместе
            int avg = sum / online;
            if (done == online) {
                b.wins++;
                b.rating += WIN_RATING;
                for (String s : b.members) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || Party.exempt(p)) continue;
                    Currency.give(p, WIN_PAY);
                    Ledger.add(p, "Премия бригады", WIN_PAY);
                    Party.add(p, WIN_RATING);
                    Medals.inc(p, "brigade_wins");
                    Party.say(p, "Бригада «" + b.name + "» выполнила план на 100 %! Премия " + WIN_PAY
                        + " р., рейтинг +" + WIN_RATING + ".", ChatFormatting.GOLD);
                }
                if (b.wins == 3) {
                    server.getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Бригада «" + b.name + "» трижды выполнила план и удостоена звания "
                        + "«Бригада коммунистического труда»!").withStyle(ChatFormatting.GOLD), false);
                }
            } else if (avg < need / 2) {
                b.rating = Math.max(0, b.rating - 5);
                for (String s : b.members) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || Party.exempt(p)) continue;
                    Party.add(p, -5);
                    Jobs.addReprimand(p, "бригада «" + b.name + "» не выполнила план (" + avg + "/" + need + ")");
                    Party.say(p, "Бригада «" + b.name + "» провалила план (" + avg + "/" + need
                        + "). Выговор всем, рейтинг −5.", ChatFormatting.RED);
                }
            } else {
                b.rating += 2;
                for (String s : b.members) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || Party.exempt(p)) continue;
                    Party.say(p, "Бригада «" + b.name + "» выполнила план на " + (avg * 100 / need)
                        + " % (в среднем). Рейтинг бригады +2.", ChatFormatting.YELLOW);
                }
            }
        }
    }

    /** Строки для личного дела. */
    public static List<String> journalLines(ServerPlayer p) {
        B b = of(p);
        if (b == null) return List.of("Бригада: нет", "Отдел кадров: создать или вступить");
        return List.of("Бригада: " + b.name + " (" + b.members.size() + "/" + MAX_MEMBERS + ")",
            "Рейтинг " + b.rating + " · планов выполнено " + b.wins);
    }

    // ------------------------------------------------------------- сохранение

    static void save(Persistence.Data d) {
        d.brigades.clear();
        d.brigades.putAll(MAP);
    }

    static void load(Persistence.Data d) {
        MAP.clear();
        if (d.brigades != null) {
            for (Map.Entry<String, B> e : d.brigades.entrySet()) {
                B b = e.getValue();
                if (b == null || b.name == null || b.name.isBlank()) continue;
                if (b.members == null) b.members = new LinkedHashSet<>();
                MAP.put(key(b.name), b);
            }
        }
    }
}