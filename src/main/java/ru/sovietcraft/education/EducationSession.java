package ru.sovietcraft.education;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.Kgb;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.ModSounds;
import ru.sovietcraft.Watchman;

import ru.sovietcraft.work.Jobs;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;

import java.util.*;

/** Сессия экзамена: вопросы, шпаргалка, подсказка соседа и разбор ответов. */
final class EducationSession {
    private EducationSession() { }

    static ExamSession session(UUID id) {
        var active = SovietWorld.active().profile(id).education().activeSession();
        return active instanceof ExamSession exam ? exam : null;
    }

    static void setSession(UUID id, ExamSession session) {
        SovietWorld.active().profile(id).education().setActiveSession(session);
    }

    static void clearSession(UUID id) {
        SovietWorld.active().profile(id).education().clearActiveSession();
    }

    static void reset() {
        for (var profile : SovietWorld.active().profiles()) profile.education().reset();
    }

    static ExamSession newSession(Stage st, Faculty f, Postgrad pg, SessionKind kind, String institution) {
        List<QuestionBank.Q> pool = new ArrayList<>(switch (kind) {
            case POSTGRAD -> QuestionBank.pool(pg);
            case COURSE -> QuestionBank.coursePool();
            default -> QuestionBank.pool(st, f);
        });
        Collections.shuffle(pool);
        ExamSession session = new ExamSession(st, pg, kind, institution, null,
            System.currentTimeMillis() + Education.SESSION_MS);
        for (QuestionBank.Q q : pool.subList(0, Math.min(Education.QUESTIONS, pool.size()))) {
            List<String> options = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(options);
            session.addQuestion(q.text(), options, options.indexOf(q.right()));
        }
        return session;
    }

    static Panel sendQuestion(ServerPlayer p, ExamSession s) {
        PanelBuilder pan = PanelBuilder.of(s.title());
        pan.progress("Вопрос " + (s.index() + 1) + " из " + s.questionCount());
        pan.text(s.currentQuestion());
        List<String> o = s.currentOptions();
        for (int i = 0; i < o.size(); i++) pan.button(o.get(i), Command.of(Kind.ANSWER, String.valueOf(i)));
        // шпаргалка и подсказка соседа: один верный ответ, без награды; шпаргалку 25 % выдаёт КГБ
        if (Wallet.count(p, ModItems.CHEATSHEET) > 0)
            pan.button("Шпаргалка (показать верный ответ)", Command.of(Kind.CHEAT), true, "Тратим одну шпаргалку");
        if (s.kind() == SessionKind.LESSON && neighborHelper(p, s.lessonId()) != null)
            pan.button("Подсказка соседа", Command.of(Kind.NEIGHBOR), true, "Сосед сдал этот урок; без награды");
        return pan.build();
    }

    static Panel finish(ServerPlayer p, ExamSession s) {
        clearSession(p.getUUID());
        if (s.kind() == SessionKind.LESSON)
            p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.35f);
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int total = s.questionCount();
        boolean pass = switch (s.kind()) {
            case COURSE -> s.correctAnswers() >= Education.COURSE_QUESTIONS;
            case LESSON -> s.correctAnswers() >= Education.LESSON_QUESTIONS;
            default -> s.correctAnswers() >= Education.PASS_MARK;
        };

