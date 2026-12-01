package ru.sovietcraft.education;

import ru.sovietcraft.ui.Journal;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/** Личное дело и конспекты: строки журнала, заметки этапов и прогресс по факультетам. */
final class EducationJournal {
    private EducationJournal() { }

    static String facultyTitle(String name) {
        Faculty f = Faculty.of(name);
        return f == null ? "—" : f.title;
    }

    static String postgradTitle(int lvl) {
        Postgrad p = Postgrad.ofLevel(lvl);
        return p == null ? "—" : p.shortTitle;
    }

    static String postgradShort(int lvl) {
        Postgrad p = Postgrad.ofLevel(lvl);
        return p == null ? "" : p.shortTitle;
    }

    static String statusLine(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        String school = c.stage() >= 3 ? "среднее (аттестат)" : c.stage() == 0 ? "нет" : c.stage() == 1 ? "начальная школа" : "средняя школа";
        StringBuilder sb = new StringBuilder("Образование: ").append(school);
        if (c.hasDegrees()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees()) t.add(facultyTitle(d));
            sb.append("; высшее: ").append(String.join(", ", t));
        }
        if (c.faculty() != null) sb.append("; учится: ").append(facultyTitle(c.faculty()));
        if (c.postgrad() > 0) sb.append("; ").append(postgradTitle(c.postgrad()));
        else if (c.postgradStudy() > 0) sb.append("; учится: ").append(Postgrad.ofLevel(c.postgradStudy()).shortTitle);
        return sb.toString();
    }

    static List<String> educationLines(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<String> out = new ArrayList<>();
        if (EducationPanels.reformSchool(c)) {
            if (c.stage() >= 3) out.add("Школа №1: аттестат зрелости получен");
            else {
                int lo = EducationLessons.countPassed(c, QuestionBank.schoolStageLessons(1)) + EducationLessons.countPassed(c, QuestionBank.schoolStageLessons(2));
                int hi = EducationLessons.countPassed(c, QuestionBank.schoolStageLessons(3));
                out.add("Школа №1: 1 этаж " + lo + "/8 · 2 этаж " + hi + "/8");
                Lesson next = EducationLessons.nextSchoolLesson(c);
                if (next != null) out.add("Следующий урок: каб. " + EducationRooms.cabinetOf(next) + ", " + next.title());
            }
            if (c.faculty() != null) {
                List<Lesson> fl = QuestionBank.facultyLessons(Faculty.of(c.faculty()));
                out.add("Университет: " + facultyTitle(c.faculty()) + " · " + EducationLessons.countPassed(c, fl) + "/12"
                        + (EducationLessons.allCorePassed(c) ? " (общие 4/4 — перезачёт)" : ""));
                out.add("Дипломная работа: " + (c.hasDiplomaWork(c.faculty()) ? "сдана" : "не сдана")
                        + (c.hasDiplomaWork(c.faculty()) ? "" : " (" + EducationLabs.diplomaDescription(Faculty.of(c.faculty())) + ")"));
            } else if (c.stage() >= 3 && !c.hasDegrees()) out.add("Университет: не поступил(а) · деканаты: каб. 104, 204, 304");
            for (String d : c.degrees()) out.add("Диплом: " + facultyTitle(d));
            if (c.postgrad() > 0) out.add("Степень: " + postgradTitle(c.postgrad()));
            else if (c.postgradStudy() > 0) out.add("Учится: " + Postgrad.ofLevel(c.postgradStudy()).shortTitle);
            return out;
        }
        out.add("Школа: " + (c.stage() >= 3 ? "среднее (аттестат)" : c.stage() == 0 ? "не начата"
            : c.stage() == 1 ? "начальная окончена" : "средняя окончена"));
        if (!c.hasDegrees()) out.add("Высшее: нет");
        for (String d : c.degrees()) out.add("Диплом: " + facultyTitle(d));
        if (c.faculty() != null) out.add("Учится: " + facultyTitle(c.faculty()));
        if (c.postgrad() > 0) out.add("Степень: " + postgradTitle(c.postgrad()));
        else if (c.postgradStudy() > 0) out.add("Учится: " + Postgrad.ofLevel(c.postgradStudy()).shortTitle);
        if (c.postgradStudy() == 0 && c.postgrad() < 3 && c.hasDegrees())
            out.add("Аспирантура: доступна в университете");
        return out;
    }

    static List<Lesson> lessonsOf(String... teachers) {
        List<Lesson> out = new ArrayList<>();
        for (String t : teachers) out.addAll(QuestionBank.lessonsOfTeacher(t));
        return out;
    }

    static List<Journal.Note> notes(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<Journal.Note> list = new ArrayList<>();
        if (EducationPanels.reformSchool(c)) {
            List<Lesson> core = QuestionBank.coreLessons();
            list.add(groupNote("Начальная школа · каб. 101–102", "Нач. школа", c, lessonsOf("sch101", "sch102")));
            list.add(groupNote("Средняя школа · каб. 103–104", "Сред. школа", c, lessonsOf("sch103", "sch104")));
            list.add(groupNote("Старшая школа · каб. 201–202", "Старш. школа", c, lessonsOf("sch201", "sch202")));
            list.add(groupNote("Горный · общие дисциплины", "Гор. общие", c, core));
            list.add(groupNote("Горный · геология", "Гор. геология", c, lessonsOf("uni102")));
            list.add(groupNote("Горный · горное дело", "Гор. горное дело", c, lessonsOf("uni103")));
            list.add(groupNote("Агро · общие дисциплины", "Агро. общие", c, core));
            list.add(groupNote("Агро · агрономия", "Агро. агрономия", c, lessonsOf("uni202")));
            list.add(groupNote("Агро · механизация", "Агро. механизация", c, lessonsOf("uni203")));
            list.add(groupNote("Строй · общие дисциплины", "Стр. общие", c, core));
            list.add(groupNote("Строй · материалы", "Стр. материалы", c, lessonsOf("uni302")));
            list.add(groupNote("Строй · конструкции", "Стр. конструкции", c, lessonsOf("uni303")));
            for (Postgrad pg : Postgrad.values()) {
                int status = c.postgrad() >= pg.level() ? 2 : c.postgradStudy() == pg.level() ? 1 : 0;
                list.add(postgradNote(pg, status));
            }
            return list;
        }

        list.add(note("Начальная школа", "Нач. школа", c.stage() >= 1 ? 2 : 1, Stage.SCHOOL_1, null, null));
        list.add(note("Средняя школа", "Сред. школа", c.stage() >= 2 ? 2 : c.stage() == 1 ? 1 : 0, Stage.SCHOOL_2, null, null));
        list.add(note("Аттестат зрелости", "Аттестат", c.stage() >= 3 ? 2 : c.stage() == 2 ? 1 : 0, Stage.SCHOOL_3, null, null));

        boolean uni1Open = c.stage() >= 4 || (c.stage() == 3 && c.faculty() != null);
        list.add(note("Университет: общий курс", "Общий курс", c.stage() >= 4 ? 2 : uni1Open ? 1 : 0, Stage.UNI_1, null, null));

        for (Faculty f : Faculty.values()) {
            int status = c.hasDegree(f.name()) ? 2 : f.name().equals(c.faculty()) ? 1 : 0;
            list.add(note("Диплом: " + f.shortTitle, f.noteTitle, status, Stage.UNI_2, f, null));
        }
        for (Postgrad pg : Postgrad.values()) {
            int status = c.postgrad() >= pg.level() ? 2 : c.postgradStudy() == pg.level() ? 1 : 0;
            list.add(note(pg.title, pg.shortTitle, status, null, null, pg));
        }
        return list;
    }

    static Journal.Note note(String title, String shortTitle, int status, Stage stage, Faculty f, Postgrad pg) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle; n.status = status;
        if (status > 0) {
            if (pg != null) n.lines.addAll(QuestionBank.lesson(pg));
            else n.lines.addAll(QuestionBank.lesson(stage, f));
        }
        return n;
    }

    static Journal.Note postgradNote(Postgrad pg, int status) {
        Journal.Note n = new Journal.Note();
        n.title = pg.title; n.shortTitle = pg.shortTitle; n.status = status;
        if (status > 0) n.lines.addAll(QuestionBank.lesson(pg));
        return n;
    }

    static Journal.Note groupNote(String title, String shortTitle, Career c, List<Lesson> ls) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle;
        int done = EducationLessons.countPassed(c, ls);
        n.status = done == 0 ? 0 : done == ls.size() ? 2 : 1;
        for (Lesson l : ls) {
            String mark = c.hasLesson(l.id()) ? "[✓]" : "[ ]";
            n.lines.add(mark + " Каб. " + EducationRooms.cabinetOf(l) + " · " + l.number() + ". " + l.title());
            n.lines.addAll(l.note());
            n.lines.add("");
        }
        if (!n.lines.isEmpty() && n.lines.get(n.lines.size() - 1).isEmpty()) n.lines.remove(n.lines.size() - 1);
        return n;
    }

    static String facultyProgress(Career c, int index) {
        Faculty f = Faculty.values()[index];
        return EducationLessons.countPassed(c, QuestionBank.facultyLessons(f)) + "/12";
    }
}
