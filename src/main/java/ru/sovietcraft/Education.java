package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.sounds.SoundSource;

import java.util.*;

/**
 * Школа (3 этапа), университет, аспирантура и курсы. Первое высшее образование бесплатное
 * (общий курс + диплом). Каждое следующее платное: поступление и каждая попытка дипломного
 * экзамена стоят рублей. Аспирантура (кандидат, доктор наук) снимает потолок в три диплома.
 */
public final class Education {
    public enum Faculty {
        MINING("Горный факультет", "Горное дело", "Горное дело"),
        AGRO("Агрономический факультет", "Агрономия", "Агрономия"),
        BUILD("Строительный факультет", "Строительство", "Стройка");
        public final String title, shortTitle, noteTitle;
        Faculty(String t, String s, String n) { title = t; shortTitle = s; noteTitle = n; }
        public static Faculty of(String s) {
            try { return s == null ? null : valueOf(s); } catch (IllegalArgumentException e) { return null; }
        }
    }

    public enum Stage {
        SCHOOL_1("school", "Начальная школа"),
        SCHOOL_2("school", "Средняя школа"),
        SCHOOL_3("school", "Аттестат зрелости"),
        UNI_1("university", "Университет: общий курс"),
        UNI_2("university", "Университет: дипломный экзамен");

        public final String institution, title;
        Stage(String institution, String title) { this.institution = institution; this.title = title; }
        public int number() { return ordinal() + 1; }
    }

    /** Учёная степень: аспирантура → кандидат → доктор. */
    public enum Postgrad {
        ASPIRANT("Аспирантура", "Аспирант"),
        CANDIDATE("Докторантура: кандидат наук", "Кандидат наук"),
        DOCTOR("Докторантура: доктор наук", "Доктор наук");
        public final String title, shortTitle;
        Postgrad(String t, String s) { title = t; shortTitle = s; }
        public int level() { return ordinal() + 1; }
        public int number() { return 100 + ordinal(); }
        public static Postgrad ofLevel(int lvl) {
            return lvl >= 1 && lvl <= values().length ? values()[lvl - 1] : null;
        }
    }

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
    public static final int[] POSTGRAD_FEE = { 100, 150, 250 };
    private static final long RETRY_MS = 120_000;
    private static final long SESSION_MS = 600_000;

    private static final int KIND_REGULAR = 0, KIND_POST = 1, KIND_COURSE = 2, KIND_LESSON = 3;

    private static final class Session {
        Stage stage;
        Postgrad post;
        int kind;
        String place = "university";
        String lessonId;
        final List<String> texts = new ArrayList<>();
        final List<List<String>> options = new ArrayList<>();
        final List<Integer> right = new ArrayList<>();
        int idx, correct;
        long expires;

        String title() {
            if (kind == KIND_POST && post != null) return post.title;
            if (kind == KIND_COURSE) return "Курсы повышения квалификации";
            if (kind == KIND_LESSON && lessonId != null) {
                Exams.Lesson le = Exams.lessonById(lessonId);
                return le == null ? "Урок" : "Урок: " + le.title();
            }
            return stage == null ? "Экзамен" : stage.title;
        }

        String institution() { return place; }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<UUID, Map<String, Long>> LESSON_RETRY = new HashMap<>();

    static void reset() { SESSIONS.clear(); LESSON_RETRY.clear(); TRUANCY.clear(); }

    // --------------------------------------------------------------- состояние

    /** Следующий экзамен или null (например, нужно сначала поступить на факультет). */
    static Stage nextStage(Careers.Career c) {
        if (c.stage < 3) return Stage.values()[c.stage];
        if (c.faculty == null) return null;
        return c.stage == 3 ? Stage.UNI_1 : Stage.UNI_2;
    }

    private static boolean extra(Careers.Career c) { return !c.degrees.isEmpty(); }

    private static String facultyTitle(String name) {
        Faculty f = Faculty.of(name);
        return f == null ? "—" : f.title;
    }

    private static String postgradTitle(int lvl) {
        Postgrad p = Postgrad.ofLevel(lvl);
        return p == null ? "—" : p.shortTitle;
    }

    /** Короткое название степени для личного дела (пустая строка — степени нет). */
    public static String postgradShort(int lvl) {
        Postgrad p = Postgrad.ofLevel(lvl);
        return p == null ? "" : p.shortTitle;
    }

    public static String statusLine(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        String school = c.stage >= 3 ? "среднее (аттестат)" : c.stage == 0 ? "нет" : c.stage == 1 ? "начальная школа" : "средняя школа";
        StringBuilder sb = new StringBuilder("Образование: ").append(school);
        if (!c.degrees.isEmpty()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees) t.add(facultyTitle(d));
            sb.append("; высшее: ").append(String.join(", ", t));
        }
        if (c.faculty != null) sb.append("; учится: ").append(facultyTitle(c.faculty));
        if (c.postgrad > 0) sb.append("; ").append(postgradTitle(c.postgrad));
        else if (c.postgradStudy > 0) sb.append("; учится: ").append(Postgrad.ofLevel(c.postgradStudy).shortTitle);
        return sb.toString();
    }

    /** Строки для модуля «Образование» в личном деле. */
    public static List<String> educationLines(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        List<String> out = new ArrayList<>();
        if (reformSchool(c)) {
            if (c.stage >= 3) out.add("Школа №1: аттестат зрелости получен");
            else {
                int lo = countPassed(c, Exams.schoolStageLessons(1)) + countPassed(c, Exams.schoolStageLessons(2));
                int hi = countPassed(c, Exams.schoolStageLessons(3));
                out.add("Школа №1: 1 этаж " + lo + "/8 · 2 этаж " + hi + "/8");
                Exams.Lesson next = nextSchoolLesson(c);
                if (next != null) out.add("Следующий урок: каб. " + cabinetOf(next) + ", " + next.title());
            }
            if (c.faculty != null) {
                List<Exams.Lesson> fl = Exams.facultyLessons(Faculty.of(c.faculty));
                out.add("Университет: " + facultyTitle(c.faculty) + " · " + countPassed(c, fl) + "/12"
                        + (allCorePassed(c) ? " (общие 4/4 — перезачёт)" : ""));
                out.add("Дипломная работа: " + (c.diplomaWorks.contains(c.faculty) ? "сдана" : "не сдана")
                        + (c.diplomaWorks.contains(c.faculty) ? "" : " (" + diplomaDescription(Faculty.of(c.faculty)) + ")"));
            } else if (c.stage >= 3 && c.degrees.isEmpty()) out.add("Университет: не поступил(а) · деканаты: каб. 104, 204, 304");
            for (String d : c.degrees) out.add("Диплом: " + facultyTitle(d));
            if (c.postgrad > 0) out.add("Степень: " + postgradTitle(c.postgrad));
            else if (c.postgradStudy > 0) out.add("Учится: " + Postgrad.ofLevel(c.postgradStudy).shortTitle);
            return out;
        }
        out.add("Школа: " + (c.stage >= 3 ? "среднее (аттестат)" : c.stage == 0 ? "не начата"
            : c.stage == 1 ? "начальная окончена" : "средняя окончена"));
        if (c.degrees.isEmpty()) out.add("Высшее: нет");
        for (String d : c.degrees) out.add("Диплом: " + facultyTitle(d));
        if (c.faculty != null) out.add("Учится: " + facultyTitle(c.faculty));
        if (c.postgrad > 0) out.add("Степень: " + postgradTitle(c.postgrad));
        else if (c.postgradStudy > 0) out.add("Учится: " + Postgrad.ofLevel(c.postgradStudy).shortTitle);
        if (c.postgradStudy == 0 && c.postgrad < 3 && !c.degrees.isEmpty())
            out.add("Аспирантура: доступна в университете");
        return out;
    }

    private static List<Exams.Lesson> lessonsOf(String... teachers) {
        List<Exams.Lesson> out = new ArrayList<>();
        for (String t : teachers) out.addAll(Exams.lessonsOfTeacher(t));
        return out;
    }

