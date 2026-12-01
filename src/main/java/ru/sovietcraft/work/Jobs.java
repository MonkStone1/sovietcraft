package ru.sovietcraft.work;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;


import ru.sovietcraft.education.Education;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.Medals;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Rating;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;


/** Должности: без нужного образования (и прописки) на место не сядешь. Зарплата и бонусы в плане зависят от должности. */
public final class Jobs {
    /** Разряд (1..6): +10 % к окладу за каждый разряд, растёт от стажа, курсов и рацпредложений. */
    public static final int MAX_RANK = 6;
    public static final int DAYS_PER_RANK = 30;
    public static final int REPRIMAND_LIMIT = 3;
    public static final int BAN_DAYS = 365;
    /** Стаж, за который платят премию: 30, 100 и 365 суток. */
    private static final int[] SENIORITY_BONUS_DAYS = { 30, 100, 365 };
    private static final int[] SENIORITY_BONUS_PAY = { 20, 50, 150 };

    public static Job current(ServerPlayer p) { return Job.of(SovietWorld.active().profile(p.getUUID()).career().job()); }
    public static String titleOf(ServerPlayer p) { Job j = current(p); return j == null ? "Ученик" : j.title(); }

    /** Оклад с учётом разряда: база × (10 + разряд) / 10. */
    public static int wageFor(ServerPlayer p) {
        Job j = current(p);
        if (j == null) return 0;
        return j.wage() * (10 + SovietWorld.active().profile(p.getUUID()).career().rank()) / 10;
    }

    public static int multiplier(ServerPlayer p, FiveYearPlan.Resource r) {
        Job j = current(p);
        return (j != null && j.boosts(r)) ? j.boost() : 1;
    }

    public static String statusLine(ServerPlayer p) {
        Job j = current(p);
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        String rank = "разряд " + c.rank() + ", стаж " + c.seniority() + " сут.";
        if (j == null) return "Должность: Ученик (отдел кадров у спавна; " + rank + ")";
        return "Должность: " + j.title() + ", " + wageFor(p) + " р./сутки (" + rank + ")";
    }

    /** Ежедневно: стаж, разряд, премии за выслугу, выговоры. */
    public static void daily(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Job j = current(p);
        if (j == null) { c.setSeniority(0); c.setJobSinceDay(-1); return; }

        long day = new GameClock().day(p.getServer()).value();
        if (c.jobSinceDay() < 0) c.setJobSinceDay(day);
        c.setSeniority(c.seniority() + 1);

        if (c.rank() < MAX_RANK && c.seniority() % DAYS_PER_RANK == 0) {
            c.setRank(c.rank() + 1);
            Chat.say(p, "Приказом по отделу кадров вам присвоен " + c.rank() + "-й разряд. Оклад вырос на 10 %.",
                ChatFormatting.GREEN);
            SovietWorld.active().profile(p.getUUID()).changeRating(5);
        }
        for (int i = 0; i < SENIORITY_BONUS_DAYS.length; i++) {
            if (c.seniority() != SENIORITY_BONUS_DAYS[i]) continue;
            int pay = SENIORITY_BONUS_PAY[i];
            Currency.give(p, Money.of(pay));
            MoneyJournal.add(p, "Премия за выслугу", Money.of(pay));
            SovietWorld.active().profile(p.getUUID()).changeRating(10);
            Chat.say(p, "Премия за выслугу " + c.seniority() + " сут.: " + pay + " р., рейтинг +10.",
                ChatFormatting.GOLD);
        }
        if (c.reprimands() >= REPRIMAND_LIMIT) {
            c.setReprimands(0);
            c.setJob(null);
            c.setSeniority(0);
            c.setJobSinceDay(-1);
            c.setJobBanUntil(day + BAN_DAYS);
            SovietWorld.active().profile(p.getUUID()).changeRating(-15);
            Chat.say(p, "Три выговора — снятие с должности «" + j.title() + "». На год вы отстранены "
                + "от руководящих мест, рейтинг −15.", ChatFormatting.RED);
        }
    }

