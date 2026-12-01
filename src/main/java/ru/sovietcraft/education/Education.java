package ru.sovietcraft.education;

import ru.sovietcraft.ui.Panel;

import ru.sovietcraft.ui.Journal;

import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * Образование: экзамены, уроки, факультеты и степени.
 * Правила и окна живут в EducationLessons/EducationExams/EducationPanels и соседях,
 * здесь — константы и публичный вход для команд, NPC и личного дела.
 */
public final class Education {
    public static final int QUESTIONS = 5;
    public static final int PASS_MARK = 4;
    public static final int REQUIRED_RATING = 10;
    public static final int ENROLL_FEE = 50;   // поступление на дополнительный факультет
    public static final int EXAM_FEE = 25;     // каждая попытка дипломного экзамена при доп. образовании
    public static final int COURSE_FEE = 30;   // платные курсы: +1 разряд
    public static final int COURSE_QUESTIONS = 2;
    public static final int LESSON_QUESTIONS = 2;   // вопросов в уроке; нужны все верные
    public static final int LESSON_RETRY_FEE_SCHOOL = 2;   // досрочная пересдача урока в школе
    public static final int LESSON_RETRY_FEE_UNI = 5;      // досрочная пересдача урока в университете
    public static final int GENERAL_REWARD = 15;           // награда за четыре общих дисциплины
    public static final int GENERAL_RATING = 5;
    private static final long LESSON_RETRY_MS = 60_000;
    private static final long LESSON_SESSION_MS = 600_000;
    /** Поступление в аспирантуру/докторантуру: 100 / 150 / 250 р. */
    private static final int[] POSTGRAD_FEE = { 100, 150, 250 };
    private static final long RETRY_MS = 120_000;
    private static final long SESSION_MS = 600_000;

    // ---------------------------------------------------- реформа: практика (этап E)

    public static final int PRACTICE_PLANKS = 8;        // урок «Труд»: сдать к уроку
    public static final int LAB_COAL = 8, LAB_IRON_ORE = 4;          // Горный: лабораторная
    public static final int LAB_WHEAT = 16, LAB_POTATO = 8;          // Агро: лабораторная
    public static final int LAB_COBBLE = 32, LAB_GLASS = 16;         // Строй: лабораторная
    public static final int DIPLOMA_PICKAXES = 3, DIPLOMA_BREAD = 3, DIPLOMA_GLASS = 3;

    // ------------------------------------------------------------------ окна

    public static Panel open(ServerPlayer p, String institution) {
        return EducationPanels.open(p, institution);
    }

    public static Panel openTeacher(ServerPlayer p, String teacherId) {
        return EducationPanels.openTeacher(p, teacherId);
    }

    public static Panel openLessonNote(ServerPlayer p, String teacherId) {
        return EducationRooms.openLessonNote(p, teacherId);
    }

    public static Panel studyBack(ServerPlayer p, String arg) {
        return EducationPanels.studyBack(p, arg);
    }

    // --------------------------------------------------------------- журнал

    public static String statusLine(ServerPlayer p) { return EducationJournal.statusLine(p); }

    public static String postgradShort(int lvl) { return EducationJournal.postgradShort(lvl); }

    public static List<String> educationLines(ServerPlayer p) {
        return EducationJournal.educationLines(p);
    }

    public static List<Journal.Note> notes(ServerPlayer p) { return EducationJournal.notes(p); }

    // -------------------------------------------------------------- действия

    public static Panel chooseFaculty(ServerPlayer p, String arg) {
        return EducationExams.chooseFaculty(p, arg);
    }

    public static Panel enrollPostgrad(ServerPlayer p, String arg) {
        return EducationExams.enrollPostgrad(p, arg);
    }

    public static Panel startExam(ServerPlayer p, String arg) {
        return EducationExams.startExam(p, arg);
    }

    public static Panel startCourses(ServerPlayer p) { return EducationExams.startCourses(p); }

    public static Panel answer(ServerPlayer p, String arg) { return EducationExams.answer(p, arg); }

    public static Panel startLesson(ServerPlayer p, String arg) {
        return EducationLessons.startLesson(p, arg);
    }

    public static void cheat(ServerPlayer p) { EducationSession.cheat(p); }

    public static void neighborHint(ServerPlayer p) { EducationSession.neighborHint(p); }

    public static void submitLab(ServerPlayer p, String arg) { EducationLabs.submitLab(p, arg); }

    public static void submitDiploma(ServerPlayer p, String arg) {
        EducationLabs.submitDiploma(p, arg);
    }

    public static void reset() { EducationSession.reset(); }
}
