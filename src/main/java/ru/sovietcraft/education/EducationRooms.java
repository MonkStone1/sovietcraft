package ru.sovietcraft.education;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.world.NpcRegistry;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Кабинеты и этажи: урок, кабинет преподавателя, школьные и университетские этажи. */
final class EducationRooms {
    private EducationRooms() { }

    static Panel openLessonNote(ServerPlayer p, String teacherId) {
        Teacher t = NpcRegistry.teacher(teacherId);
        if (t == null) return null;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<Lesson> ls = QuestionBank.lessonsOfTeacher(teacherId);
        Lesson nextCheck = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !EducationLessons.lessonOrderOk(c, nextCheck)) {
            Chat.say(p, "Сначала сдайте предыдущий урок этого кабинета (урок " + (nextCheck.number() - 1) + ").", ChatFormatting.RED);
            return null;
        }
        PanelBuilder pan = PanelBuilder.of("Конспекты · КАБ. " + t.cabinet());
        for (int i = 0; i < ls.size(); i++) {
            Lesson l = ls.get(i);
            pan.text("— " + l.number() + ". " + l.title());
            for (String line : l.note()) pan.text(line);
            if (i + 1 < ls.size()) pan.text("");
        }
        pan.close();
        return pan.build();
    }

    static Panel openCabinet(ServerPlayer p, Teacher t) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        String inst = t.id().startsWith("sch") ? "ШКОЛА №1" : "УНИВЕРСИТЕТ";
        List<Lesson> ls = QuestionBank.lessonsOfTeacher(t.id());
        Lesson nextCheck = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !EducationLessons.lessonOrderOk(c, nextCheck)) {
            Chat.say(p, "Сначала сдайте предыдущий урок этого кабинета (урок " + (nextCheck.number() - 1) + ").", ChatFormatting.RED);
            return null;
        }
        int done = EducationLessons.countPassed(c, ls);
        PanelBuilder pan = PanelBuilder.of(inst + " · КАБ. " + t.cabinet() + " · " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        pan.progress(floorLine(t.id()) + " · " + done + "/" + ls.size() + " уроков");
        for (Lesson l : ls)
            pan.text((c.hasLesson(l.id()) ? "[✓] " : "[ ] ") + l.number() + ". " + l.title());
        Lesson next = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { next = l; break; }
        if (next == null) {
            pan.text("", "Кабинет закрыт: все уроки сданы, зачёт поставлен.");
        } else {
            String blocked = EducationLessons.lessonBlockReason(c, next);
            boolean inRoom = EducationLessons.inLessonRoom(p, next);
            boolean order = EducationLessons.lessonOrderOk(c, next);
            boolean ok = blocked == null && inRoom && order;
            String hint = blocked != null ? blocked
                : !inRoom ? "Этот урок ведёт " + t.shortName() + ", каб. " + t.cabinet()
                : !order ? "Сначала сдайте предыдущий урок" : null;
            pan.button("Сдать урок " + next.number() + " · " + next.title(), Command.of(Kind.LESSON_START, next.id()), ok, hint);
        }
        if (t.id().equals("sch101") && c.stage() == 0 && EducationLessons.schoolStagePassed(c, 1))
            EducationPanels.examButton(pan, p, c, Stage.SCHOOL_1, null, SessionKind.REGULAR);
        if (t.id().equals("sch103") && c.stage() == 1 && EducationLessons.schoolStagePassed(c, 2))
            EducationPanels.examButton(pan, p, c, Stage.SCHOOL_2, null, SessionKind.REGULAR);
        pan.button("Конспект", Command.of(Kind.LESSON_NOTE, t.id()));
        pan.close();
        return pan.build();
    }

    static Panel openSchoolReform(ServerPlayer p, Career c) {
        List<Lesson> st1 = QuestionBank.schoolStageLessons(1);
        List<Lesson> st2 = QuestionBank.schoolStageLessons(2);
        List<Lesson> st3 = QuestionBank.schoolStageLessons(3);
        int d1 = EducationLessons.countPassed(c, st1) + EducationLessons.countPassed(c, st2);
        int d2 = EducationLessons.countPassed(c, st3);
        PanelBuilder pan = PanelBuilder.of("ШКОЛА №1");
        pan.text("1 этаж · Начальная и средняя школа: " + d1 + "/8",
                 "2 этаж · Старшая школа: " + d2 + "/8", "");
        Lesson next = EducationLessons.nextSchoolLesson(c);
        if (next != null) pan.text("Следующий урок: каб. " + cabinetOf(next) + " · " + next.title());
        if (c.stage() < 3) {
            for (int s = 1; s <= 3; s++) {
                if (c.stage() == s - 1 && EducationLessons.schoolStagePassed(c, s)) {
                    String where = s == 3 ? "директор (каб. 203)" : "классный руководитель (каб. " + (s == 1 ? "101" : "103") + ")";
                    pan.text("Этап закрыт: экзамен принимает " + where + ".");
                }
            }
        } else {
            pan.text("Школа окончена: аттестат зрелости получен.");
            pan.text("Дальше — университет: деканаты на 1–3 этажах (каб. 104, 204, 304).");
        }
        pan.button("1 этаж · Начальная и средняя · " + d1 + "/8", Command.of(Kind.STUDY_BACK, "school:1"));
        pan.button("2 этаж · Старшая школа · " + d2 + "/8", Command.of(Kind.STUDY_BACK, "school:2"));
        pan.close();
        return pan.build();
    }

    static Panel openSchoolFloor(ServerPlayer p, String arg) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int floor = "2".equals(arg) ? 2 : 1;
        PanelBuilder pan = PanelBuilder.of("ШКОЛА №1 · " + floor + " ЭТАЖ");
        pan.progress(floor == 1 ? "Начальная и средняя школа" : "Старшая школа");
        for (Teacher t : NpcRegistry.teachers()) {
            if (!t.id().startsWith("sch") || t.floor() != floor - 1) continue;
            if (t.id().equals("sch203")) {
                pan.button("203 · Директор · Громов", Command.of(Kind.STUDY_TEACHER, "sch203"), true, "Каб. 203 · Директор П. С. Громов");
                continue;
            }
            List<Lesson> ls = QuestionBank.lessonsOfTeacher(t.id());
            pan.button(t.cabinet() + " · " + surname(t.shortName()) + " · " + EducationLessons.countPassed(c, ls) + "/" + ls.size(), Command.of(Kind.STUDY_TEACHER, t.id()), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        if (floor == 2) pan.text("КАБ. 204 · Актовый зал");
        pan.button("Назад", Command.of(Kind.STUDY, "school"));
        pan.close();
        return pan.build();
    }

    static Panel openUniversityReform(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("УНИВЕРСИТЕТ");
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.button("В школу", Command.of(Kind.STUDY, "school"));
            pan.close(); return pan.build();
        }
        if (c.hasDegrees()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees()) t.add(EducationJournal.facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".");
        }
        int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
        pan.text("Приём: аттестат зрелости и рейтинг не ниже " + Education.REQUIRED_RATING + " (сейчас " + rating + ").",
                 "Общий курс одинаковый на всех факультетах: сдал один раз — зачёт стоит на всех.", "");
        if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + Education.QUESTIONS + " вопросов, нужно верных: "
                     + Education.PASS_MARK + ". Попытка стоит " + EducationPanels.feeForPost(c) + " р.", "");
            EducationPanels.examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
        } else if (c.faculty() != null) {
            Faculty f = Faculty.of(c.faculty());
            pan.text("Вы учитесь: " + EducationJournal.facultyTitle(c.faculty()) + " · " + EducationLessons.countPassed(c, QuestionBank.facultyLessons(f)) + "/12.",
                     "Диплом защищают у декана своего этажа (каб. 104, 204 или 304).", "");
        }
        pan.button("1 этаж · Горный · " + EducationJournal.facultyProgress(c, 0), Command.of(Kind.STUDY_BACK, "uni:1"));
        pan.button("2 этаж · Агрономический · " + EducationJournal.facultyProgress(c, 1), Command.of(Kind.STUDY_BACK, "uni:2"));
        pan.button("3 этаж · Строительный · " + EducationJournal.facultyProgress(c, 2), Command.of(Kind.STUDY_BACK, "uni:3"));
        EducationPanels.postgradButtons(pan, p, c);
        pan.close();
        return pan.build();
    }

    static Panel openUniversityFloor(ServerPlayer p, String arg) {
        int floor = "2".equals(arg) ? 2 : "3".equals(arg) ? 3 : 1;
        Faculty fac = Faculty.values()[floor - 1];
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("УНИВЕРСИТЕТ · " + floor + " ЭТАЖ · " + fac.shortTitle.toUpperCase(java.util.Locale.ROOT));
        pan.progress(switch (floor) { case 1 -> "Красный цвет этажа"; case 2 -> "Зелёный цвет этажа"; default -> "Синий цвет этажа"; }
                       + " · деканат — каб. " + floor + "04");
        for (Teacher t : NpcRegistry.teachers()) {
            if (!t.id().startsWith("uni" + floor)) continue;
            if (t.id().endsWith("04")) {
                pan.button(t.cabinet() + " · Деканат · " + surname(t.shortName()), Command.of(Kind.STUDY_TEACHER, t.id()), true, "Каб. " + t.cabinet() + " · Деканат · " + t.shortName());
                continue;
            }
            List<Lesson> ls = QuestionBank.lessonsOfTeacher(t.id());
            String name = t.id().substring(3).endsWith("01") ? "Общ. науки" : surname(t.shortName());
            pan.button(t.cabinet() + " · " + name + " · " + EducationLessons.countPassed(c, ls) + "/" + ls.size(), Command.of(Kind.STUDY_TEACHER, t.id()), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        pan.button("Назад", Command.of(Kind.STUDY, "university"));
        pan.close();
        return pan.build();
    }

    static String cabinetOf(Lesson le) {
        if ("uni-core".equals(le.teacher())) return "x01";
        return le.teacher().substring(3);
    }

    static String floorLine(String teacher) {
        return switch (teacher) {
            case "sch101", "sch102", "sch103", "sch104" -> "1 этаж · Начальная и средняя школа";
            case "sch201", "sch202", "sch203" -> "2 этаж · Старшая школа";
            case "uni101", "uni102", "uni103", "uni104" -> "1 этаж · Горный факультет";
            case "uni201", "uni202", "uni203", "uni204" -> "2 этаж · Агрономический факультет";
            default -> "3 этаж · Строительный факультет";
        };
    }

    static String surname(String shortName) {
        int i = shortName.lastIndexOf(' ');
        return i >= 0 ? shortName.substring(i + 1) : shortName;
    }
}
