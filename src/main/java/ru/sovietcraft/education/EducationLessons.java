package ru.sovietcraft.education;

import ru.sovietcraft.ui.Panel;

import ru.sovietcraft.city.City;
import ru.sovietcraft.city.CityGeometry;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.ModSounds;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.sounds.SoundSource;

import java.util.*;

/** Уроки: порядок кабинетов, доступность, запуск урока и следующий урок школы. */
final class EducationLessons {
    private EducationLessons() { }

    static Stage nextStage(Career c) {
        if (c.stage() < 3) return Stage.values()[c.stage()];
        if (c.faculty() == null) return null;
        return c.stage() == 3 ? Stage.UNI_1 : Stage.UNI_2;
    }

    static boolean extra(Career c) { return c.hasDegrees(); }

    static boolean allCorePassed(Career c) {
        for (Lesson l : QuestionBank.coreLessons()) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    static boolean schoolStagePassed(Career c, int stage) {
        for (Lesson l : QuestionBank.schoolStageLessons(stage)) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    static boolean facultyPassed(Career c, Faculty f) {
        for (Lesson l : QuestionBank.facultyLessons(f)) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    static int countPassed(Career c, List<Lesson> ls) {
        int n = 0;
        for (Lesson l : ls) if (c.hasLesson(l.id())) n++;
        return n;
    }

    static boolean inLessonRoom(ServerPlayer p, Lesson le) {
        BlockPos l = City.toLocal(p.blockPosition());
        if (l == null) return City.isLegacy();   // старый мир без города: кабинет не отслеживаем
        if ("uni-core".equals(le.teacher())) {
            for (String t : QuestionBank.coreTeachers())
                if (CityGeometry.insideRoom(t, l.getX(), l.getY(), l.getZ())) return true;
            return false;
        }
        return CityGeometry.insideRoom(le.teacher(), l.getX(), l.getY(), l.getZ());
    }

    static boolean lessonOrderOk(Career c, Lesson le) {
        if (le.number() <= 1) return true;
        for (Lesson other : QuestionBank.lessonsOfTeacher(le.teacher()))
            if (other.number() == le.number() - 1) return c.hasLesson(other.id());
        return true;
    }

    static String lessonBlockReason(Career c, Lesson le) {
        String id = le.id();
        if (id.startsWith("sch2")) {
            if (c.stage() < 2) return "Сначала окончите среднюю школу (каб. 103–104).";
            return null;
        }
        if (id.startsWith("sch1")) return null;
        if (id.startsWith("uni-core-")) {
            if (c.stage() < 3) return "Сначала окончите школу: нужен аттестат зрелости.";
            return null;
        }
        Faculty f = QuestionBank.facultyOf(le);
        if (f != null) {
            if (c.stage() < 4) return "Сначала сдайте четыре общих дисциплины (каб. x01).";
            if (c.faculty() == null) return "Сначала поступите на факультет у декана (каб. x04).";
            if (!c.faculty().equals(f.name())) return "Это не ваш факультет: урок «" + le.title() + "» ведут на «" + f.title + "».";
        }
        return null;
    }

    static Panel startLesson(ServerPlayer p, String arg) {
        Lesson le = QuestionBank.lessonById(arg);
        if (le == null) return null;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (c.hasLesson(le.id())) {
            Chat.say(p, "Урок «" + le.title() + "» уже сдан.", ChatFormatting.YELLOW);
            return null;
        }
        if ("sch102-2".equals(le.id()) && !Wallet.take(p, Items.OAK_PLANKS, Education.PRACTICE_PLANKS)) {
            Chat.say(p, "К уроку «Труд» нужно принести 8 досок.", ChatFormatting.RED);
            return null;
        }
        String blocked = lessonBlockReason(c, le);
        if (blocked != null) { EducationLabs.returnPlanks(p, le); Chat.say(p, blocked, ChatFormatting.RED); return null; }
        if (!lessonOrderOk(c, le)) {
            EducationLabs.returnPlanks(p, le);
            Chat.say(p, "Сначала сдайте предыдущий урок этого кабинета.", ChatFormatting.RED);
            return null;
        }
        if (!inLessonRoom(p, le)) {
            EducationLabs.returnPlanks(p, le);
            Chat.say(p, "Урок сдаётся в кабинете преподавателя.", ChatFormatting.RED);
            return null;
        }
        var educationState = SovietWorld.active().profile(p.getUUID()).education();
        long now = System.currentTimeMillis();
        long until = educationState.lessonRetryAt(le.id());
        boolean school = le.id().startsWith("sch");
        int fee = school ? Education.LESSON_RETRY_FEE_SCHOOL : Education.LESSON_RETRY_FEE_UNI;
        if (until > now) {
            if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                EducationLabs.returnPlanks(p, le);
                Chat.say(p, "Пересдача возможна через " + ((until - now) / 1000 + 1) + " с. (ускорить — " + fee + " р.)", ChatFormatting.RED);
                return null;
            }
            MoneyJournal.add(p, "Досрочная пересдача: " + le.title(), Money.of(-fee));
            Chat.say(p, "Оплачена досрочная пересдача: " + fee + " р.", ChatFormatting.YELLOW);
            educationState.clearLessonRetryAt(le.id());
        }
        UUID id = p.getUUID();
        EducationSession.clearSession(id);   // одновременно только один урок/экзамен
        List<QuestionBank.Q> pool = new ArrayList<>(le.questions());
        Collections.shuffle(pool);
        ExamSession s = new ExamSession(null, null, SessionKind.LESSON,
            school ? "school" : "university", le.id(), now + Education.LESSON_SESSION_MS);
        for (QuestionBank.Q q : pool.subList(0, Math.min(Education.LESSON_QUESTIONS, pool.size()))) {
            List<String> options = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(options);
            s.addQuestion(q.text(), options, options.indexOf(q.right()));
        }
        EducationSession.setSession(id, s);
        p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.0f);
        return EducationSession.sendQuestion(p, s);
    }

    static Lesson nextSchoolLesson(Career c) {
        for (int st = 1; st <= 3; st++)
            for (Lesson l : QuestionBank.schoolStageLessons(st))
                if (!c.hasLesson(l.id())) return l;
        return null;
    }
}