    /** Конспекты всех этапов (открытые содержат текст). */
    public static List<Journal.Note> notes(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        List<Journal.Note> list = new ArrayList<>();
        if (reformSchool(c)) {
            List<Exams.Lesson> core = Exams.coreLessons();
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
                int status = c.postgrad >= pg.level() ? 2 : c.postgradStudy == pg.level() ? 1 : 0;
                list.add(postgradNote(pg, status));
            }
            return list;
        }

        list.add(note("Начальная школа", "Нач. школа", c.stage >= 1 ? 2 : 1, Stage.SCHOOL_1, null, null));
        list.add(note("Средняя школа", "Сред. школа", c.stage >= 2 ? 2 : c.stage == 1 ? 1 : 0, Stage.SCHOOL_2, null, null));
        list.add(note("Аттестат зрелости", "Аттестат", c.stage >= 3 ? 2 : c.stage == 2 ? 1 : 0, Stage.SCHOOL_3, null, null));

        boolean uni1Open = c.stage >= 4 || (c.stage == 3 && c.faculty != null);
        list.add(note("Университет: общий курс", "Общий курс", c.stage >= 4 ? 2 : uni1Open ? 1 : 0, Stage.UNI_1, null, null));

        for (Faculty f : Faculty.values()) {
            int status = c.degrees.contains(f.name()) ? 2 : f.name().equals(c.faculty) ? 1 : 0;
            list.add(note("Диплом: " + f.shortTitle, f.noteTitle, status, Stage.UNI_2, f, null));
        }
        for (Postgrad pg : Postgrad.values()) {
            int status = c.postgrad >= pg.level() ? 2 : c.postgradStudy == pg.level() ? 1 : 0;
            list.add(note(pg.title, pg.shortTitle, status, null, null, pg));
        }
        return list;
    }

    private static Journal.Note note(String title, String shortTitle, int status, Stage stage, Faculty f, Postgrad pg) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle; n.status = status;
        if (status > 0) {
            if (pg != null) n.lines.addAll(Exams.lesson(pg));
            else n.lines.addAll(Exams.lesson(stage, f));
        }
        return n;
    }

    private static Journal.Note postgradNote(Postgrad pg, int status) {
        Journal.Note n = new Journal.Note();
        n.title = pg.title; n.shortTitle = pg.shortTitle; n.status = status;
        if (status > 0) n.lines.addAll(Exams.lesson(pg));
        return n;
    }

    // ------------------------------------------------------------------ окна

    public static void open(ServerPlayer p, String institution) {
        Careers.Career c = Careers.get(p);
        if (institution.equals("school")) openSchool(p, c); else openUniversity(p, c);
    }

    private static boolean reformSchool(Careers.Career c) {
        return !City.isLegacy() || !c.lessons.isEmpty();
    }

    private static void openSchool(ServerPlayer p, Careers.Career c) {
        if (reformSchool(c)) { openSchoolReform(p, c); return; }
        openSchoolLegacy(p, c);
    }

    private static void openSchoolLegacy(ServerPlayer p, Careers.Career c) {
        Panel pan = new Panel("Школа №1");
        if (c.stage >= 3) {
            pan.text("Вы окончили школу: аттестат зрелости получен.",
                     "Следующая ступень — университет. Ищите профессора.");
            pan.close();
            Ui.send(p, pan);
            return;
        }
        Stage st = Stage.values()[c.stage];
        pan.text("Ваш этап: " + st.title + ". Прочитайте конспект (он останется в личном деле), затем сдавайте экзамен ("
                 + QUESTIONS + " вопросов, нужно верных: " + PASS_MARK + ").", "");
        for (String l : Exams.lesson(st, null)) pan.text(l);
        examButton(pan, p, c, st, null, KIND_REGULAR);
        pan.close();
        Ui.send(p, pan);
    }

    private static void openUniversity(ServerPlayer p, Careers.Career c) {
        if (reformSchool(c)) { openUniversityReform(p, c); return; }
        openUniversityLegacy(p, c);
    }

    private static void openUniversityLegacy(ServerPlayer p, Careers.Career c) {
        Panel pan = new Panel("Университет");
        if (c.stage < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.close(); Ui.send(p, pan); return;
        }
        if (!c.degrees.isEmpty()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees) t.add(facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".", "");
        }
        if (c.postgradStudy > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy);
            pan.text("Вы учитесь: " + pg.title + ". Экзамен: " + QUESTIONS + " вопросов, нужно верных: "
                     + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
            for (String l : Exams.lesson(pg)) pan.text(l);
            examButton(pan, p, c, null, pg, KIND_POST);
            pan.close();
            Ui.send(p, pan);
            return;
        }
        if (c.faculty == null) {
            int rating = Party.get(p.getUUID());
            if (rating < REQUIRED_RATING) {
                pan.text("Для поступления нужна положительная характеристика: партийный рейтинг не ниже "
                         + REQUIRED_RATING + ". Сейчас: " + rating + ".");
                pan.close(); Ui.send(p, pan); return;
            }
            List<Faculty> avail = new ArrayList<>();
            for (Faculty f : Faculty.values()) if (!c.degrees.contains(f.name())) avail.add(f);
            if (avail.isEmpty()) {
                pan.text("Вы получили дипломы всех факультетов. Осталась аспирантура.");
                postgradButtons(pan, p, c);
                pan.close(); Ui.send(p, pan); return;
            }
            boolean extra = extra(c);
            if (extra) {
                pan.text("Дополнительное образование платное: поступление — " + ENROLL_FEE
                         + " р., каждая попытка дипломного экзамена — " + EXAM_FEE + " р.",
                         "Общий курс повторять не нужно. Выбор факультета окончательный до диплома.");
            } else {
                pan.text("Выберите факультет. Первое высшее образование бесплатное.",
                         "Выбор окончательный до получения диплома.");
            }
            boolean canPay = !extra || Currency.balance(p) >= ENROLL_FEE;
            for (Faculty f : avail) {
                pan.button(extra ? f.title + " · " + ENROLL_FEE + " р." : f.title, "faculty", f.name(),
                           canPay, canPay ? null : "Не хватает денег: поступление стоит " + ENROLL_FEE + " р.");
            }
            postgradButtons(pan, p, c);
            pan.close();
            Ui.send(p, pan);
            return;
        }
        Faculty f = Faculty.of(c.faculty);
        Stage st = nextStage(c);
        pan.text("Факультет: " + facultyTitle(c.faculty) + ". Ваш этап: " + st.title + ". Экзамен: " + QUESTIONS
                 + " вопросов, нужно верных: " + PASS_MARK + "."
                 + (st == Stage.UNI_2 && extra(c) ? " Попытка стоит " + EXAM_FEE + " р." : ""), "");
        for (String l : Exams.lesson(st, f)) pan.text(l);
        examButton(pan, p, c, st, null, KIND_REGULAR);
        pan.close();
        Ui.send(p, pan);
    }

    /** Кнопки аспирантуры/докторантуры (если диплом уже есть). */
    private static void postgradButtons(Panel pan, ServerPlayer p, Careers.Career c) {
        if (c.degrees.isEmpty()) return;
        Postgrad next = c.postgrad < 3 ? Postgrad.ofLevel(c.postgrad + 1) : null;
        if (next == null) {
            pan.text("Вы доктор наук. Выше — только должности и ордена.");
            return;
        }
        int fee = POSTGRAD_FEE[c.postgrad];
        int rating = Party.get(p.getUUID());
        boolean ok = rating >= REQUIRED_RATING && Currency.balance(p) >= fee;
        pan.button("Поступить: " + next.title + " · " + fee + " р.", "postgrad", String.valueOf(next.level()),
                   ok, rating < REQUIRED_RATING ? "Нужен рейтинг не ниже " + REQUIRED_RATING
                        : Currency.balance(p) < fee ? "Не хватает денег: " + fee + " р." : null);
    }

    private static int feeForPost(Careers.Career c) {
        int idx = Math.min(POSTGRAD_FEE.length - 1, Math.max(0, c.postgradStudy - 1));
        return POSTGRAD_FEE[idx];
    }

    private static int feeFor(Careers.Career c, Stage st) {
        return (st == Stage.UNI_2 && extra(c)) ? EXAM_FEE : 0;
    }

    private static void examButton(Panel pan, ServerPlayer p, Careers.Career c, Stage st, Postgrad pg, int kind) {
        int number = kind == KIND_POST && pg != null ? pg.number() : st.number();
        long left = c.retryAt - System.currentTimeMillis();
        Session s = SESSIONS.get(p.getUUID());
        boolean active = s != null && s.kind == kind && s.expires >= System.currentTimeMillis()
                         && (kind != KIND_REGULAR || s.stage == st) && (kind != KIND_POST || s.post == pg);
        int fee = kind == KIND_POST ? feeForPost(c) : kind == KIND_REGULAR ? feeFor(c, st) : 0;
        String label = active ? "Продолжить экзамен" : fee > 0 ? "Сдать экзамен · " + fee + " р." : "Сдать экзамен";
        if (left > 0 && !active) {
            pan.button(label, "exam_start", String.valueOf(number), false,
                       "Пересдача возможна через " + (left / 1000 + 1) + " с.");
        } else if (!active && fee > 0 && Currency.balance(p) < fee) {
            pan.button(label, "exam_start", String.valueOf(number), false, "Не хватает денег: попытка стоит " + fee + " р.");
        } else {
            pan.button(label, "exam_start", String.valueOf(number));
        }
    }

    // --------------------------------------------------------------- действия

    public static void chooseFaculty(ServerPlayer p, String arg) {
        Careers.Career c = Careers.get(p);
        Faculty f = Faculty.of(arg);
        if (f == null || c.stage < 3 || c.faculty != null || c.degrees.contains(f.name())) return;
        if (Party.get(p.getUUID()) < REQUIRED_RATING) { open(p, "university"); return; }
        if (extra(c)) {
            if (!Party.take(p, ModItems.RUBLE, ENROLL_FEE)) {
                Party.say(p, "Не хватает денег: поступление стоит " + ENROLL_FEE + " р.", ChatFormatting.RED);
                open(p, "university");
                return;
            }
            Ledger.add(p, "Поступление", -ENROLL_FEE);
        }
        c.faculty = f.name();
        Party.say(p, "Вы зачислены: " + f.title + (extra(c) ? " (за " + ENROLL_FEE + " р.)." : "."), ChatFormatting.GREEN);
        open(p, "university");
    }

    /** Поступление в аспирантуру/докторантуру. */
    public static void enrollPostgrad(ServerPlayer p, String arg) {
        Careers.Career c = Careers.get(p);
        int lvl;
        try { lvl = Integer.parseInt(arg); } catch (NumberFormatException e) { return; }
        Postgrad pg = Postgrad.ofLevel(lvl);
        if (pg == null || c.degrees.isEmpty() || c.faculty != null || c.postgradStudy > 0 || lvl != c.postgrad + 1) return;
        if (!Npcs.nearInstitution(p, "university")) {
            Party.say(p, "Зачисление проводит профессор в университете.", ChatFormatting.RED);
            return;
        }
        if (Party.get(p.getUUID()) < REQUIRED_RATING) {
            Party.say(p, "Нужен партийный рейтинг не ниже " + REQUIRED_RATING + ".", ChatFormatting.RED);
            open(p, "university");
            return;
        }
        int fee = POSTGRAD_FEE[c.postgrad];
        if (!Party.take(p, ModItems.RUBLE, fee)) {
            Party.say(p, "Не хватает денег: поступление стоит " + fee + " р.", ChatFormatting.RED);
            open(p, "university");
            return;
        }
        Ledger.add(p, "Поступление: " + pg.shortTitle, -fee);
        c.postgradStudy = lvl;
        Party.say(p, "Вы зачислены: " + pg.title + " (за " + fee + " р.).", ChatFormatting.GREEN);
        open(p, "university");
    }

    public static void startExam(ServerPlayer p, String arg) {
        int n;
        try { n = Integer.parseInt(arg); } catch (NumberFormatException e) { return; }
        if (n >= 100) { startPostExam(p, n); return; }

        Careers.Career c = Careers.get(p);
        Stage st = nextStage(c);
        if (st == null || n != st.number()) return;

        // реформа: допуск к итоговому экзамену только при всех уроках этапа
        if (reformSchool(c)) {
            boolean ok = switch (st) {
                case SCHOOL_1 -> schoolStagePassed(c, 1);
                case SCHOOL_2 -> schoolStagePassed(c, 2);
                case SCHOOL_3 -> schoolStagePassed(c, 3);
                case UNI_1 -> allCorePassed(c);
                case UNI_2 -> {
                    Faculty ff = Faculty.of(c.faculty);
                    yield ff != null && facultyPassed(c, ff)
                        && c.labs.contains(ff.name()) && c.diplomaWorks.contains(ff.name());
                }
            };
            if (!ok) {
                Party.say(p, "Допуск к экзамену не выдан: сначала сдайте все уроки этапа.", ChatFormatting.RED);
                return;
            }
        }

        if (!Npcs.nearInstitution(p, st.institution)) {
            Party.say(p, "Экзамен принимают только в аудитории: подойдите к учителю или профессору.", ChatFormatting.RED);
            return;
        }
        Faculty f = Faculty.of(c.faculty);
        if (st.institution.equals("university") && f == null) return;

        UUID id = p.getUUID();
        long now = System.currentTimeMillis();
        Session s = SESSIONS.get(id);
        if (s != null && (s.kind != KIND_REGULAR || s.stage != st || now > s.expires)) { SESSIONS.remove(id); s = null; }
        if (s == null) {
            long left = c.retryAt - now;
            if (left > 0) {
                Party.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                open(p, st.institution);
                return;
            }
            int fee = feeFor(c, st);
            if (fee > 0) {
                if (!Party.take(p, ModItems.RUBLE, fee)) {
                    Party.say(p, "Экзамен платный: нужно " + fee + " р.", ChatFormatting.RED);
                    open(p, st.institution);
                    return;
                }
                Ledger.add(p, "Экзамен: диплом", -fee);
                Party.say(p, "Оплачена попытка экзамена: " + fee + " р.", ChatFormatting.YELLOW);
            }
            s = newSession(st, f, null, KIND_REGULAR, st.institution);
            SESSIONS.put(id, s);
        }
        sendQuestion(p, s);
    }

    private static void startPostExam(ServerPlayer p, int n) {
        Careers.Career c = Careers.get(p);
        Postgrad pg = Postgrad.ofLevel(n - 100);
        if (pg == null || c.postgradStudy != pg.level()) return;
        if (!Npcs.nearInstitution(p, "university")) {
            Party.say(p, "Экзамен принимают только в университете: подойдите к профессору.", ChatFormatting.RED);
            return;
        }
        UUID id = p.getUUID();
        long now = System.currentTimeMillis();
        Session s = SESSIONS.get(id);
        if (s != null && (s.kind != KIND_POST || s.post != pg || now > s.expires)) { SESSIONS.remove(id); s = null; }
        if (s == null) {
            long left = c.retryAt - now;
            if (left > 0) {
                Party.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                open(p, "university");
                return;
            }
            int fee = feeForPost(c);
            if (!Party.take(p, ModItems.RUBLE, fee)) {
                Party.say(p, "Попытка платная: нужно " + fee + " р.", ChatFormatting.RED);
                open(p, "university");
                return;
            }
            Ledger.add(p, "Экзамен: степень", -fee);
            s = newSession(null, null, pg, KIND_POST, "university");
            SESSIONS.put(id, s);
        }
        sendQuestion(p, s);
    }

    /** Платные курсы: 2 вопроса, +1 разряд. */
    public static void startCourses(ServerPlayer p) {
        if (!Npcs.near(p, Npcs.HR)) {
            Party.say(p, "Курсы ведут в отделе кадров.", ChatFormatting.RED);
            return;
        }
        Careers.Career c = Careers.get(p);
        if (c.job == null) {
            Party.say(p, "Курсы повышения квалификации — только для работающих.", ChatFormatting.RED);
            return;
        }
        UUID id = p.getUUID();
        Session s = SESSIONS.get(id);
        if (s != null && s.kind == KIND_COURSE) {
            if (System.currentTimeMillis() <= s.expires) { sendQuestion(p, s); return; }
            SESSIONS.remove(id);
        }
        long today = p.getServer().overworld().getDayTime() / 24000L;
        if (c.counters.getOrDefault("course_day", -1) == (int) today) {
            Party.say(p, "Курсы проходят раз в сутки. Приходите завтра.", ChatFormatting.RED);
            return;
        }
        if (!Party.take(p, ModItems.RUBLE, COURSE_FEE)) {
            Party.say(p, "Курсы платные: " + COURSE_FEE + " р.", ChatFormatting.RED);
            return;
        }
        c.counters.put("course_day", (int) today);
        Ledger.add(p, "Курсы", -COURSE_FEE);
        s = newSession(null, null, null, KIND_COURSE, "hr");
        s.texts.clear(); s.options.clear(); s.right.clear();
        List<Exams.Q> pool = new ArrayList<>(Exams.coursePool());
        Collections.shuffle(pool);
        for (Exams.Q q : pool.subList(0, Math.min(COURSE_QUESTIONS, pool.size()))) {
            List<String> opts = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(opts);
            s.texts.add(q.text());
            s.options.add(opts);
            s.right.add(opts.indexOf(q.right()));
        }
        s.expires = System.currentTimeMillis() + SESSION_MS;
        SESSIONS.put(id, s);
        sendQuestion(p, s);
    }

    public static void answer(ServerPlayer p, String arg) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;
        if (System.currentTimeMillis() > s.expires) {
            SESSIONS.remove(p.getUUID());
            Party.say(p, "Время экзамена вышло. Начните заново.", ChatFormatting.RED);
            return;
        }
        if (s.kind == KIND_LESSON) {
            Exams.Lesson le = Exams.lessonById(s.lessonId);
            if (le == null || !inLessonRoom(p, le)) {
                recordTruancy(p);
                SESSIONS.remove(p.getUUID());
                Party.say(p, "Вы покинули аудиторию: урок аннулирован.", ChatFormatting.RED);
                return;
            }
        } else if (!Npcs.nearPlace(p, s.institution())) {
            SESSIONS.remove(p.getUUID());
            Party.say(p, "Вы покинули аудиторию: экзамен аннулирован.", ChatFormatting.RED);
            return;
        }
        int choice;
        try { choice = Integer.parseInt(arg); } catch (NumberFormatException e) { return; }
        if (choice < 0 || choice >= s.options.get(s.idx).size()) return;

        if (choice == s.right.get(s.idx)) s.correct++;
        s.idx++;
        if (s.idx < s.texts.size()) sendQuestion(p, s); else finish(p, s);
    }

    // ----------------------------------------------------------------- внутреннее

    private static Session newSession(Stage st, Faculty f, Postgrad pg, int kind, String institution) {
        List<Exams.Q> pool = new ArrayList<>(switch (kind) {
            case KIND_POST -> Exams.pool(pg);
            case KIND_COURSE -> Exams.coursePool();
            default -> Exams.pool(st, f);
        });
        Collections.shuffle(pool);
        Session s = new Session();
        s.stage = st;
        s.post = pg;
        s.kind = kind;
        s.place = institution;
        s.expires = System.currentTimeMillis() + SESSION_MS;
        for (Exams.Q q : pool.subList(0, Math.min(QUESTIONS, pool.size()))) {
            List<String> opts = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(opts);
            s.texts.add(q.text());
            s.options.add(opts);
            s.right.add(opts.indexOf(q.right()));
        }
        return s;
    }

    private static void sendQuestion(ServerPlayer p, Session s) {
        Panel pan = new Panel(s.title());
        pan.progress = "Вопрос " + (s.idx + 1) + " из " + s.texts.size();
        pan.text(s.texts.get(s.idx));
        List<String> o = s.options.get(s.idx);
        for (int i = 0; i < o.size(); i++) pan.button(o.get(i), "answer", String.valueOf(i));
        // шпаргалка и подсказка соседа: один верный ответ, без награды; шпаргалку 25 % выдаёт КГБ
        if (Party.count(p, ModItems.CHEATSHEET) > 0)
            pan.button("Шпаргалка (показать верный ответ)", "cheat", "", true, "Тратим одну шпаргалку");
        if (s.kind == KIND_LESSON && neighborHelper(p, s.lessonId) != null)
            pan.button("Подсказка соседа", "neighbor", "", true, "Сосед сдал этот урок; без награды");
        Ui.send(p, pan);
    }

    /** Шпаргалка: списать один ответ. 25 % — КГБ назначит проверку. */
    public static void cheat(ServerPlayer p) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || s.idx >= s.texts.size()) return;
        if (!Party.take(p, ModItems.CHEATSHEET, 1)) {
            Party.say(p, "Шпаргалки нет. Купить у вахтёра у входа в школу — " + Watchman.CHEATSHEET_PRICE + " р.",
                ChatFormatting.YELLOW);
            return;
        }
        Party.say(p, "Шпаргалка: «" + s.options.get(s.idx).get(s.right.get(s.idx)) + "».", ChatFormatting.GRAY);
        if (p.getRandom().nextFloat() < 0.25f) {
            Party.say(p, "Кажется, кто-то заметил бумажку…", ChatFormatting.DARK_GRAY);
            Kgb.schedule(p.getServer(), p, 600 + p.getRandom().nextInt(600));
        }
    }

    /** Подсказка соседа: только урок, только если рядом есть сдавший этот урок. Без награды. */
    public static void neighborHint(ServerPlayer p) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || s.kind != KIND_LESSON || s.lessonId == null || s.idx >= s.texts.size()) return;
        ServerPlayer helper = neighborHelper(p, s.lessonId);
        if (helper == null) {
            Party.say(p, "Рядом никого, кто сдал этот урок.", ChatFormatting.YELLOW);
            return;
        }
        Party.say(p, helper.getGameProfile().getName() + " подсказывает: «"
            + s.options.get(s.idx).get(s.right.get(s.idx)) + "».", ChatFormatting.GRAY);
    }

    /** Второй игрок в этой же аудитории, сдавший данный урок (мультиплеерная механика). */
    private static ServerPlayer neighborHelper(ServerPlayer p, String lessonId) {
        if (lessonId == null) return null;
        Exams.Lesson le = Exams.lessonById(lessonId);
        if (le == null) return null;
        for (ServerPlayer o : p.getServer().getPlayerList().getPlayers()) {
            if (o == p || !o.level().equals(p.level())) continue;
            if (!inLessonRoom(o, le)) continue;
            if (Careers.get(o).lessons.contains(lessonId)) return o;
        }
        return null;
    }

    private static void finish(ServerPlayer p, Session s) {
        SESSIONS.remove(p.getUUID());
        if (s.kind == KIND_LESSON)
            p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.35f);
        Careers.Career c = Careers.get(p);
        int total = s.texts.size();
        boolean pass = switch (s.kind) {
            case KIND_COURSE -> s.correct >= COURSE_QUESTIONS;
            case KIND_LESSON -> s.correct >= LESSON_QUESTIONS;
            default -> s.correct >= PASS_MARK;
        };

        Panel pan = new Panel("Результат: " + s.title());
        pan.text("Верных ответов: " + s.correct + " из " + total + ".", "");
        if (pass) {
            if (s.kind != KIND_LESSON) c.retryAt = 0;
            if (s.kind == KIND_COURSE) {
                boolean grew = c.rank < Jobs.MAX_RANK;   // рейтинг даётся, только пока есть куда расти
                Jobs.addRank(p, 1, "курсы повышения квалификации");
                Currency.give(p, 10);
                Ledger.add(p, "Курсы сданы", 10);
                if (grew) Party.add(p, 3);
                pan.text("Курсы сданы! Присвоен разряд " + c.rank + ", премия 10 р., рейтинг +3.");
            } else if (s.kind == KIND_LESSON && s.lessonId != null) {
                c.attempts.merge(s.lessonId, 1, Integer::sum);
                Exams.Lesson le = Exams.lessonById(s.lessonId);
                boolean first = !c.lessons.contains(s.lessonId);
                if (first) c.lessons.add(s.lessonId);
                if (first && allCorePassed(c) && c.stage == 3) {
                    c.stage = 4;
                    Currency.give(p, GENERAL_REWARD);
                    Ledger.add(p, "Стипендия: общие дисциплины", GENERAL_REWARD);
                    Party.add(p, GENERAL_RATING);
                    pan.text("Все общие дисциплины сданы! Общий курс закрыт: " + GENERAL_REWARD
                             + " р. и рейтинг +" + GENERAL_RATING + ".");
                }
                if (le != null) {
                    boolean cabinetDone = true;
                    for (Exams.Lesson o : Exams.lessonsOfTeacher(le.teacher()))
                        if (!c.lessons.contains(o.id())) { cabinetDone = false; break; }
                    if (first && cabinetDone) pan.text("Все уроки кабинета сданы — в «Зачётке» появится зачёт.");
                    pan.text("Урок сдан: " + le.title() + ".");
                }
            } else if (s.kind == KIND_POST && s.post != null) {
                c.postgrad = Math.max(c.postgrad, s.post.level());
                c.postgradStudy = 0;
                Jobs.addRank(p, 1, "учёная степень");
                Currency.give(p, 40);
                Ledger.add(p, "Стипендия: степень", 40);
                Party.add(p, 12);
                pan.text("Экзамен сдан! Вам присуждена степень «" + s.post.shortTitle + "»: премия 40 р., "
                    + "рейтинг +12, разряд " + c.rank + ".");
            } else {
                boolean extra = extra(c);
                switch (s.stage) {
                    case SCHOOL_1, SCHOOL_2, SCHOOL_3 -> c.stage = Math.max(c.stage, s.stage.number());
                    case UNI_1 -> c.stage = Math.max(c.stage, 4);
                    case UNI_2 -> {
                        if (c.faculty != null && !c.degrees.contains(c.faculty)) c.degrees.add(c.faculty);
                        c.faculty = null;
                    }
                }
                pan.text("Экзамен сдан!", reward(p, s.stage, extra));
            }
        } else if (s.kind == KIND_LESSON) {
            c.attempts.merge(s.lessonId, 1, Integer::sum);
            Map<String, Long> timers = LESSON_RETRY.computeIfAbsent(p.getUUID(), k -> new HashMap<>());
            timers.put(s.lessonId, System.currentTimeMillis() + LESSON_RETRY_MS);
            boolean school = s.lessonId.startsWith("sch");
            pan.text("Нужно " + LESSON_QUESTIONS + " верных из " + total + ". Пересдача через 60 с (или сразу за "
                     + (school ? LESSON_RETRY_FEE_SCHOOL : LESSON_RETRY_FEE_UNI) + " р.).");
        } else {
            c.retryAt = System.currentTimeMillis() + RETRY_MS;
            pan.text("Экзамен не сдан. Перечитайте конспект: пересдача через 2 минуты"
                     + (s.kind == KIND_POST ? " (и новая оплата)." : s.stage == Stage.UNI_2 && extra(c) ? " (и новая оплата " + EXAM_FEE + " р.)." : "."));
        }
        if (s.kind == KIND_LESSON) {
            pan.button(pass ? "Дальше" : "К конспекту", "close", "");
        } else {
            pan.button(pass ? "Дальше" : "К конспекту", s.kind == KIND_COURSE ? "close" : "study", s.institution());
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static String reward(ServerPlayer p, Stage st, boolean extra) {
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
        Currency.give(p, rubles);
        Ledger.add(p, st == Stage.UNI_1 || st == Stage.UNI_2 ? "Стипендия" : "Экзамен сдан", rubles);
        Party.add(p, rating);
        return "Награда: " + rubles + " р." + note + ", партийный рейтинг +" + rating + ".";
    }

    // ------------------------------------------------------- реформа: уроки

    /** Все четыре общих дисциплины сданы. */
    static boolean allCorePassed(Careers.Career c) {
        for (Exams.Lesson l : Exams.coreLessons()) if (!c.lessons.contains(l.id())) return false;
        return true;
    }

    /** Все уроки этапа школы сданы (1 — начальная, 2 — средняя, 3 — старшая). */
    static boolean schoolStagePassed(Careers.Career c, int stage) {
        for (Exams.Lesson l : Exams.schoolStageLessons(stage)) if (!c.lessons.contains(l.id())) return false;
        return true;
    }

    /** Все уроки факультета сданы (4 общих + 8 профильных). */
    static boolean facultyPassed(Careers.Career c, Faculty f) {
        for (Exams.Lesson l : Exams.facultyLessons(f)) if (!c.lessons.contains(l.id())) return false;
        return true;
    }

    /** Сколько уроков из списка сдано (для прогресса в окнах и деле). */
    static int countPassed(Careers.Career c, List<Exams.Lesson> ls) {
        int n = 0;
        for (Exams.Lesson l : ls) if (c.lessons.contains(l.id())) n++;
        return n;
    }

    /** Игрок стоит в кабинете преподавателя этого урока (прямоугольник кабинета, не радиус). */
    static boolean inLessonRoom(ServerPlayer p, Exams.Lesson le) {
        BlockPos l = City.toLocal(p.blockPosition());
        if (l == null) return City.isLegacy();   // старый мир без города: кабинет не отслеживаем
        if ("uni-core".equals(le.teacher())) {
            for (String t : Exams.CORE_TEACHERS)
                if (CityBuild.insideRoom(t, l.getX(), l.getY(), l.getZ())) return true;
            return false;
        }
        return CityBuild.insideRoom(le.teacher(), l.getX(), l.getY(), l.getZ());
    }

    /** Предыдущий урок кабинета должен быть сдан (1 → 2 → …). */
    static boolean lessonOrderOk(Careers.Career c, Exams.Lesson le) {
        if (le.number() <= 1) return true;
        for (Exams.Lesson other : Exams.lessonsOfTeacher(le.teacher()))
            if (other.number() == le.number() - 1) return c.lessons.contains(other.id());
        return true;
    }

    /** Почему урок недоступен (null — доступен). */
    private static String lessonBlockReason(Careers.Career c, Exams.Lesson le) {
        String id = le.id();
        if (id.startsWith("sch2")) {
            if (c.stage < 2) return "Сначала окончите среднюю школу (каб. 103–104).";
            return null;
        }
        if (id.startsWith("sch1")) return null;
        if (id.startsWith("uni-core-")) {
            if (c.stage < 3) return "Сначала окончите школу: нужен аттестат зрелости.";
            return null;
        }
        Faculty f = Exams.facultyOf(le);
        if (f != null) {
            if (c.stage < 4) return "Сначала сдайте четыре общих дисциплины (каб. x01).";
            if (c.faculty == null) return "Сначала поступите на факультет у декана (каб. x04).";
            if (!c.faculty.equals(f.name())) return "Это не ваш факультет: урок «" + le.title() + "» ведут на «" + f.title + "».";
        }
        return null;
    }

    /** Запуск урока: аргумент — id урока (sch101-1, uni-core-2, …). Проверено на сервере. */
    public static void startLesson(ServerPlayer p, String arg) {
        Exams.Lesson le = Exams.lessonById(arg);
        if (le == null) return;
        Careers.Career c = Careers.get(p);
        if (c.lessons.contains(le.id())) {
            Party.say(p, "Урок «" + le.title() + "» уже сдан.", ChatFormatting.YELLOW);
            return;
        }
        if ("sch102-2".equals(le.id()) && !Party.take(p, Items.OAK_PLANKS, PRACTICE_PLANKS)) {
            Party.say(p, "К уроку «Труд» нужно принести 8 досок.", ChatFormatting.RED);
            return;
        }
        String blocked = lessonBlockReason(c, le);
        if (blocked != null) { returnPlanks(p, le); Party.say(p, blocked, ChatFormatting.RED); return; }
        if (!lessonOrderOk(c, le)) {
            returnPlanks(p, le);
            Party.say(p, "Сначала сдайте предыдущий урок этого кабинета.", ChatFormatting.RED);
            return;
        }
        if (!inLessonRoom(p, le)) {
            returnPlanks(p, le);
            Party.say(p, "Урок сдаётся в кабинете преподавателя.", ChatFormatting.RED);
            return;
        }
        Map<String, Long> timers = LESSON_RETRY.get(p.getUUID());
        long now = System.currentTimeMillis();
        long until = timers == null ? 0 : timers.getOrDefault(le.id(), 0L);
        boolean school = le.id().startsWith("sch");
        int fee = school ? LESSON_RETRY_FEE_SCHOOL : LESSON_RETRY_FEE_UNI;
        if (until > now) {
            if (!Party.take(p, ModItems.RUBLE, fee)) {
                returnPlanks(p, le);
                Party.say(p, "Пересдача возможна через " + ((until - now) / 1000 + 1) + " с. (ускорить — " + fee + " р.)", ChatFormatting.RED);
                return;
            }
            Ledger.add(p, "Досрочная пересдача: " + le.title(), -fee);
            Party.say(p, "Оплачена досрочная пересдача: " + fee + " р.", ChatFormatting.YELLOW);
            timers.remove(le.id());
        }
        UUID id = p.getUUID();
        SESSIONS.remove(id);   // одновременно только один урок/экзамен
        List<Exams.Q> pool = new ArrayList<>(le.questions());
        Collections.shuffle(pool);
        Session s = new Session();
        s.kind = KIND_LESSON;
        s.lessonId = le.id();
        s.place = school ? "school" : "university";
        s.expires = now + LESSON_SESSION_MS;
        for (Exams.Q q : pool.subList(0, Math.min(LESSON_QUESTIONS, pool.size()))) {
            List<String> opts = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(opts);
            s.texts.add(q.text());
            s.options.add(opts);
            s.right.add(opts.indexOf(q.right()));
        }
        SESSIONS.put(id, s);
        p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.0f);
        sendQuestion(p, s);
    }

    // ------------------------------------------------- реформа: окна и навигация

    static String cabinetOf(Exams.Lesson le) {
        if ("uni-core".equals(le.teacher())) return "x01";
        return le.teacher().substring(3);
    }

    private static String floorLine(String teacher) {
        return switch (teacher) {
            case "sch101", "sch102", "sch103", "sch104" -> "1 этаж · Начальная и средняя школа";
            case "sch201", "sch202", "sch203" -> "2 этаж · Старшая школа";
            case "uni101", "uni102", "uni103", "uni104" -> "1 этаж · Горный факультет";
            case "uni201", "uni202", "uni203", "uni204" -> "2 этаж · Агрономический факультет";
            default -> "3 этаж · Строительный факультет";
        };
    }

    static Exams.Lesson nextSchoolLesson(Careers.Career c) {
        for (int st = 1; st <= 3; st++)
            for (Exams.Lesson l : Exams.schoolStageLessons(st))
                if (!c.lessons.contains(l.id())) return l;
        return null;
    }

    private static String surname(String shortName) {
        int i = shortName.lastIndexOf(' ');
        return i >= 0 ? shortName.substring(i + 1) : shortName;
    }

    /** Клик по преподавателю: его кабинет (директор/декан — служебное окно). */
    public static void openTeacher(ServerPlayer p, String teacherId) {
        Npcs.Teacher t = Npcs.teacher(teacherId);
        if (t == null) return;
        if (teacherId.equals("sch203")) { openDirector(p); return; }
        if (teacherId.equals("uni104") || teacherId.equals("uni204") || teacherId.equals("uni304")) { openDean(p, t); return; }
        openCabinet(p, t);
    }

    /** Навигация «назад» без повторной проверки близости. */
    public static void studyBack(ServerPlayer p, String arg) {
        if (arg.startsWith("school:")) openSchoolFloor(p, arg.substring(7));
        else if (arg.startsWith("uni:")) openUniversityFloor(p, arg.substring(4));
        else if (arg.equals("school") || arg.equals("university")) open(p, arg);
    }

    /** Конспекты кабинета (окно урока). */
    public static void openLessonNote(ServerPlayer p, String teacherId) {
        Npcs.Teacher t = Npcs.teacher(teacherId);
        if (t == null) return;
        Careers.Career c = Careers.get(p);
        List<Exams.Lesson> ls = Exams.lessonsOfTeacher(teacherId);
        Exams.Lesson nextCheck = null;
        for (Exams.Lesson l : ls) if (!c.lessons.contains(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !lessonOrderOk(c, nextCheck)) {
            Party.say(p, "Сначала сдайте предыдущий урок этого кабинета (урок " + (nextCheck.number() - 1) + ").", ChatFormatting.RED);
            return;
        }
        Panel pan = new Panel("Конспекты · КАБ. " + t.cabinet());
        for (int i = 0; i < ls.size(); i++) {
            Exams.Lesson l = ls.get(i);
            pan.text("— " + l.number() + ". " + l.title());
            for (String line : l.note()) pan.text(line);
            if (i + 1 < ls.size()) pan.text("");
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static void openCabinet(ServerPlayer p, Npcs.Teacher t) {
        Careers.Career c = Careers.get(p);
        String inst = t.id().startsWith("sch") ? "ШКОЛА №1" : "УНИВЕРСИТЕТ";
        List<Exams.Lesson> ls = Exams.lessonsOfTeacher(t.id());
        Exams.Lesson nextCheck = null;
        for (Exams.Lesson l : ls) if (!c.lessons.contains(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !lessonOrderOk(c, nextCheck)) {
            Party.say(p, "Сначала сдайте предыдущий урок этого кабинета (урок " + (nextCheck.number() - 1) + ").", ChatFormatting.RED);
            return;
        }
        int done = countPassed(c, ls);
        Panel pan = new Panel(inst + " · КАБ. " + t.cabinet() + " · " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        pan.progress = floorLine(t.id()) + " · " + done + "/" + ls.size() + " уроков";
        for (Exams.Lesson l : ls)
            pan.text((c.lessons.contains(l.id()) ? "[✓] " : "[ ] ") + l.number() + ". " + l.title());
        Exams.Lesson next = null;
        for (Exams.Lesson l : ls) if (!c.lessons.contains(l.id())) { next = l; break; }
        if (next == null) {
            pan.text("", "Кабинет закрыт: все уроки сданы, зачёт поставлен.");
        } else {
            String blocked = lessonBlockReason(c, next);
            boolean inRoom = inLessonRoom(p, next);
            boolean order = lessonOrderOk(c, next);
            boolean ok = blocked == null && inRoom && order;
            String hint = blocked != null ? blocked
                : !inRoom ? "Этот урок ведёт " + t.shortName() + ", каб. " + t.cabinet()
                : !order ? "Сначала сдайте предыдущий урок" : null;
            pan.button("Сдать урок " + next.number() + " · " + next.title(), "lesson_start", next.id(), ok, hint);
        }
        if (t.id().equals("sch101") && c.stage == 0 && schoolStagePassed(c, 1))
            examButton(pan, p, c, Stage.SCHOOL_1, null, KIND_REGULAR);
        if (t.id().equals("sch103") && c.stage == 1 && schoolStagePassed(c, 2))
            examButton(pan, p, c, Stage.SCHOOL_2, null, KIND_REGULAR);
        pan.button("Конспект", "lesson_note", t.id());
        pan.close();
        Ui.send(p, pan);
    }

    private static void openSchoolReform(ServerPlayer p, Careers.Career c) {
        List<Exams.Lesson> st1 = Exams.schoolStageLessons(1);
        List<Exams.Lesson> st2 = Exams.schoolStageLessons(2);
        List<Exams.Lesson> st3 = Exams.schoolStageLessons(3);
        int d1 = countPassed(c, st1) + countPassed(c, st2);
        int d2 = countPassed(c, st3);
        Panel pan = new Panel("ШКОЛА №1");
        pan.text("1 этаж · Начальная и средняя школа: " + d1 + "/8",
                 "2 этаж · Старшая школа: " + d2 + "/8", "");
        Exams.Lesson next = nextSchoolLesson(c);
        if (next != null) pan.text("Следующий урок: каб. " + cabinetOf(next) + " · " + next.title());
        if (c.stage < 3) {
            for (int s = 1; s <= 3; s++) {
                if (c.stage == s - 1 && schoolStagePassed(c, s)) {
                    String where = s == 3 ? "директор (каб. 203)" : "классный руководитель (каб. " + (s == 1 ? "101" : "103") + ")";
                    pan.text("Этап закрыт: экзамен принимает " + where + ".");
                }
            }
        } else {
            pan.text("Школа окончена: аттестат зрелости получен.");
            pan.text("Дальше — университет: деканаты на 1–3 этажах (каб. 104, 204, 304).");
        }
        pan.button("1 этаж · Начальная и средняя · " + d1 + "/8", "study_back", "school:1");
        pan.button("2 этаж · Старшая школа · " + d2 + "/8", "study_back", "school:2");
        pan.close();
        Ui.send(p, pan);
    }

    private static void openSchoolFloor(ServerPlayer p, String arg) {
        Careers.Career c = Careers.get(p);
        int floor = "2".equals(arg) ? 2 : 1;
        Panel pan = new Panel("ШКОЛА №1 · " + floor + " ЭТАЖ");
        pan.progress = floor == 1 ? "Начальная и средняя школа" : "Старшая школа";
        for (Npcs.Teacher t : Npcs.TEACHERS) {
            if (!t.id().startsWith("sch") || t.floor() != floor - 1) continue;
            if (t.id().equals("sch203")) {
                pan.button("203 · Директор · Громов", "study_teacher", "sch203", true,
                           "Каб. 203 · Директор П. С. Громов");
                continue;
            }
            List<Exams.Lesson> ls = Exams.lessonsOfTeacher(t.id());
            pan.button(t.cabinet() + " · " + surname(t.shortName()) + " · " + countPassed(c, ls) + "/" + ls.size(),
                       "study_teacher", t.id(), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        if (floor == 2) pan.text("КАБ. 204 · Актовый зал");
        pan.button("Назад", "study", "school");
        pan.close();
        Ui.send(p, pan);
    }

    private static void openDirector(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        Panel pan = new Panel("ШКОЛА №1 · КАБ. 203 · ДИРЕКТОР П. С. ГРОМОВ");
        if (c.stage < 2) {
            pan.text("Старшая школа открывается после средней (каб. 103–104).");
        } else if (c.stage == 2) {
            boolean ready = schoolStagePassed(c, 3);
            pan.text(ready ? "Все 8 уроков старшей школы сданы."
                           : "Нужны все 8 уроков старшей школы: каб. 201–202.");
            examButton(pan, p, c, Stage.SCHOOL_3, null, KIND_REGULAR);
        } else {
            pan.text("Школа окончена: аттестат зрелости у вас на руках.",
                     "Дорога в университет — деканаты на 1–3 этажах.");
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static void openUniversityReform(ServerPlayer p, Careers.Career c) {
        Panel pan = new Panel("УНИВЕРСИТЕТ");
        if (c.stage < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.button("В школу", "study", "school");
            pan.close(); Ui.send(p, pan); return;
        }
        if (!c.degrees.isEmpty()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees) t.add(facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".");
        }
        int rating = Party.get(p.getUUID());
        pan.text("Приём: аттестат зрелости и рейтинг не ниже " + REQUIRED_RATING + " (сейчас " + rating + ").",
                 "Общий курс одинаковый на всех факультетах: сдал один раз — зачёт стоит на всех.", "");
        if (c.postgradStudy > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy);
            pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + QUESTIONS + " вопросов, нужно верных: "
                     + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
            examButton(pan, p, c, null, pg, KIND_POST);
        } else if (c.faculty != null) {
            Faculty f = Faculty.of(c.faculty);
            pan.text("Вы учитесь: " + facultyTitle(c.faculty) + " · " + countPassed(c, Exams.facultyLessons(f)) + "/12.",
                     "Диплом защищают у декана своего этажа (каб. 104, 204 или 304).", "");
        }
        pan.button("1 этаж · Горный · " + facultyProgress(c, 0), "study_back", "uni:1");
        pan.button("2 этаж · Агрономический · " + facultyProgress(c, 1), "study_back", "uni:2");
        pan.button("3 этаж · Строительный · " + facultyProgress(c, 2), "study_back", "uni:3");
        postgradButtons(pan, p, c);
        pan.close();
        Ui.send(p, pan);
    }

    private static String facultyProgress(Careers.Career c, int index) {
        Faculty f = Faculty.values()[index];
        return countPassed(c, Exams.facultyLessons(f)) + "/12";
    }

    private static void openUniversityFloor(ServerPlayer p, String arg) {
        int floor = "2".equals(arg) ? 2 : "3".equals(arg) ? 3 : 1;
        Faculty fac = Faculty.values()[floor - 1];
        Careers.Career c = Careers.get(p);
        Panel pan = new Panel("УНИВЕРСИТЕТ · " + floor + " ЭТАЖ · " + fac.shortTitle.toUpperCase(java.util.Locale.ROOT));
        pan.progress = switch (floor) { case 1 -> "Красный цвет этажа"; case 2 -> "Зелёный цвет этажа"; default -> "Синий цвет этажа"; }
                       + " · деканат — каб. " + floor + "04";
        for (Npcs.Teacher t : Npcs.TEACHERS) {
            if (!t.id().startsWith("uni" + floor)) continue;
            if (t.id().endsWith("04")) {
                pan.button(t.cabinet() + " · Деканат · " + surname(t.shortName()), "study_teacher", t.id(), true,
                           "Каб. " + t.cabinet() + " · Деканат · " + t.shortName());
                continue;
            }
            List<Exams.Lesson> ls = Exams.lessonsOfTeacher(t.id());
            String name = t.id().substring(3).endsWith("01") ? "Общ. науки" : surname(t.shortName());
            pan.button(t.cabinet() + " · " + name + " · " + countPassed(c, ls) + "/" + ls.size(),
                       "study_teacher", t.id(), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        pan.button("Назад", "study", "university");
        pan.close();
        Ui.send(p, pan);
    }

    private static void openDean(ServerPlayer p, Npcs.Teacher t) {
        Faculty f = switch (t.id()) {
            case "uni104" -> Faculty.MINING;
            case "uni204" -> Faculty.AGRO;
            case "uni304" -> Faculty.BUILD;
            default -> Faculty.BUILD;
        };
        Careers.Career c = Careers.get(p);
        Panel pan = new Panel("УНИВЕРСИТЕТ · КАБ. " + t.cabinet() + " · ДЕКАН " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        if (c.stage < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
        } else if (c.postgradStudy > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy);
            if (pg != null) {
                pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + QUESTIONS + " вопросов, нужно верных: "
                         + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
                examButton(pan, p, c, null, pg, KIND_POST);
            }
        } else if (c.degrees.contains(f.name())) {
            pan.text("Вы окончили этот факультет: диплом уже стоит у вас дома на полке.",
                     "Два высших подряд — и тогда аспирантура (приём у любого декана).");
            if (c.faculty == null) postgradButtons(pan, p, c);
        } else if (c.faculty == null) {
            int rating = Party.get(p.getUUID());
            if (rating < REQUIRED_RATING) {
                pan.text("Нужна положительная характеристика: рейтинг не ниже " + REQUIRED_RATING + ". Сейчас: " + rating + ".");
            } else {
                boolean extra = extra(c);
                if (extra) {
                    pan.text("Дополнительное образование платное: поступление — " + ENROLL_FEE
                             + " р., попытка дипломного экзамена — " + EXAM_FEE + " р.",
                             "Общий курс повторять не нужно: зачёт уже стоит на всех факультетах.");
                } else {
                    pan.text("Первое высшее образование бесплатное.",
                             "Выбор окончателен до получения диплома. Общий курс — один на все факультеты.");
                }
                boolean canPay = !extra || Currency.balance(p) >= ENROLL_FEE;
                pan.button(extra ? "Поступить на «" + f.title + "» · " + ENROLL_FEE + " р." : "Поступить на «" + f.title + "»",
                           "faculty", f.name(), canPay, canPay ? null : "Не хватает денег: поступление — " + ENROLL_FEE + " р.");
            }
            if (!c.degrees.isEmpty()) postgradButtons(pan, p, c);
        } else if (c.faculty.equals(f.name())) {
            int done = countPassed(c, Exams.facultyLessons(f));
            boolean ready = facultyPassed(c, f);
            boolean labDone = c.labs.contains(f.name());
            boolean dipDone = c.diplomaWorks.contains(f.name());
            pan.text("Вы учитесь на «" + facultyTitle(c.faculty) + "» · " + done + "/12 уроков.");
            if (ready && !labDone) {
                pan.text("Лабораторная работа (не в план, один раз):",
                         "«" + labDescription(f) + "» — принесите декану.");
                pan.button("Сдать лабораторную · " + labDescription(f), "lab_submit", f.name());
            } else if (ready && !dipDone) {
                pan.text("Лабораторная сдана. Дипломная работа:",
                         "«" + diplomaDescription(f) + "» — не засчитывается в пятилетку.");
                pan.button("Сдать дипломную · " + diplomaDescription(f), "diploma_submit", f.name());
            } else if (ready) {
                pan.text("Лабораторная и дипломная сданы.",
                         "Защита дипломного экзамена (" + QUESTIONS + " вопросов, нужно верных: " + PASS_MARK + ").");
                examButton(pan, p, c, Stage.UNI_2, null, KIND_REGULAR);
            } else {
                pan.text("Нужны все 12 уроков (4 общих + 8 профильных).");
            }
        } else {
            pan.text("Вы уже учитесь на «" + facultyTitle(c.faculty) + "».",
                     "Сначала получите диплом там — второе высшее открывается после выпуска.");
        }
        pan.close();
        Ui.send(p, pan);
    }

    private static Journal.Note groupNote(String title, String shortTitle, Careers.Career c, List<Exams.Lesson> ls) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle;
        int done = countPassed(c, ls);
        n.status = done == 0 ? 0 : done == ls.size() ? 2 : 1;
        for (Exams.Lesson l : ls) {
            String mark = c.lessons.contains(l.id()) ? "[✓]" : "[ ]";
            n.lines.add(mark + " Каб. " + cabinetOf(l) + " · " + l.number() + ". " + l.title());
            n.lines.addAll(l.note());
            n.lines.add("");
        }
        if (!n.lines.isEmpty() && n.lines.get(n.lines.size() - 1).isEmpty()) n.lines.remove(n.lines.size() - 1);
        return n;
    }

    // ---------------------------------------------------- реформа: практика (этап E)

    public static final int PRACTICE_PLANKS = 8;        // урок «Труд»: сдать к уроку
    public static final int LAB_COAL = 8, LAB_IRON_ORE = 4;          // Горный: лабораторная
    public static final int LAB_WHEAT = 16, LAB_POTATO = 8;          // Агро: лабораторная
    public static final int LAB_COBBLE = 32, LAB_GLASS = 16;         // Строй: лабораторная
    public static final int DIPLOMA_PICKAXES = 3, DIPLOMA_BREAD = 3, DIPLOMA_GLASS = 3;

    // --- прогулы: ушёл с урока — счётчик за игровые сутки; три — замечание (рейтинг −1, не выговор)
    private static final java.util.Map<UUID, long[]> TRUANCY = new java.util.HashMap<>();   // {сутки, уходов}

    private static void recordTruancy(ServerPlayer p) {
        long day = p.getServer().overworld().getDayTime() / 24000L;
        long[] st = TRUANCY.computeIfAbsent(p.getUUID(), k -> new long[]{day, 0});
        if (st[0] != day) { st[0] = day; st[1] = 0; }
        if (++st[1] == 3) {
            Party.add(p, -1);
            Party.say(p, "Три прогула за сутки — замечание: партийный рейтинг −1.", ChatFormatting.GOLD);
        }
    }

    /** Если урок «Труд» не начался, доски возвращаются. */
    private static void returnPlanks(ServerPlayer p, Exams.Lesson le) {
        if (!"sch102-2".equals(le.id())) return;
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(Items.OAK_PLANKS, PRACTICE_PLANKS);
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    /** Все профильные уроки факультета сданы (лабораторная открывается после них). */
    static boolean profileLessonsDone(Careers.Career c, Faculty f) {
        for (Exams.Lesson l : Exams.profileLessons(f)) if (!c.lessons.contains(l.id())) return false;
        return true;
    }

    private static String labDescription(Faculty f) {
        return switch (f) {
            case MINING -> "8 угля + 4 железной руды";
            case AGRO -> "16 пшеницы + 8 картофеля";
            default -> "32 булыжника + 16 стекла";
        };
    }

    private static String diplomaDescription(Faculty f) {
        return switch (f) {
            case MINING -> "3 железные кирки";
            case AGRO -> "3 буханки хлеба";
            default -> "3 стекла";
        };
    }

    private static void takeLabItems(ServerPlayer p, Faculty f) {
        switch (f) {
            case MINING -> { Party.take(p, Items.COAL, LAB_COAL); Party.take(p, Items.IRON_ORE, LAB_IRON_ORE); }
            case AGRO -> { Party.take(p, Items.WHEAT, LAB_WHEAT); Party.take(p, Items.POTATO, LAB_POTATO); }
            default -> { Party.take(p, Items.COBBLESTONE, LAB_COBBLE); Party.take(p, Items.GLASS, LAB_GLASS); }
        }
    }

    private static boolean hasLabItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Party.count(p, Items.COAL) >= LAB_COAL && Party.count(p, Items.IRON_ORE) >= LAB_IRON_ORE;
            case AGRO -> Party.count(p, Items.WHEAT) >= LAB_WHEAT && Party.count(p, Items.POTATO) >= LAB_POTATO;
            default -> Party.count(p, Items.COBBLESTONE) >= LAB_COBBLE && Party.count(p, Items.GLASS) >= LAB_GLASS;
        };
    }

    private static void takeDiplomaItems(ServerPlayer p, Faculty f) {
        switch (f) {
            case MINING -> Party.take(p, Items.IRON_PICKAXE, DIPLOMA_PICKAXES);
            case AGRO -> Party.take(p, Items.BREAD, DIPLOMA_BREAD);
            default -> Party.take(p, Items.GLASS, DIPLOMA_GLASS);
        }
    }

    private static boolean hasDiplomaItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Party.count(p, Items.IRON_PICKAXE) >= DIPLOMA_PICKAXES;
            case AGRO -> Party.count(p, Items.BREAD) >= DIPLOMA_BREAD;
            default -> Party.count(p, Items.GLASS) >= DIPLOMA_GLASS;
        };
    }

    /** Лабораторная работа: принимает декан своего этажа, один раз, после профильных уроков. */
    public static void submitLab(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Careers.Career c = Careers.get(p);
        if (!Npcs.nearAnyDean(p)) {
            Party.say(p, "Лабораторную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty == null || !c.faculty.equals(f.name())) {
            Party.say(p, "Лабораторную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (c.labs.contains(f.name())) {
            Party.say(p, "Лабораторная уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!profileLessonsDone(c, f)) {
            Party.say(p, "Лабораторная открывается после восьми профильных уроков.", ChatFormatting.RED);
            return;
        }
        if (!hasLabItems(p, f)) {
            Party.say(p, "Нужно принести: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeLabItems(p, f);
        c.labs.add(f.name());
        Party.say(p, "Лабораторная принята. Осталось дипломная работа: " + diplomaDescription(f) + ".", ChatFormatting.GREEN);
    }

    /** Дипломная работа: принимает декан, после всех 12 уроков и лабораторной. */
    public static void submitDiploma(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Careers.Career c = Careers.get(p);
        if (!Npcs.nearAnyDean(p)) {
            Party.say(p, "Дипломную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty == null || !c.faculty.equals(f.name())) {
            Party.say(p, "Дипломную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (!facultyPassed(c, f)) {
            Party.say(p, "Сначала все 12 уроков (4 общих + 8 профильных).", ChatFormatting.RED);
            return;
        }
        if (!c.labs.contains(f.name())) {
            Party.say(p, "Сначала лабораторная: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        if (c.diplomaWorks.contains(f.name())) {
            Party.say(p, "Дипломная работа уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!hasDiplomaItems(p, f)) {
            Party.say(p, "Нужно принести: " + diplomaDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeDiplomaItems(p, f);
        c.diplomaWorks.add(f.name());
        Party.say(p, "Дипломная работа принята. Осталась защита — у декана.", ChatFormatting.GREEN);
    }
}
