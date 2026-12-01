package ru.sovietcraft.ui;

import ru.sovietcraft.Campaign;
import ru.sovietcraft.HousingDaily;
import ru.sovietcraft.Medals;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Subbotnik;
import ru.sovietcraft.economy.Currency;
import ru.sovietcraft.economy.FiveYearPlan;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.education.Education;
import ru.sovietcraft.player.Career;
import ru.sovietcraft.player.PlayerProfile;
import ru.sovietcraft.player.Rating;
import ru.sovietcraft.player.Wallet;
import ru.sovietcraft.work.Job;
import ru.sovietcraft.world.Transport;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Собирает снимок «Личного дела» из профиля игрока и сервисов домена. */
public final class JournalBuilder {
    private JournalBuilder() { }

    /** Возвращает заполненный снимок «Личного дела» для игрока. */
    public static Journal build(ServerPlayer p) {
        SovietWorld world = SovietWorld.active();
        UUID id = p.getUUID();
        PlayerProfile profile = world.profile(id);
        world.ensureCase(p);
        Career c = profile.career();
        MinecraftServer server = p.getServer();
        long day = new GameClock().day(server).value();

        Journal j = new Journal();
        j.caseNo = c.caseNo();
        j.name = p.getGameProfile().getName();
        j.rubles = Currency.balance(p);
        j.talons = Wallet.count(p, ModItems.TALON);
        j.talonsGoods = Wallet.count(p, ModItems.TALON_GOODS);
        j.talonsTransport = Wallet.count(p, ModItems.TALON_TRANSPORT);
        j.rating = profile.rating().value();
        j.rank = Rating.rank(j.rating);
        j.grade = c.rank();
        j.seniority = c.seniority();
        j.brigade = c.brigade() == null ? "" : c.brigade();
        j.postgrad = Education.postgradShort(c.postgrad());

        j.planNo = FiveYearPlan.planNumber();
        j.planTarget = FiveYearPlan.targetAmount();
        j.planProgress = FiveYearPlan.progressOf(id);
        String target = FiveYearPlan.targetText();
        j.planTitle = target == null ? "Задача ещё не объявлена" : "Задача: " + target;
        j.planDays = target == null ? "" : "До отчёта: " + FiveYearPlan.daysLeft(server) + " сут.";
        j.subbotnik = Subbotnik.status(id, day);

        j.education.addAll(Education.educationLines(p));
        Job job = Job.of(c.job());
        if (job == null) {
            j.job.add("Работа: нет");
            j.job.add("Отдел кадров на площади");
        } else {
            j.job.add("Должность: " + job.title());
            j.job.add("Оклад: " + wageOf(job, c.rank()) + " р./сутки");
        }
        j.job.add("Разряд: " + c.rank() + " · стаж: " + c.seniority() + " сут.");
        if (!j.brigade.isEmpty()) j.job.add("Бригада: " + j.brigade);
        if (!j.postgrad.isEmpty()) j.job.add("Степень: " + j.postgrad);
        j.housing.addAll(HousingDaily.journalLines(p));
        j.transport.addAll(Transport.journalLines(p));
        j.campaign = Campaign.status();

        List<ServerPlayer> top = new ArrayList<>(server.getPlayerList().getPlayers());
        top.sort(java.util.Comparator.comparingInt((ServerPlayer sp) -> world.profile(sp.getUUID()).rating().value()).reversed());
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            ServerPlayer sp = top.get(i);
            Journal.Honor h = new Journal.Honor();
            h.place = i + 1;
            h.name = sp.getGameProfile().getName();
            h.rating = world.profile(sp.getUUID()).rating().value();
            h.rank = Rating.rank(h.rating);
            j.honor.add(h);
        }

        for (Medals.Medal m : Medals.Medal.values()) {
            Journal.Medal jm = new Journal.Medal();
            jm.id = m.id();
            jm.title = m.title;
            jm.desc = m.desc;
            jm.goal = m.goal;
            jm.earned = Medals.earned(c, m);
            jm.progress = jm.earned ? m.goal : Math.min(m.goal, Medals.progress(p, c, m));
            j.medals.add(jm);
        }

        j.notes.addAll(Education.notes(p));

        for (ru.sovietcraft.player.Ledger.Entry e : profile.ledger().entries()) {
            Journal.Entry je = new Journal.Entry();
            je.day = e.day(); je.text = e.text(); je.amount = e.amount();
            j.log.add(je);
        }
        return j;
    }

    /** Оклад с учётом разряда: та же формула, что у отдела кадров. */
    private static int wageOf(Job job, int rank) {
        return job.wage() * (10 + rank) / 10;
    }
}