    /** Выговор с занесением: три — снятие и год без должности. */
    public static void addReprimand(ServerPlayer p, String why) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (c.job() == null) return;
        c.setReprimands(c.reprimands() + 1);
        Chat.say(p, "Выговор с занесением (" + c.reprimands() + "/" + REPRIMAND_LIMIT + "): " + why,
            ChatFormatting.YELLOW);
    }

    /** Повышение разряда вне стажа (курсы, рацпредложения, внедрение). */
    public static void addRank(ServerPlayer p, int n, String why) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int before = c.rank();
        c.setRank(Math.min(MAX_RANK, c.rank() + n));
        if (c.rank() > before) {
            Chat.say(p, "Присвоен разряд " + c.rank() + " (" + why + "). Оклад вырос.", ChatFormatting.GREEN);
            SovietWorld.active().profile(p.getUUID()).changeRating(5);
        }
    }

    /** Ежедневная проверка: низкий рейтинг — снятие с должности. */
    public static void checkDismissal(ServerPlayer p) {
        Job j = current(p);
        if (j == null) return;
        int r = SovietWorld.active().profile(p.getUUID()).rating().value();
        if (r <= Rating.STARVATION_THRESHOLD || r < j.minRating()) {
            SovietWorld.active().profile(p.getUUID()).career().setJob(null);
            Chat.say(p, "Вы сняты с должности «" + j.title() + "» за несоответствие (партийный рейтинг).", ChatFormatting.RED);
        }
    }

    public static Panel openHr(ServerPlayer p) {
        Job cur = current(p);
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("Отдел кадров");
        pan.text(statusLine(p), Education.statusLine(p), "Партийный рейтинг: " + SovietWorld.active().profile(p.getUUID()).rating().value(),
                 "Выговоры: " + c.reprimands() + "/" + REPRIMAND_LIMIT + "; стаж: " + c.seniority() + " сут.",
                 "", "Наведите курсор на должность: там требования и бонусы. Без образования и прописки на место не сядешь.");
        for (Job j : Job.values()) {
            String why = j.check(p);
            boolean isCurrent = j == cur;
            String hint = j.title() + ": " + j.wage() + " р./сутки (с разрядом до "
                          + (j.wage() * (10 + MAX_RANK) / 10) + " р.).\nТребуется: " + j.requirements() + ".\n" + j.perk()
                          + (why != null ? "\nСейчас недоступно: " + why : "");
            pan.button(isCurrent ? j.title() + " (сейчас)" : j.title() + " · " + j.wage() + " р.", Command.of(Kind.JOB_APPLY, j.name()), why == null && !isCurrent, hint);
        }
        pan.button("Бригада", Command.of(Kind.BRIGADE), true, "Бригада коммунистического труда: общий план, премия всем или выговор всем.");
        pan.button("Курсы (повышение разряда)", Command.of(Kind.COURSES), true, "Платные курсы: 2 вопроса, +1 разряд. Стоимость " + Education.COURSE_FEE + " р.");
        pan.button("Уволиться", Command.of(Kind.JOB_QUIT), cur != null, cur == null ? "Вы нигде не работаете." : null);
        pan.close();
        return pan.build();
    }

    public static Panel apply(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.HR)) {
            Chat.say(p, "Устраиваться на работу нужно через отдел кадров.", ChatFormatting.RED);
            return null;
        }
        Job j = Job.of(arg);
        if (j == null) return null;
        String why = j.check(p);
        if (why != null) {
            Chat.say(p, "Отказано: " + why, ChatFormatting.RED);
        } else {
            Career c = SovietWorld.active().profile(p.getUUID()).career();
            c.setJob(j.name());
            c.setJobSinceDay(new GameClock().day(p.getServer()).value());
            c.setSeniority(0);
            c.setReprimands(0);
            Medals.inc(p, "hires");
            Chat.say(p, "Вы приняты на должность «" + j.title() + "». Зарплата " + wageFor(p) + " р./сутки.",
                ChatFormatting.GREEN);
        }
        return openHr(p);
    }

    public static Panel quit(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.HR)) return null;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        c.setJob(null);
        c.setSeniority(0);
        c.setJobSinceDay(-1);
        Chat.say(p, "Вы уволены по собственному желанию.", ChatFormatting.YELLOW);
        return openHr(p);
    }
}
