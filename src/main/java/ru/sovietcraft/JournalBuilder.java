package ru.sovietcraft;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Собирает снимок «Личного дела» игрока из всех систем мода. */
final class JournalBuilder {
    static Journal build(ServerPlayer p) {
        Careers.ensureCase(p);
        Careers.Career c = Careers.get(p);
        UUID id = p.getUUID();
        MinecraftServer server = p.getServer();
        long day = server.overworld().getDayTime() / 24000L;

        Journal j = new Journal();
        j.caseNo = c.caseNo;
        j.name = p.getGameProfile().getName();
        j.rubles = Currency.balance(p);
        j.talons = Party.count(p, ModItems.TALON);
        j.talonsGoods = Party.count(p, ModItems.TALON_GOODS);
        j.talonsTransport = Party.count(p, ModItems.TALON_TRANSPORT);
        j.rating = Party.get(id);
        j.rank = Party.rank(j.rating);
        j.grade = c.rank;
        j.seniority = c.seniority;
        j.brigade = c.brigade == null ? "" : c.brigade;
        j.postgrad = Education.postgradShort(c.postgrad);

        j.planNo = FivePlan.planNumber();
        j.planTarget = FivePlan.targetAmount();
        j.planProgress = FivePlan.progressOf(id);
        String target = FivePlan.targetText();
        j.planTitle = target == null ? "Задача ещё не объявлена" : "Задача: " + target;
        j.planDays = target == null ? "" : "До отчёта: " + FivePlan.daysLeft(server) + " сут.";
        j.subbotnik = Subbotnik.status(id, day);

        j.education.addAll(Education.educationLines(p));
        Jobs.Job job = Jobs.current(p);
        if (job == null) {
            j.job.add("Работа: нет");
            j.job.add("Отдел кадров на площади");
        } else {
            j.job.add("Должность: " + job.title);
            j.job.add("Оклад: " + Jobs.wageFor(p) + " р./сутки");
        }
        j.job.add("Разряд: " + c.rank + " · стаж: " + c.seniority + " сут.");
        Brigade.B br = Brigade.of(p);
        if (br != null) j.job.add("Бригада: " + br.name);
        if (!j.postgrad.isEmpty()) j.job.add("Степень: " + j.postgrad);
        j.housing.addAll(Housing.journalLines(p));
        j.transport.addAll(Transport.journalLines(p));
        j.campaign = Campaign.status();

        List<ServerPlayer> top = new ArrayList<>(server.getPlayerList().getPlayers());
        top.sort(java.util.Comparator.comparingInt((ServerPlayer sp) -> Party.get(sp.getUUID())).reversed());
        for (int i = 0; i < Math.min(5, top.size()); i++) {
            ServerPlayer sp = top.get(i);
            Journal.Honor h = new Journal.Honor();
            h.place = i + 1;
            h.name = sp.getGameProfile().getName();
            h.rating = Party.get(sp.getUUID());
            h.rank = Party.rank(h.rating);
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

        for (Ledger.Entry e : Ledger.list(id)) {
            Journal.Entry je = new Journal.Entry();
            je.day = e.day; je.text = e.text; je.amount = e.amount;
            j.log.add(je);
        }
        return j;
    }
}
