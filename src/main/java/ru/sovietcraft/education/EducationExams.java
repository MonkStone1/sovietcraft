package ru.sovietcraft.education;

import ru.sovietcraft.ui.Panel;

import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.Npcs;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Экзамены и поступление: выбор факультета, аспирантура, курсы и приём ответов. */
final class EducationExams {
    private EducationExams() { }

    static Panel chooseFaculty(ServerPlayer p, String arg) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Faculty f = Faculty.of(arg);
        if (f == null || c.stage() < 3 || c.faculty() != null || c.hasDegree(f.name())) return null;
        if (SovietWorld.active().profile(p.getUUID()).rating().value() < Education.REQUIRED_RATING) { return EducationPanels.open(p, "university"); }
        if (EducationLessons.extra(c)) {
            if (!Wallet.take(p, ModItems.RUBLE, Education.ENROLL_FEE)) {
                Chat.say(p, "Не хватает денег: поступление стоит " + Education.ENROLL_FEE + " р.", ChatFormatting.RED);
                return EducationPanels.open(p, "university");
            }
            MoneyJournal.add(p, "Поступление", Money.of(-Education.ENROLL_FEE));
        }
        c.setFaculty(f.name());
        Chat.say(p, "Вы зачислены: " + f.title + (EducationLessons.extra(c) ? " (за " + Education.ENROLL_FEE + " р.)." : "."), ChatFormatting.GREEN);
        return EducationPanels.open(p, "university");
    }

    static Panel enrollPostgrad(ServerPlayer p, String arg) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int lvl;
        try { lvl = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        Postgrad pg = Postgrad.ofLevel(lvl);
        if (pg == null || !c.hasDegrees() || c.faculty() != null || c.postgradStudy() > 0 || lvl != c.postgrad() + 1) return null;
        if (!Npcs.nearInstitution(p, "university")) {
            Chat.say(p, "Зачисление проводит профессор в университете.", ChatFormatting.RED);
            return null;
        }
        if (SovietWorld.active().profile(p.getUUID()).rating().value() < Education.REQUIRED_RATING) {
            Chat.say(p, "Нужен партийный рейтинг не ниже " + Education.REQUIRED_RATING + ".", ChatFormatting.RED);
            return EducationPanels.open(p, "university");
        }
        int fee = Education.POSTGRAD_FEE[c.postgrad()];
        if (!Wallet.take(p, ModItems.RUBLE, fee)) {
            Chat.say(p, "Не хватает денег: поступление стоит " + fee + " р.", ChatFormatting.RED);
            return EducationPanels.open(p, "university");
        }
        MoneyJournal.add(p, "Поступление: " + pg.shortTitle, Money.of(-fee));
        c.setPostgradStudy(lvl);
        Chat.say(p, "Вы зачислены: " + pg.title + " (за " + fee + " р.).", ChatFormatting.GREEN);
        return EducationPanels.open(p, "university");
    }

    static Panel startExam(ServerPlayer p, String arg) {
        int n;
        try { n = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        if (n >= 100) { return startPostExam(p, n); }

        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Stage st = EducationLessons.nextStage(c);
        if (st == null || n != st.number()) return null;

        // реформа: допуск к итоговому экзамену только при всех уроках этапа
        if (EducationPanels.reformSchool(c)) {
            boolean ok = switch (st) {
                case SCHOOL_1 -> EducationLessons.schoolStagePassed(c, 1);
                case SCHOOL_2 -> EducationLessons.schoolStagePassed(c, 2);
                case SCHOOL_3 -> EducationLessons.schoolStagePassed(c, 3);
                case UNI_1 -> EducationLessons.allCorePassed(c);
                case UNI_2 -> {
                    Faculty ff = Faculty.of(c.faculty());
                    yield ff != null && EducationLessons.facultyPassed(c, ff)
                        && c.hasLab(ff.name()) && c.hasDiplomaWork(ff.name());
                }
            };
            if (!ok) {
                Chat.say(p, "Допуск к экзамену не выдан: сначала сдайте все уроки этапа.", ChatFormatting.RED);
                return null;
            }
        }

        if (!Npcs.nearInstitution(p, st.institution)) {
            Chat.say(p, "Экзамен принимают только в аудитории: подойдите к учителю или профессору.", ChatFormatting.RED);
            return null;
        }
        Faculty f = Faculty.of(c.faculty());
        if (st.institution.equals("university") && f == null) return null;

        UUID id = p.getUUID();
        long now = System.currentTimeMillis();
        ExamSession s = EducationSession.session(id);
        if (s != null && (s.kind() != SessionKind.REGULAR || s.stage() != st || s.isExpired(now))) { EducationSession.clearSession(id); s = null; }
        if (s == null) {
            long left = c.retryAt() - now;
            if (left > 0) {
                Chat.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                return EducationPanels.open(p, st.institution);
            }
            int fee = EducationPanels.feeFor(c, st);
            if (fee > 0) {
                if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                    Chat.say(p, "Экзамен платный: нужно " + fee + " р.", ChatFormatting.RED);
                    return EducationPanels.open(p, st.institution);
                }
                MoneyJournal.add(p, "Экзамен: диплом", Money.of(-fee));
                Chat.say(p, "Оплачена попытка экзамена: " + fee + " р.", ChatFormatting.YELLOW);
            }
            s = EducationSession.newSession(st, f, null, SessionKind.REGULAR, st.institution);
            EducationSession.setSession(id, s);
        }
        return EducationSession.sendQuestion(p, s);
    }

    static Panel startPostExam(ServerPlayer p, int n) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Postgrad pg = Postgrad.ofLevel(n - 100);
        if (pg == null || c.postgradStudy() != pg.level()) return null;
        if (!Npcs.nearInstitution(p, "university")) {
            Chat.say(p, "Экзамен принимают только в университете: подойдите к профессору.", ChatFormatting.RED);
            return null;
        }
        UUID id = p.getUUID();
        long now = System.currentTimeMillis();
        ExamSession s = EducationSession.session(id);
        if (s != null && (s.kind() != SessionKind.POSTGRAD || s.postgrad() != pg || s.isExpired(now))) { EducationSession.clearSession(id); s = null; }
        if (s == null) {
            long left = c.retryAt() - now;
            if (left > 0) {
                Chat.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                return EducationPanels.open(p, "university");
            }
            int fee = EducationPanels.feeForPost(c);
            if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                Chat.say(p, "Попытка платная: нужно " + fee + " р.", ChatFormatting.RED);
                return EducationPanels.open(p, "university");
            }
            MoneyJournal.add(p, "Экзамен: степень", Money.of(-fee));
            s = EducationSession.newSession(null, null, pg, SessionKind.POSTGRAD, "university");
            EducationSession.setSession(id, s);
        }
        return EducationSession.sendQuestion(p, s);
    }

    static Panel startCourses(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.HR)) {
            Chat.say(p, "Курсы ведут в отделе кадров.", ChatFormatting.RED);
            return null;
        }
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (c.job() == null) {
            Chat.say(p, "Курсы повышения квалификации — только для работающих.", ChatFormatting.RED);
            return null;
        }
        UUID id = p.getUUID();
        ExamSession s = EducationSession.session(id);
        if (s != null && s.kind() == SessionKind.COURSE) {
            if (System.currentTimeMillis() <= s.expiresAt()) { return EducationSession.sendQuestion(p, s); }
            EducationSession.clearSession(id);
        }
        long today = new GameClock().day(p.getServer()).value();
        if (c.counter("course_day", -1) == (int) today) {
            Chat.say(p, "Курсы проходят раз в сутки. Приходите завтра.", ChatFormatting.RED);
            return null;
        }
        if (!Wallet.take(p, ModItems.RUBLE, Education.COURSE_FEE)) {
            Chat.say(p, "Курсы платные: " + Education.COURSE_FEE + " р.", ChatFormatting.RED);
            return null;
        }
        c.setCounter("course_day", (int) today);
        MoneyJournal.add(p, "Курсы", Money.of(-Education.COURSE_FEE));
        s = EducationSession.newSession(null, null, null, SessionKind.COURSE, "hr");
        s.clearQuestions();
        List<QuestionBank.Q> pool = new ArrayList<>(QuestionBank.coursePool());
        Collections.shuffle(pool);
        for (QuestionBank.Q q : pool.subList(0, Math.min(Education.COURSE_QUESTIONS, pool.size()))) {
            List<String> opts = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(opts);
            s.addQuestion(q.text(), opts, opts.indexOf(q.right()));
        }
        s.setExpiresAt(System.currentTimeMillis() + Education.SESSION_MS);
        EducationSession.setSession(id, s);
        return EducationSession.sendQuestion(p, s);
    }

    static Panel answer(ServerPlayer p, String arg) {
        ExamSession s = EducationSession.session(p.getUUID());
        if (s == null) return null;
        if (s.isExpired(System.currentTimeMillis())) {
            EducationSession.clearSession(p.getUUID());
            Chat.say(p, "Время экзамена вышло. Начните заново.", ChatFormatting.RED);
            return null;
        }
        if (s.kind() == SessionKind.LESSON) {
            Lesson le = QuestionBank.lessonById(s.lessonId());
            if (le == null || !EducationLessons.inLessonRoom(p, le)) {
                EducationLabs.recordTruancy(p);
                EducationSession.clearSession(p.getUUID());
                Chat.say(p, "Вы покинули аудиторию: урок аннулирован.", ChatFormatting.RED);
                return null;
            }
        } else if (!Npcs.nearPlace(p, s.institution())) {
            EducationSession.clearSession(p.getUUID());
            Chat.say(p, "Вы покинули аудиторию: экзамен аннулирован.", ChatFormatting.RED);
            return null;
        }
        int choice;
        try { choice = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        if (choice < 0 || choice >= s.currentOptions().size()) return null;

        return s.answer(choice) ? EducationSession.sendQuestion(p, s) : EducationSession.finish(p, s);
    }
}
