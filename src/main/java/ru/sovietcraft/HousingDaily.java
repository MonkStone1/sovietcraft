package ru.sovietcraft;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.city.City;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.work.Jobs;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Житейские дела жильца: подъёмные, зарплата, квартплата, коммуналка, пенсия, соседи и записи в дневник. */
public final class HousingDaily {
    private HousingDaily() { }

    public static void noteSeen(ServerPlayer p, long day) {
        if (Housing.state(p.getUUID()).recordFirstDay(day)) {
            Currency.give(p, Money.of(Housing.WELCOME_RUBLES));
            MoneyJournal.add(p, "Подъёмные", Money.of(Housing.WELCOME_RUBLES));
            String tail = City.isLegacy()
                ? " Пропишитесь: присядьте и кликните по своей кровати пустой рукой (пошлина " + Housing.REG_FEE
                  + " р.). Без прописки со второго дня нет ни зарплаты, ни пайка."
                : " Жилплощадь выдаётся автоматически (ордер придёт, как только достроят город).";
            Chat.say(p, "Добро пожаловать в Союз! Выданы подъёмные: " + Housing.WELCOME_RUBLES + " р." + tail
                + " Личное дело — клавиша J; работу дают в отделе кадров.", ChatFormatting.GOLD);
        }
    }
    public static boolean canReceiveRation(ServerPlayer p, long day) {
        return Housing.registered(p) || Housing.state(p.getUUID()).isFirstDay(day);
    }
    public static int daysInUnion(ServerPlayer p) {
        var resident = Housing.state(p.getUUID());
        if (!resident.hasFirstDay()) return 0;
        long day = new GameClock().day(p.getServer()).value();
        return (int) Math.max(0, day - resident.firstDay());
    }
    public static void daily(ServerPlayer p) {
        Housing.Flat f = Housing.flatOf(p.getUUID());
        if (f == null) return;

        Jobs.daily(p);              // стаж, разряд, премии, выговоры
        Jobs.checkDismissal(p);
        int wage = Jobs.wageFor(p);
        int rent = f.size() == 1 ? Housing.RENT_SOLO : Housing.RENT_COMMUNAL;
        if (wage > 0) {
            Currency.give(p, Money.of(wage));
            MoneyJournal.add(p, "Зарплата", Money.of(wage));
            Chat.say(p, "Зарплата (" + Jobs.titleOf(p) + "): " + wage + " р.", ChatFormatting.YELLOW);
        } else {
            Chat.say(p, "Вы пока ученик без должности: зарплата не положена. Идите в отдел кадров (личное дело — клавиша J).", ChatFormatting.RED);
        }
        Posters.dailyPlan(p);   // плакат «Выполним пятилетку досрочно!»
        if (Wallet.take(p, ModItems.RUBLE, rent)) {
            MoneyJournal.add(p, "Квартплата", Money.of(-rent));
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Уплачено.");
            Chat.say(p, "Квартплата списана: " + rent + " р.", ChatFormatting.YELLOW);
        } else {
            Mail.sendTo(p, "ЖЭК", "Квитанция", "Квартплата " + rent + " р. Задолженность! Рейтинг снижен.");
            SovietWorld.active().profile(p.getUUID()).changeRating(-3);
            Chat.say(p, "Задолженность по квартплате! Соседи недовольны, рейтинг снижен.", ChatFormatting.RED);
        }

        // ЖЭК: коммунальные услуги (вода, свет) — раз в несколько дней, за талоны.
        long day = new GameClock().day(p.getServer()).value();
        if (day % Housing.UTILITIES_PERIOD == 0) {
            if (Wallet.take(p, ModItems.TALON, Housing.UTILITIES_TALONS)) {
                Medals.inc(p, "utilities");
                Chat.say(p, "ЖЭК: коммунальные услуги оплачены (" + Housing.UTILITIES_TALONS + " талон).", ChatFormatting.GRAY);
            } else {
                SovietWorld.active().profile(p.getUUID()).changeRating(-1);
                Chat.say(p, "ЖЭК: нет талонов на коммуналку. Отключили воду, соседи недовольны.", ChatFormatting.RED);
            }
        }

        // Пенсия: 1000 суток в Союзе, выплата раз в 30 суток.
        if (daysInUnion(p) >= Housing.PENSION_DAYS && day % Housing.PENSION_PERIOD == 0) {
            Currency.give(p, Money.of(Housing.PENSION_PAY));
            MoneyJournal.add(p, "Пенсия", Money.of(Housing.PENSION_PAY));
            Chat.say(p, "Пенсия ветерана: " + Housing.PENSION_PAY + " р. Спасибо за долгий труд.", ChatFormatting.GOLD);
        }

        if (f.size() >= 2 && p.getRandom().nextFloat() < 0.25f && Wallet.take(p, ModItems.TALON, 1)) {
            Chat.say(p, "У вас пропал талон с общей кухни. Подозрение падает на соседей...", ChatFormatting.RED);
            List<UUID> others = new ArrayList<>(f.residents());
            others.remove(p.getUUID());
            Collections.shuffle(others);
            for (UUID u : others) {
                ServerPlayer o = p.getServer().getPlayerList().getPlayer(u);
                if (o != null) {
                    Wallet.give(o, new ItemStack(ModItems.TALON));
                    Chat.say(o, "На кухне вам попался чужой талон. Совесть молчит.", ChatFormatting.GRAY);
                    break;
                }
            }
        }
    }

    public static String describe(ServerPlayer p) {
        Housing.Flat f = Housing.flatOf(p.getUUID());
        if (f == null) {
            if (Housing.state(p.getUUID()).isQueuedForHousing())
                return "Прописка: очередь на квартиру (место " + HousingQueue.queuePosition(p.getUUID()) + ")";
            return "Прописка: отсутствует (присядьте и кликните по кровати пустой рукой)";
        }
        List<String> names = new ArrayList<>();
        for (UUID u : f.residents()) {
            String name = Housing.state(u).name();
            names.add(name == null ? "неизвестный" : name);
        }
        String kind = f.size() == 1 ? "отдельная" : "коммуналка";
        int rent = f.size() == 1 ? Housing.RENT_SOLO : Housing.RENT_COMMUNAL;
        return "Прописка: " + f.label + " [" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] ("
            + kind + "; жильцы: " + String.join(", ", names) + "). Квартплата " + rent + " р./сутки";
    }
    public static List<String> journalLines(ServerPlayer p) {
        Housing.Flat f = Housing.flatOf(p.getUUID());
        if (f == null) {
            if (Housing.state(p.getUUID()).isQueuedForHousing())
                return List.of("Очередь на квартиру", "Место " + HousingQueue.queuePosition(p.getUUID()) + " · ждите ордер");
            return List.of("Не прописан", "Присядьте и кликните по кровати пустой рукой");
        }
        int rent = f.size() == 1 ? Housing.RENT_SOLO : Housing.RENT_COMMUNAL;
        return List.of(f.label, "[" + f.pos.getX() + ", " + f.pos.getY() + ", " + f.pos.getZ() + "] · жильцов: "
            + f.size() + " · квартплата " + rent + " р./сут.");
    }
}
