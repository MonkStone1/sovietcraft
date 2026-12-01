package ru.sovietcraft.work;

import ru.sovietcraft.education.Faculty;
import ru.sovietcraft.education.Postgrad;
import ru.sovietcraft.education.Stage;
import ru.sovietcraft.Housing;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.Rating;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** Должность: требования к кандидату, оклад, надбавка за пятилетку и кадровые правила. */
public enum Job {
    LABORER("Разнорабочий", 0, null, -1000, 10, 1, 0, 0, false, (FiveYearPlan.Resource[]) null),
    FARMER("Колхозник", 1, null, -1000, 13, 2, 0, 0, false, FiveYearPlan.Resource.GRAIN),
    MINER("Шахтёр", 2, null, -1000, 17, 2, 0, 0, false, FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON),
    ENGINEER("Инженер-горняк", 5, Faculty.MINING, -1000, 30, 3, 0, 0, false,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON),
    AGRONOMIST("Агроном", 5, Faculty.AGRO, -1000, 28, 3, 0, 0, false, FiveYearPlan.Resource.GRAIN),
    FOREMAN("Прораб", 5, Faculty.BUILD, -1000, 28, 2, 0, 0, false,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON, FiveYearPlan.Resource.GRAIN),
    DIRECTOR("Директор", 5, null, 60, 45, 2, 0, 0, false,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON, FiveYearPlan.Resource.GRAIN),
    GLAV_INZH("Главный инженер", 5, Faculty.MINING, 70, 60, 3, 30, 0, false,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON, FiveYearPlan.Resource.DIAMOND),
    NACH_TRESTA("Начальник треста", 5, null, 80, 85, 2, 100, 2, true,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON, FiveYearPlan.Resource.GRAIN,
        FiveYearPlan.Resource.DIAMOND, FiveYearPlan.Resource.REDSTONE, FiveYearPlan.Resource.LAPIS,
        FiveYearPlan.Resource.GOODS),
    MINISTER("Министр", 5, null, 100, 120, 2, 365, 3, true,
        FiveYearPlan.Resource.COAL, FiveYearPlan.Resource.IRON, FiveYearPlan.Resource.GRAIN,
        FiveYearPlan.Resource.DIAMOND, FiveYearPlan.Resource.REDSTONE, FiveYearPlan.Resource.LAPIS,
        FiveYearPlan.Resource.GOODS);

    private final String title;
    private final int minStage;
    private final Faculty faculty;
    private final int minRating;
    private final int wage;
    private final int boost;
    private final int minSeniority;
    private final int minPostgrad;
    private final boolean nomenklatura;
    private final List<FiveYearPlan.Resource> boosted;

    Job(String title, int minStage, Faculty faculty, int minRating, int wage, int boost,
        int minSeniority, int minPostgrad, boolean nomenklatura, FiveYearPlan.Resource... boosted) {
        this.title = title;
        this.minStage = minStage;
        this.faculty = faculty;
        this.minRating = minRating;
        this.wage = wage;
        this.boost = boost;
        this.minSeniority = minSeniority;
        this.minPostgrad = minPostgrad;
        this.nomenklatura = nomenklatura;
        this.boosted = boosted == null ? List.of() : List.of(boosted);
    }

    /** Разбирает старое строковое имя должности; неизвестные значения не принимаются. */
    public static Job of(String name) {
        try {
            return name == null ? null : valueOf(name);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /** Отображаемое название должности. */
    public String title() { return title; }

    /** Базовый оклад без разрядной надбавки. */
    public int wage() { return wage; }

    /** Надбавка к зачёту ресурсов пятилетки. */
    public int boost() { return boost; }

    /** Минимальный рейтинг для назначения. */
    public int minRating() { return minRating; }

    boolean boosts(FiveYearPlan.Resource resource) {
        return boosted.contains(resource);
    }

    String requirements() {
        List<String> requirements = new ArrayList<>();
        requirements.add("прописка");
        if (minStage >= 5) requirements.add(faculty != null
            ? "диплом: " + faculty.title : "диплом любого факультета");
        else if (minStage > 0) requirements.add(Stage.values()[minStage - 1].title);
        if (minPostgrad > 0)
            requirements.add("степень: " + Postgrad.values()[minPostgrad - 1].title);
        if (minSeniority > 0) requirements.add("стаж не менее " + minSeniority + " сут.");
        if (minRating > -1000) requirements.add("партийный рейтинг не ниже " + minRating);
        if (nomenklatura) requirements.add("партбилет (рейтинг " + Rating.CARD_RATING + "+)");
        return String.join(", ", requirements);
    }

    String perk() {
        if (boosted.isEmpty()) return "Бонусов в плане нет.";
        List<String> names = new ArrayList<>();
        for (FiveYearPlan.Resource resource : boosted) names.add(boostName(resource));
        return "В пятилетке засчитывается ×" + boost + ": " + String.join(", ", names) + ".";
    }

    private static String boostName(FiveYearPlan.Resource resource) {
        return switch (resource) {
            case COAL -> "уголь";
            case IRON -> "железо";
            case GRAIN -> "пшеница";
            case DIAMOND -> "алмазы";
            case REDSTONE -> "редстоун";
            case LAPIS -> "лазурит";
            case GOODS -> "изделия";
        };
    }

    /** Возвращает null, если кандидат соответствует требованиям, иначе причину отказа. */
    String check(ServerPlayer player) {
        if (!Housing.registered(player))
            return "Нужна прописка (присядьте и кликните по кровати пустой рукой).";
        Career career = SovietWorld.active().profile(player.getUUID()).career();
        if (minStage >= 5) {
            if (faculty != null ? !career.hasDegree(faculty.name()) : !career.hasDegrees())
                return faculty != null ? "Нужен диплом: " + faculty.title + "."
                    : "Нужно высшее образование (диплом).";
        } else if (career.stage() < minStage) {
            return "Нужно образование: " + Stage.values()[minStage - 1].title + ".";
        }
        if (minPostgrad > 0 && career.postgrad() < minPostgrad)
            return "Нужна учёная степень: " + Postgrad.values()[minPostgrad - 1].title + ".";
        if (minSeniority > 0 && career.seniority() < minSeniority)
            return "Нужен стаж не менее " + minSeniority + " сут. (сейчас " + career.seniority() + ").";
        int rating = SovietWorld.active().profile(player.getUUID()).rating().value();
        if (rating < minRating) return "Нужен партийный рейтинг не ниже " + minRating + ".";
        if (nomenklatura && rating < Rating.CARD_RATING)
            return "Номенклатурная должность: нужен партбилет (рейтинг не ниже " + Rating.CARD_RATING + ").";
        long day = new GameClock().day(player.getServer()).value();
        if (career.jobBanUntil() > day)
            return "Вы отстранены от должностей (решение о снятии) до "
                + (career.jobBanUntil() - day) + " сут.";
        return null;
    }
}
