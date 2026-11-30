package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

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

    public enum Job {
        LABORER("Разнорабочий", 0, null, -1000, 10, 1, 0, 0, false, (FivePlan.Resource[]) null),
        FARMER("Колхозник", 1, null, -1000, 13, 2, 0, 0, false, FivePlan.Resource.GRAIN),
        MINER("Шахтёр", 2, null, -1000, 17, 2, 0, 0, false, FivePlan.Resource.COAL, FivePlan.Resource.IRON),
        ENGINEER("Инженер-горняк", 5, Education.Faculty.MINING, -1000, 30, 3, 0, 0, false,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON),
        AGRONOMIST("Агроном", 5, Education.Faculty.AGRO, -1000, 28, 3, 0, 0, false, FivePlan.Resource.GRAIN),
        FOREMAN("Прораб", 5, Education.Faculty.BUILD, -1000, 28, 2, 0, 0, false,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON, FivePlan.Resource.GRAIN),
        DIRECTOR("Директор", 5, null, 60, 45, 2, 0, 0, false,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON, FivePlan.Resource.GRAIN),
        GLAV_INZH("Главный инженер", 5, Education.Faculty.MINING, 70, 60, 3, 30, 0, false,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON, FivePlan.Resource.DIAMOND),
        NACH_TRESTA("Начальник треста", 5, null, 80, 85, 2, 100, 2, true,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON, FivePlan.Resource.GRAIN,
                FivePlan.Resource.DIAMOND, FivePlan.Resource.REDSTONE, FivePlan.Resource.LAPIS,
                FivePlan.Resource.GOODS),
        MINISTER("Министр", 5, null, 100, 120, 2, 365, 3, true,
                FivePlan.Resource.COAL, FivePlan.Resource.IRON, FivePlan.Resource.GRAIN,
                FivePlan.Resource.DIAMOND, FivePlan.Resource.REDSTONE, FivePlan.Resource.LAPIS,
                FivePlan.Resource.GOODS);

        public final String title;
        public final int minStage;
        public final Education.Faculty faculty;
        public final int minRating;
        public final int wage;
        public final int boost;
        public final int minSeniority;
        public final int minPostgrad;
        public final boolean nomenklatura;
        public final FivePlan.Resource[] boosted;

        Job(String title, int minStage, Education.Faculty faculty, int minRating, int wage, int boost,
            int minSeniority, int minPostgrad, boolean nomenklatura, FivePlan.Resource... boosted) {
            this.title = title; this.minStage = minStage; this.faculty = faculty;
            this.minRating = minRating; this.wage = wage; this.boost = boost;
            this.minSeniority = minSeniority; this.minPostgrad = minPostgrad;
            this.nomenklatura = nomenklatura;
            this.boosted = boosted == null ? new FivePlan.Resource[0] : boosted;
        }

        public static Job of(String name) {
            try { return name == null ? null : valueOf(name); } catch (IllegalArgumentException e) { return null; }
        }

        boolean boosts(FivePlan.Resource r) {
            for (FivePlan.Resource b : boosted) if (b == r) return true;
            return false;
        }

        String requirements() {
            List<String> r = new ArrayList<>();
            r.add("прописка");
            if (minStage >= 5) r.add(faculty != null ? "диплом: " + faculty.title : "диплом любого факультета");
            else if (minStage > 0) r.add(Education.Stage.values()[minStage - 1].title);
            if (minPostgrad > 0) r.add("степень: " + Education.Postgrad.values()[minPostgrad - 1].title);
            if (minSeniority > 0) r.add("стаж не менее " + minSeniority + " сут.");
            if (minRating > -1000) r.add("партийный рейтинг не ниже " + minRating);
            if (nomenklatura) r.add("партбилет (рейтинг " + Party.CARD_RATING + "+)");
            return String.join(", ", r);
        }

        String perk() {
            if (boosted.length == 0) return "Бонусов в плане нет.";
            List<String> n = new ArrayList<>();
            for (FivePlan.Resource b : boosted) n.add(boostName(b));
            return "В пятилетке засчитывается ×" + boost + ": " + String.join(", ", n) + ".";
        }

        private static String boostName(FivePlan.Resource b) {
            return switch (b) {
                case COAL -> "уголь";
                case IRON -> "железо";
                case GRAIN -> "пшеница";
                case DIAMOND -> "алмазы";
                case REDSTONE -> "редстоун";
                case LAPIS -> "лазурит";
                case GOODS -> "изделия";
            };
        }

        /** null — можно устроиться; иначе причина отказа. */
        String check(ServerPlayer p) {
            if (!Housing.registered(p)) return "Нужна прописка (присядьте и кликните по кровати пустой рукой).";
            Careers.Career c = Careers.get(p);
            if (minStage >= 5) {
                if (faculty != null ? !c.degrees.contains(faculty.name()) : c.degrees.isEmpty()) {
                    return faculty != null ? "Нужен диплом: " + faculty.title + "." : "Нужно высшее образование (диплом).";
                }
            } else if (c.stage < minStage) {
                return "Нужно образование: " + Education.Stage.values()[minStage - 1].title + ".";
            }
            if (minPostgrad > 0 && c.postgrad < minPostgrad) {
                return "Нужна учёная степень: " + Education.Postgrad.values()[minPostgrad - 1].title + ".";
            }
            if (minSeniority > 0 && c.seniority < minSeniority) {
                return "Нужен стаж не менее " + minSeniority + " сут. (сейчас " + c.seniority + ").";
            }
            int rating = Party.get(p.getUUID());
            if (rating < minRating) return "Нужен партийный рейтинг не ниже " + minRating + ".";
            if (nomenklatura && rating < Party.CARD_RATING) {
                return "Номенклатурная должность: нужен партбилет (рейтинг не ниже " + Party.CARD_RATING + ").";
            }
            long day = p.getServer().overworld().getDayTime() / 24000L;
            if (c.jobBanUntil > day) {
                return "Вы отстранены от должностей (решение о снятии) до " + (c.jobBanUntil - day) + " сут.";
            }
            return null;
        }
    }

    public static Job current(ServerPlayer p) { return Job.of(Careers.get(p).job); }
    public static String titleOf(ServerPlayer p) { Job j = current(p); return j == null ? "Ученик" : j.title; }

    /** Оклад с учётом разряда: база × (10 + разряд) / 10. */
    public static int wageFor(ServerPlayer p) {
        Job j = current(p);
        if (j == null) return 0;
        return j.wage * (10 + Careers.get(p).rank) / 10;
    }

    public static int multiplier(ServerPlayer p, FivePlan.Resource r) {
        Job j = current(p);
        return (j != null && j.boosts(r)) ? j.boost : 1;
    }

    public static String statusLine(ServerPlayer p) {
        Job j = current(p);
        Careers.Career c = Careers.get(p);
        String rank = "разряд " + c.rank + ", стаж " + c.seniority + " сут.";
        if (j == null) return "Должность: Ученик (отдел кадров у спавна; " + rank + ")";
        return "Должность: " + j.title + ", " + wageFor(p) + " р./сутки (" + rank + ")";
    }

    /** Ежедневно: стаж, разряд, премии за выслугу, выговоры. */
    public static void daily(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        Job j = current(p);
        if (j == null) { c.seniority = 0; c.jobSinceDay = -1; return; }

        long day = p.getServer().overworld().getDayTime() / 24000L;
        if (c.jobSinceDay < 0) c.jobSinceDay = day;
        c.seniority++;

        if (c.rank < MAX_RANK && c.seniority % DAYS_PER_RANK == 0) {
            c.rank++;
            Party.say(p, "Приказом по отделу кадров вам присвоен " + c.rank + "-й разряд. Оклад вырос на 10 %.",
                ChatFormatting.GREEN);
            Party.add(p, 5);
        }
        for (int i = 0; i < SENIORITY_BONUS_DAYS.length; i++) {
            if (c.seniority != SENIORITY_BONUS_DAYS[i]) continue;
            int pay = SENIORITY_BONUS_PAY[i];
            Currency.give(p, pay);
            Ledger.add(p, "Премия за выслугу", pay);
            Party.add(p, 10);
            Party.say(p, "Премия за выслугу " + c.seniority + " сут.: " + pay + " р., рейтинг +10.",
                ChatFormatting.GOLD);
        }
        if (c.reprimands >= REPRIMAND_LIMIT) {
            c.reprimands = 0;
            c.job = null;
            c.seniority = 0;
            c.jobSinceDay = -1;
            c.jobBanUntil = day + BAN_DAYS;
            Party.add(p, -15);
            Party.say(p, "Три выговора — снятие с должности «" + j.title + "». На год вы отстранены "
                + "от руководящих мест, рейтинг −15.", ChatFormatting.RED);
        }
    }

    /** Выговор с занесением: три — снятие и год без должности. */
    public static void addReprimand(ServerPlayer p, String why) {
        Careers.Career c = Careers.get(p);
        if (c.job == null) return;
        c.reprimands++;
        Party.say(p, "Выговор с занесением (" + c.reprimands + "/" + REPRIMAND_LIMIT + "): " + why,
            ChatFormatting.YELLOW);
    }

    /** Повышение разряда вне стажа (курсы, рацпредложения, внедрение). */
    public static void addRank(ServerPlayer p, int n, String why) {
        Careers.Career c = Careers.get(p);
        int before = c.rank;
        c.rank = Math.min(MAX_RANK, c.rank + n);
        if (c.rank > before) {
            Party.say(p, "Присвоен разряд " + c.rank + " (" + why + "). Оклад вырос.", ChatFormatting.GREEN);
            Party.add(p, 5);
        }
    }

    /** Ежедневная проверка: низкий рейтинг — снятие с должности. */
    public static void checkDismissal(ServerPlayer p) {
        Job j = current(p);
        if (j == null) return;
        int r = Party.get(p.getUUID());
        if (r <= Party.STARVATION_THRESHOLD || r < j.minRating) {
            Careers.get(p).job = null;
            Party.say(p, "Вы сняты с должности «" + j.title + "» за несоответствие (партийный рейтинг).", ChatFormatting.RED);
        }
    }

    public static void openHr(ServerPlayer p) {
        Job cur = current(p);
        Careers.Career c = Careers.get(p);
        Panel pan = new Panel("Отдел кадров");
        pan.text(statusLine(p), Education.statusLine(p), "Партийный рейтинг: " + Party.get(p.getUUID()),
                 "Выговоры: " + c.reprimands + "/" + REPRIMAND_LIMIT + "; стаж: " + c.seniority + " сут.",
                 "", "Наведите курсор на должность: там требования и бонусы. Без образования и прописки на место не сядешь.");
        for (Job j : Job.values()) {
            String why = j.check(p);
            boolean isCurrent = j == cur;
            String hint = j.title + ": " + j.wage + " р./сутки (с разрядом до "
                          + (j.wage * (10 + MAX_RANK) / 10) + " р.).\nТребуется: " + j.requirements() + ".\n" + j.perk()
                          + (why != null ? "\nСейчас недоступно: " + why : "");
            pan.button(isCurrent ? j.title + " (сейчас)" : j.title + " · " + j.wage + " р.",
                       "job_apply", j.name(), why == null && !isCurrent, hint);
        }
        pan.button("Бригада", "brigade", "", true,
                   "Бригада коммунистического труда: общий план, премия всем или выговор всем.");
        pan.button("Курсы (повышение разряда)", "courses", "", true,
                   "Платные курсы: 2 вопроса, +1 разряд. Стоимость " + Education.COURSE_FEE + " р.");
        pan.button("Уволиться", "job_quit", "", cur != null, cur == null ? "Вы нигде не работаете." : null);
        pan.close();
        Ui.send(p, pan);
    }

    public static void apply(ServerPlayer p, String arg) {
        if (!Npcs.near(p, Npcs.HR)) {
            Party.say(p, "Устраиваться на работу нужно через отдел кадров.", ChatFormatting.RED);
            return;
        }
        Job j = Job.of(arg);
        if (j == null) return;
        String why = j.check(p);
        if (why != null) {
            Party.say(p, "Отказано: " + why, ChatFormatting.RED);
        } else {
            Careers.Career c = Careers.get(p);
            c.job = j.name();
            c.jobSinceDay = p.getServer().overworld().getDayTime() / 24000L;
            c.seniority = 0;
            c.reprimands = 0;
            Medals.inc(p, "hires");
            Party.say(p, "Вы приняты на должность «" + j.title + "». Зарплата " + wageFor(p) + " р./сутки.",
                ChatFormatting.GREEN);
        }
        openHr(p);
    }

    public static void quit(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.HR)) return;
        Careers.Career c = Careers.get(p);
        c.job = null;
        c.seniority = 0;
        c.jobSinceDay = -1;
        Party.say(p, "Вы уволены по собственному желанию.", ChatFormatting.YELLOW);
        openHr(p);
    }
}