        PanelBuilder pan = PanelBuilder.of("Результат: " + s.title());
        pan.text("Верных ответов: " + s.correctAnswers() + " из " + total + ".", "");
        if (pass) {
            if (s.kind() != SessionKind.LESSON) c.setRetryAt(0);
            if (s.kind() == SessionKind.COURSE) {
                boolean grew = c.rank() < Jobs.MAX_RANK;   // рейтинг даётся, только пока есть куда расти
                Jobs.addRank(p, 1, "курсы повышения квалификации");
                Currency.give(p, Money.of(10));
                MoneyJournal.add(p, "Курсы сданы", Money.of(10));
                if (grew) SovietWorld.active().profile(p.getUUID()).changeRating(3);
                pan.text("Курсы сданы! Присвоен разряд " + c.rank() + ", премия 10 р., рейтинг +3.");
            } else if (s.kind() == SessionKind.LESSON && s.lessonId() != null) {
                c.recordAttempt(s.lessonId());
                Lesson le = QuestionBank.lessonById(s.lessonId());
                boolean first = !c.hasLesson(s.lessonId());
                if (first) c.completeLesson(s.lessonId());
                if (first && EducationLessons.allCorePassed(c) && c.stage() == 3) {
                    c.setStage(4);
                    Currency.give(p, Money.of(Education.GENERAL_REWARD));
                    MoneyJournal.add(p, "Стипендия: общие дисциплины", Money.of(Education.GENERAL_REWARD));
                    SovietWorld.active().profile(p.getUUID()).changeRating(Education.GENERAL_RATING);
                    pan.text("Все общие дисциплины сданы! Общий курс закрыт: " + Education.GENERAL_REWARD
                             + " р. и рейтинг +" + Education.GENERAL_RATING + ".");
                }
                if (le != null) {
                    boolean cabinetDone = true;
                    for (Lesson o : QuestionBank.lessonsOfTeacher(le.teacher()))
                        if (!c.hasLesson(o.id())) { cabinetDone = false; break; }
                    if (first && cabinetDone) pan.text("Все уроки кабинета сданы — в «Зачётке» появится зачёт.");
                    pan.text("Урок сдан: " + le.title() + ".");
                }
            } else if (s.kind() == SessionKind.POSTGRAD && s.postgrad() != null) {
                c.setPostgrad(Math.max(c.postgrad(), s.postgrad().level()));
                c.setPostgradStudy(0);
                Jobs.addRank(p, 1, "учёная степень");
                Currency.give(p, Money.of(40));
                MoneyJournal.add(p, "Стипендия: степень", Money.of(40));
                SovietWorld.active().profile(p.getUUID()).changeRating(12);
                pan.text("Экзамен сдан! Вам присуждена степень «" + s.postgrad().shortTitle + "»: премия 40 р., "
                    + "рейтинг +12, разряд " + c.rank() + ".");
            } else {
                boolean extra = EducationLessons.extra(c);
                switch (s.stage()) {
                    case SCHOOL_1, SCHOOL_2, SCHOOL_3 -> c.setStage(Math.max(c.stage(), s.stage().number()));
                    case UNI_1 -> c.setStage(Math.max(c.stage(), 4));
                    case UNI_2 -> {
                        if (c.faculty() != null) c.addDegree(c.faculty());
                        c.setFaculty(null);
                    }
                }
                pan.text("Экзамен сдан!", reward(p, s.stage(), extra));
            }
        } else if (s.kind() == SessionKind.LESSON) {
            c.recordAttempt(s.lessonId());
            SovietWorld.active().profile(p.getUUID()).education()
                .setLessonRetryAt(s.lessonId(), System.currentTimeMillis() + Education.LESSON_RETRY_MS);
            boolean school = s.lessonId().startsWith("sch");
            pan.text("Нужно " + Education.LESSON_QUESTIONS + " верных из " + total + ". Пересдача через 60 с (или сразу за "
                     + (school ? Education.LESSON_RETRY_FEE_SCHOOL : Education.LESSON_RETRY_FEE_UNI) + " р.).");
        } else {
            c.setRetryAt(System.currentTimeMillis() + Education.RETRY_MS);
            pan.text("Экзамен не сдан. Перечитайте конспект: пересдача через 2 минуты"
                     + (s.kind() == SessionKind.POSTGRAD ? " (и новая оплата)." : s.stage() == Stage.UNI_2 && EducationLessons.extra(c) ? " (и новая оплата " + Education.EXAM_FEE + " р.)." : "."));
        }
        if (s.kind() == SessionKind.LESSON) {
            pan.button(pass ? "Дальше" : "К конспекту", Command.of(Kind.CLOSE));
        } else {
            pan.button(pass ? "Дальше" : "К конспекту", s.kind() == SessionKind.COURSE
                ? Command.of(Kind.CLOSE)
                : Command.of(Kind.STUDY, s.institution()));
        }
        pan.close();
        return pan.build();
    }

    static String reward(ServerPlayer p, Stage st, boolean extra) {
        int rubles, rating;
        String note = "";
        switch (st) {
            case SCHOOL_1, SCHOOL_2, SCHOOL_3 -> { rubles = 5; rating = 3; }
            case UNI_1 -> { rubles = 15; rating = 5; note = " (стипендия)"; }
            default -> {
                if (extra) { rubles = 10; rating = 5; note = " и новый диплом"; }
                else { rubles = 30; rating = 10; note = " и диплом"; }
            }
        }
        Currency.give(p, Money.of(rubles));
        MoneyJournal.add(p, st == Stage.UNI_1 || st == Stage.UNI_2 ? "Стипендия" : "Экзамен сдан", Money.of(rubles));
        SovietWorld.active().profile(p.getUUID()).changeRating(rating);
        return "Награда: " + rubles + " р." + note + ", партийный рейтинг +" + rating + ".";
    }

    static void cheat(ServerPlayer p) {
        ExamSession s = session(p.getUUID());
        if (s == null || s.index() >= s.questionCount()) return;
        if (!Wallet.take(p, ModItems.CHEATSHEET, 1)) {
            Chat.say(p, "Шпаргалки нет. Купить у вахтёра у входа в школу — " + Watchman.CHEATSHEET_PRICE + " р.",
                ChatFormatting.YELLOW);
            return;
        }
        Chat.say(p, "Шпаргалка: «" + s.currentCorrectAnswer() + "».", ChatFormatting.GRAY);
        if (p.getRandom().nextFloat() < 0.25f) {
            Chat.say(p, "Кажется, кто-то заметил бумажку…", ChatFormatting.DARK_GRAY);
            Kgb.schedule(p.getServer(), p, 600 + p.getRandom().nextInt(600));
        }
    }

    static void neighborHint(ServerPlayer p) {
        ExamSession s = session(p.getUUID());
        if (s == null || s.kind() != SessionKind.LESSON || s.lessonId() == null || s.index() >= s.questionCount()) return;
        ServerPlayer helper = neighborHelper(p, s.lessonId());
        if (helper == null) {
            Chat.say(p, "Рядом никого, кто сдал этот урок.", ChatFormatting.YELLOW);
            return;
        }
        Chat.say(p, helper.getGameProfile().getName() + " подсказывает: «"
            + s.currentCorrectAnswer() + "».", ChatFormatting.GRAY);
    }

    static ServerPlayer neighborHelper(ServerPlayer p, String lessonId) {
        if (lessonId == null) return null;
        Lesson le = QuestionBank.lessonById(lessonId);
        if (le == null) return null;
        for (ServerPlayer o : p.getServer().getPlayerList().getPlayers()) {
            if (o == p || !o.level().equals(p.level())) continue;
            if (!EducationLessons.inLessonRoom(o, le)) continue;
            if (SovietWorld.active().profile(o.getUUID()).career().hasLesson(lessonId)) return o;
        }
        return null;
    }
}
