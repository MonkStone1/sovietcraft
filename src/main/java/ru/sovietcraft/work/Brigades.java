package ru.sovietcraft.work;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Ui;

import ru.sovietcraft.Ledger;
import ru.sovietcraft.Medals;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Бригада и бригадный подряд: 3–5 человек, общий план, общая премия или общий выговор.
 * Рейтинг бригады отдельный; три выполненных плана — «Бригада коммунистического труда».
 */
public final class Brigades {
    public static final int MIN_MEMBERS = 3;
    public static final int MAX_MEMBERS = 5;
    public static final int CREATE_FEE = 10;
    public static final int WIN_RATING = 10;
    public static final int WIN_PAY = 30;

    private static BrigadeRegistry registry() {
        return SovietWorld.active().registry(BrigadeRegistry.class, BrigadeRegistry::new);
    }

    private Brigades() { }

    private static String key(String name) { return name.toLowerCase(java.util.Locale.ROOT); }

    public static Brigade of(UUID id) {
        for (Brigade b : registry().values()) if (b.containsMember(id.toString())) return b;
        return null;
    }

    public static Brigade of(ServerPlayer p) { return of(p.getUUID()); }

    public static int size(Brigade b) { return b == null ? 0 : b.size(); }

    private static String nameOf(UUID id, MinecraftServer server) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p != null ? p.getGameProfile().getName() : id.toString().substring(0, 8);
    }

    // ------------------------------------------------------------------ окно

    public static void open(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        PanelBuilder pan = PanelBuilder.of("Бригада коммунистического труда");
        Brigade mine = of(p);
        if (mine != null) {
            pan.text("Ваша бригада: «" + mine.name() + "».",
                     "Бригадир: " + nameOf(mine.leader(), server) + "; состав: " + mine.size() + "/" + MAX_MEMBERS + ".",
                     "Рейтинг бригады: " + mine.rating() + "; выполнено планов: " + mine.wins() + ".",
                     "", "План бригады — сумма планов участников. Выполнили все — премия каждому ("
                       + WIN_PAY + " р., рейтинг +" + WIN_RATING + "). Не выполнили и наполовину — выговор всем.");
            pan.button("Выйти из бригады", Command.of(Kind.BRIGADE_LEAVE), true, mine.leader().equals(p.getUUID()) ? "Бригадир уходит — бригада расформировывается." : null);
        } else {
            pan.text("Бригада — 3–5 человек. Вступление бесплатное, создание — " + CREATE_FEE + " р.",
                     "Состав бригады: " + (registry().values().isEmpty() ? "бригад пока нет" : ""));
            for (Brigade b : registry().values()) {
                if (b.size() >= MAX_MEMBERS) continue;
                pan.button("Вступить: " + b.name() + " (" + b.size() + "/" + MAX_MEMBERS + ")", Command.of(Kind.BRIGADE_JOIN, b.name()), true, "Рейтинг бригады: " + b.rating() + "; планов выполнено: " + b.wins() + ".");
            }
            boolean canPay = Currency.balance(p) >= CREATE_FEE;
            pan.button("Создать бригаду · " + CREATE_FEE + " р.", Command.of(Kind.BRIGADE_CREATE), canPay, canPay ? "Введите название в чате: /ussr brigade <название>" : "Не хватает денег.");
        }
        pan.close();
        Ui.send(p, pan);
    }

    // --------------------------------------------------------------- действия

    public static void create(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.HR)) {
            Chat.say(p, "Бригаду создают в отделе кадров.", ChatFormatting.RED);
            open(p);
            return;
        }
        String name = arg == null ? "" : arg.trim();
        if (name.isEmpty()) {
            int n = 1;
            while (registry().contains(key("Бригада №" + n))) n++;
            name = "Бригада №" + n;
        }
        if (name.length() < 3 || name.length() > 24 || !name.matches("[\\p{L}\\p{N} _\\-]+")) {
            Chat.say(p, "Название бригады: 3–24 символа (буквы, цифры, пробел, дефис).", ChatFormatting.RED);
            open(p);
            return;
        }
        if (of(p) != null) {
            Chat.say(p, "Вы уже состоите в бригаде.", ChatFormatting.RED);
            open(p);
            return;
        }
        Brigade existing = registry().get(key(name));
        if (existing != null) {
            Chat.say(p, "Бригада с таким названием уже есть.", ChatFormatting.RED);
            open(p);
            return;
        }
        if (!Wallet.take(p, ModItems.RUBLE, CREATE_FEE)) {
            Chat.say(p, "Создание бригады стоит " + CREATE_FEE + " р.", ChatFormatting.RED);
            open(p);
            return;
        }
        Ledger.add(p, "Создание бригады", Money.of(-CREATE_FEE));
        Brigade b = Brigade.create(name, p.getUUID());
        registry().put(key(name), b);
        SovietWorld.active().profile(p.getUUID()).career().setBrigade(name);
        Chat.say(p, "Бригада «" + name + "» создана. Бригадир — вы. Нужно ещё " + (MIN_MEMBERS - 1) + " чел.", ChatFormatting.GREEN);
        open(p);
    }

    public static void join(ServerPlayer p, String arg) {
        Brigade b = arg == null ? null : registry().get(key(arg));
        if (b == null) { Chat.say(p, "Такой бригады нет.", ChatFormatting.RED); open(p); return; }
        if (of(p) != null) { Chat.say(p, "Вы уже в бригаде.", ChatFormatting.RED); open(p); return; }
        if (b.size() >= MAX_MEMBERS) { Chat.say(p, "В бригаде уже " + MAX_MEMBERS + " человек.", ChatFormatting.RED); open(p); return; }
        b.addMember(p.getUUID().toString());
        SovietWorld.active().profile(p.getUUID()).career().setBrigade(b.name());
        Chat.say(p, "Вы вступили в бригаду «" + b.name() + "». Общий план — общая ответственность.", ChatFormatting.GREEN);
        open(p);
    }

    public static void leave(ServerPlayer p) {
        Brigade b = of(p);
        if (b == null) { open(p); return; }
        b.removeMember(p.getUUID().toString());
        SovietWorld.active().profile(p.getUUID()).career().setBrigade(null);
        if (b.size() == 0) {
            registry().remove(key(b.name()));
            Chat.say(p, "Бригада «" + b.name() + "» расформирована.", ChatFormatting.YELLOW);
        } else if (b.leader().equals(p.getUUID())) {
            b.setLeader(UUID.fromString(b.members().get(0)));
            Chat.say(p, "Вы вышли из бригады. Бригадиром стал " + nameOf(b.leader(), p.getServer()) + ".", ChatFormatting.YELLOW);
        } else {
            Chat.say(p, "Вы вышли из бригады «" + b.name() + "».", ChatFormatting.YELLOW);
        }
        open(p);
    }

    // ----------------------------------------------------------------- итоги

    /** Вызывается из FiveYearPlan.settle: общий план бригады. */
    public static void settle(MinecraftServer server, int need) {
        for (Brigade b : registry().values()) {
            int online = 0, done = 0, sum = 0;
            for (String s : b.members()) {
                UUID id = UUID.fromString(s);
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p == null || PlayerAccess.exempt(p)) continue;
                online++;
                int pr = FiveYearPlan.progressOf(id);
                sum += pr;
                if (pr >= need) done++;
            }
            if (online < 2) continue;   // бригада должна работать вместе
            int avg = sum / online;
            if (done == online) {
                b.recordWin(WIN_RATING);
                for (String s : b.members()) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || PlayerAccess.exempt(p)) continue;
                    Currency.give(p, Money.of(WIN_PAY));
                    Ledger.add(p, "Премия бригады", Money.of(WIN_PAY));
                    SovietWorld.active().profile(p.getUUID()).changeRating(WIN_RATING);
                    Medals.inc(p, "brigade_wins");
                    Chat.say(p, "Бригада «" + b.name() + "» выполнила план на 100 %! Премия " + WIN_PAY
                        + " р., рейтинг +" + WIN_RATING + ".", ChatFormatting.GOLD);
                }
                if (b.wins() == 3) {
                    server.getPlayerList().broadcastSystemMessage(net.minecraft.network.chat.Component.literal(
                        "Бригада «" + b.name() + "» трижды выполнила план и удостоена звания "
                        + "«Бригада коммунистического труда»!").withStyle(ChatFormatting.GOLD), false);
                }
            } else if (avg < need / 2) {
                b.setRating(Math.max(0, b.rating() - 5));
                for (String s : b.members()) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || PlayerAccess.exempt(p)) continue;
                    SovietWorld.active().profile(p.getUUID()).changeRating(-5);
                    Jobs.addReprimand(p, "бригада «" + b.name() + "» не выполнила план (" + avg + "/" + need + ")");
                    Chat.say(p, "Бригада «" + b.name() + "» провалила план (" + avg + "/" + need
                        + "). Выговор всем, рейтинг −5.", ChatFormatting.RED);
                }
            } else {
                b.addRating(2);
                for (String s : b.members()) {
                    ServerPlayer p = server.getPlayerList().getPlayer(UUID.fromString(s));
                    if (p == null || PlayerAccess.exempt(p)) continue;
                    Chat.say(p, "Бригада «" + b.name() + "» выполнила план на " + (avg * 100 / need)
                        + " % (в среднем). Рейтинг бригады +2.", ChatFormatting.YELLOW);
                }
            }
        }
    }

    /** Строки для личного дела. */
    public static List<String> journalLines(ServerPlayer p) {
        Brigade b = of(p);
        if (b == null) return List.of("Бригада: нет", "Отдел кадров: создать или вступить");
        return List.of("Бригада: " + b.name() + " (" + b.size() + "/" + MAX_MEMBERS + ")",
            "Рейтинг " + b.rating() + " · планов выполнено " + b.wins());
    }

    // ------------------------------------------------------------- сохранение

    public static void save(WorldState d) {
        d.brigades().map().clear();
        d.brigades().map().putAll(registry().snapshot());
    }

    public static void load(WorldState d) {
        registry().reset();
        for (Map.Entry<String, Brigade> e : d.brigades().map().entrySet()) {
            Brigade b = e.getValue();
            if (b == null || b.name() == null || b.name().isBlank()) continue;
            b.normalize();
            registry().put(key(b.name()), b);
        }
    }
}
