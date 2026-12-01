package ru.sovietcraft.education;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;

import ru.sovietcraft.ui.Journal;

import ru.sovietcraft.city.City;
import ru.sovietcraft.city.CityGeometry;
import ru.sovietcraft.Kgb;
import ru.sovietcraft.core.MoneyJournal;
import ru.sovietcraft.ModItems;
import ru.sovietcraft.ModSounds;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.Watchman;
import ru.sovietcraft.world.NpcRegistry;


import ru.sovietcraft.work.Jobs;

import ru.sovietcraft.economy.Currency;

import ru.sovietcraft.player.Career;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.player.Money;
import ru.sovietcraft.player.Wallet;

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

    private static ExamSession session(UUID id) {
        var active = SovietWorld.active().profile(id).education().activeSession();
        return active instanceof ExamSession exam ? exam : null;
    }

    private static void setSession(UUID id, ExamSession session) {
        SovietWorld.active().profile(id).education().setActiveSession(session);
    }

    private static void clearSession(UUID id) {
        SovietWorld.active().profile(id).education().clearActiveSession();
    }

    public static void reset() {
        for (var profile : SovietWorld.active().profiles()) profile.education().reset();
    }

    // --------------------------------------------------------------- состояние

    /** Следующий экзамен или null (например, нужно сначала поступить на факультет). */
    static Stage nextStage(Career c) {
        if (c.stage() < 3) return Stage.values()[c.stage()];
        if (c.faculty() == null) return null;
        return c.stage() == 3 ? Stage.UNI_1 : Stage.UNI_2;
    }

    private static boolean extra(Career c) { return c.hasDegrees(); }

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

    /** Строки для модуля «Образование» в личном деле. */
    public static List<String> educationLines(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<String> out = new ArrayList<>();
        if (reformSchool(c)) {
            if (c.stage() >= 3) out.add("Школа №1: аттестат зрелости получен");
            else {
                int lo = countPassed(c, QuestionBank.schoolStageLessons(1)) + countPassed(c, QuestionBank.schoolStageLessons(2));
                int hi = countPassed(c, QuestionBank.schoolStageLessons(3));
                out.add("Школа №1: 1 этаж " + lo + "/8 · 2 этаж " + hi + "/8");
                Lesson next = nextSchoolLesson(c);
                if (next != null) out.add("Следующий урок: каб. " + cabinetOf(next) + ", " + next.title());
            }
            if (c.faculty() != null) {
                List<Lesson> fl = QuestionBank.facultyLessons(Faculty.of(c.faculty()));
                out.add("Университет: " + facultyTitle(c.faculty()) + " · " + countPassed(c, fl) + "/12"
                        + (allCorePassed(c) ? " (общие 4/4 — перезачёт)" : ""));
                out.add("Дипломная работа: " + (c.hasDiplomaWork(c.faculty()) ? "сдана" : "не сдана")
                        + (c.hasDiplomaWork(c.faculty()) ? "" : " (" + diplomaDescription(Faculty.of(c.faculty())) + ")"));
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

    private static List<Lesson> lessonsOf(String... teachers) {
        List<Lesson> out = new ArrayList<>();
        for (String t : teachers) out.addAll(QuestionBank.lessonsOfTeacher(t));
        return out;
    }

    /** Конспекты всех этапов (открытые содержат текст). */
    public static List<Journal.Note> notes(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<Journal.Note> list = new ArrayList<>();
        if (reformSchool(c)) {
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

    private static Journal.Note note(String title, String shortTitle, int status, Stage stage, Faculty f, Postgrad pg) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle; n.status = status;
        if (status > 0) {
            if (pg != null) n.lines.addAll(QuestionBank.lesson(pg));
            else n.lines.addAll(QuestionBank.lesson(stage, f));
        }
        return n;
    }

    private static Journal.Note postgradNote(Postgrad pg, int status) {
        Journal.Note n = new Journal.Note();
        n.title = pg.title; n.shortTitle = pg.shortTitle; n.status = status;
        if (status > 0) n.lines.addAll(QuestionBank.lesson(pg));
        return n;
    }

    // ------------------------------------------------------------------ окна

    public static Panel open(ServerPlayer p, String institution) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        return institution.equals("school") ? openSchool(p, c) : openUniversity(p, c);
    }

    private static boolean reformSchool(Career c) {
        return !City.isLegacy() || !c.lessonCount() == 0;
    }

    private static Panel openSchool(ServerPlayer p, Career c) {
        return reformSchool(c) ? openSchoolReform(p, c) : openSchoolLegacy(p, c);
    }

    private static Panel openSchoolLegacy(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("Школа №1");
        if (c.stage() >= 3) {
            pan.text("Вы окончили школу: аттестат зрелости получен.",
                     "Следующая ступень — университет. Ищите профессора.");
            pan.close();
            return pan.build();
        }
        Stage st = Stage.values()[c.stage()];
        pan.text("Ваш этап: " + st.title + ". Прочитайте конспект (он останется в личном деле), затем сдавайте экзамен ("
                 + QUESTIONS + " вопросов, нужно верных: " + PASS_MARK + ").", "");
        for (String l : QuestionBank.lesson(st, null)) pan.text(l);
        examButton(pan, p, c, st, null, SessionKind.REGULAR);
        pan.close();
        return pan.build();
    }

    private static Panel openUniversity(ServerPlayer p, Career c) {
        return reformSchool(c) ? openUniversityReform(p, c) : openUniversityLegacy(p, c);
    }

    private static Panel openUniversityLegacy(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("Университет");
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.close(); return pan.build();
        }
        if (c.hasDegrees()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees()) t.add(facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".", "");
        }
        if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            pan.text("Вы учитесь: " + pg.title + ". Экзамен: " + QUESTIONS + " вопросов, нужно верных: "
                     + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
            for (String l : QuestionBank.lesson(pg)) pan.text(l);
            examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
            pan.close();
            return pan.build();
        }
        if (c.faculty() == null) {
            int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
            if (rating < REQUIRED_RATING) {
                pan.text("Для поступления нужна положительная характеристика: партийный рейтинг не ниже "
                         + REQUIRED_RATING + ". Сейчас: " + rating + ".");
                pan.close(); return pan.build();
            }
            List<Faculty> avail = new ArrayList<>();
            for (Faculty f : Faculty.values()) if (!c.hasDegree(f.name())) avail.add(f);
            if (avail.isEmpty()) {
                pan.text("Вы получили дипломы всех факультетов. Осталась аспирантура.");
                postgradButtons(pan, p, c);
                pan.close(); return pan.build();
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
                pan.button(extra ? f.title + " · " + ENROLL_FEE + " р." : f.title, Command.of(Kind.FACULTY, f.name()), canPay, canPay ? null : "Не хватает денег: поступление стоит " + ENROLL_FEE + " р.");
            }
            postgradButtons(pan, p, c);
            pan.close();
            return pan.build();
        }
        Faculty f = Faculty.of(c.faculty());
        Stage st = nextStage(c);
        pan.text("Факультет: " + facultyTitle(c.faculty()) + ". Ваш этап: " + st.title + ". Экзамен: " + QUESTIONS
                 + " вопросов, нужно верных: " + PASS_MARK + "."
                 + (st == Stage.UNI_2 && extra(c) ? " Попытка стоит " + EXAM_FEE + " р." : ""), "");
        for (String l : QuestionBank.lesson(st, f)) pan.text(l);
        examButton(pan, p, c, st, null, SessionKind.REGULAR);
        pan.close();
        return pan.build();
    }

    /** Кнопки аспирантуры/докторантуры (если диплом уже есть). */
    private static void postgradButtons(PanelBuilder pan, ServerPlayer p, Career c) {
        if (!c.hasDegrees()) return;
        Postgrad next = c.postgrad() < 3 ? Postgrad.ofLevel(c.postgrad() + 1) : null;
        if (next == null) {
            pan.text("Вы доктор наук. Выше — только должности и ордена.");
            return;
        }
        int fee = POSTGRAD_FEE[c.postgrad()];
        int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
        boolean ok = rating >= REQUIRED_RATING && Currency.balance(p) >= fee;
        pan.button("Поступить: " + next.title + " · " + fee + " р.", Command.of(Kind.POSTGRAD, String.valueOf(next.level())), ok, rating < REQUIRED_RATING ? "Нужен рейтинг не ниже " + REQUIRED_RATING
                        : Currency.balance(p) < fee ? "Не хватает денег: " + fee + " р." : null);
    }

    private static int feeForPost(Career c) {
        int idx = Math.min(POSTGRAD_FEE.length - 1, Math.max(0, c.postgradStudy() - 1));
        return POSTGRAD_FEE[idx];
    }

    private static int feeFor(Career c, Stage st) {
        return (st == Stage.UNI_2 && extra(c)) ? EXAM_FEE : 0;
    }

    private static void examButton(PanelBuilder pan, ServerPlayer p, Career c, Stage st, Postgrad pg, SessionKind kind) {
        int number = kind == SessionKind.POSTGRAD && pg != null ? pg.number() : st.number();
        long left = c.retryAt() - System.currentTimeMillis();
        ExamSession s = session(p.getUUID());
        boolean active = s != null && s.kind() == kind && s.expiresAt() >= System.currentTimeMillis()
                         && (kind != SessionKind.REGULAR || s.stage() == st) && (kind != SessionKind.POSTGRAD || s.postgrad() == pg);
        int fee = kind == SessionKind.POSTGRAD ? feeForPost(c) : kind == SessionKind.REGULAR ? feeFor(c, st) : 0;
        String label = active ? "Продолжить экзамен" : fee > 0 ? "Сдать экзамен · " + fee + " р." : "Сдать экзамен";
        if (left > 0 && !active) {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)), false, "Пересдача возможна через " + (left / 1000 + 1) + " с.");
        } else if (!active && fee > 0 && Currency.balance(p) < fee) {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)), false, "Не хватает денег: попытка стоит " + fee + " р.");
        } else {
            pan.button(label, Command.of(Kind.EXAM_START, String.valueOf(number)));
        }
    }

    // --------------------------------------------------------------- действия

    public static Panel chooseFaculty(ServerPlayer p, String arg) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Faculty f = Faculty.of(arg);
        if (f == null || c.stage() < 3 || c.faculty() != null || c.hasDegree(f.name())) return null;
        if (SovietWorld.active().profile(p.getUUID()).rating().value() < REQUIRED_RATING) { return open(p, "university"); }
        if (extra(c)) {
            if (!Wallet.take(p, ModItems.RUBLE, ENROLL_FEE)) {
                Chat.say(p, "Не хватает денег: поступление стоит " + ENROLL_FEE + " р.", ChatFormatting.RED);
                return open(p, "university");
            }
            MoneyJournal.add(p, "Поступление", Money.of(-ENROLL_FEE));
        }
        c.setFaculty(f.name());
        Chat.say(p, "Вы зачислены: " + f.title + (extra(c) ? " (за " + ENROLL_FEE + " р.)." : "."), ChatFormatting.GREEN);
        return open(p, "university");
    }

    /** Поступление в аспирантуру/докторантуру. */
    public static Panel enrollPostgrad(ServerPlayer p, String arg) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int lvl;
        try { lvl = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        Postgrad pg = Postgrad.ofLevel(lvl);
        if (pg == null || !c.hasDegrees() || c.faculty() != null || c.postgradStudy() > 0 || lvl != c.postgrad() + 1) return null;
        if (!Npcs.nearInstitution(p, "university")) {
            Chat.say(p, "Зачисление проводит профессор в университете.", ChatFormatting.RED);
            return null;
        }
        if (SovietWorld.active().profile(p.getUUID()).rating().value() < REQUIRED_RATING) {
            Chat.say(p, "Нужен партийный рейтинг не ниже " + REQUIRED_RATING + ".", ChatFormatting.RED);
            return open(p, "university");
        }
        int fee = POSTGRAD_FEE[c.postgrad()];
        if (!Wallet.take(p, ModItems.RUBLE, fee)) {
            Chat.say(p, "Не хватает денег: поступление стоит " + fee + " р.", ChatFormatting.RED);
            return open(p, "university");
        }
        MoneyJournal.add(p, "Поступление: " + pg.shortTitle, Money.of(-fee));
        c.setPostgradStudy(lvl);
        Chat.say(p, "Вы зачислены: " + pg.title + " (за " + fee + " р.).", ChatFormatting.GREEN);
        return open(p, "university");
    }

    public static Panel startExam(ServerPlayer p, String arg) {
        int n;
        try { n = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        if (n >= 100) { return startPostExam(p, n); }

        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Stage st = nextStage(c);
        if (st == null || n != st.number()) return null;

        // реформа: допуск к итоговому экзамену только при всех уроках этапа
        if (reformSchool(c)) {
            boolean ok = switch (st) {
                case SCHOOL_1 -> schoolStagePassed(c, 1);
                case SCHOOL_2 -> schoolStagePassed(c, 2);
                case SCHOOL_3 -> schoolStagePassed(c, 3);
                case UNI_1 -> allCorePassed(c);
                case UNI_2 -> {
                    Faculty ff = Faculty.of(c.faculty());
                    yield ff != null && facultyPassed(c, ff)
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
        ExamSession s = session(id);
        if (s != null && (s.kind() != SessionKind.REGULAR || s.stage() != st || s.isExpired(now))) { clearSession(id); s = null; }
        if (s == null) {
            long left = c.retryAt() - now;
            if (left > 0) {
                Chat.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                return open(p, st.institution);
            }
            int fee = feeFor(c, st);
            if (fee > 0) {
                if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                    Chat.say(p, "Экзамен платный: нужно " + fee + " р.", ChatFormatting.RED);
                    return open(p, st.institution);
                }
                MoneyJournal.add(p, "Экзамен: диплом", Money.of(-fee));
                Chat.say(p, "Оплачена попытка экзамена: " + fee + " р.", ChatFormatting.YELLOW);
            }
            s = newSession(st, f, null, SessionKind.REGULAR, st.institution);
            setSession(id, s);
        }
        return sendQuestion(p, s);
    }

    private static Panel startPostExam(ServerPlayer p, int n) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        Postgrad pg = Postgrad.ofLevel(n - 100);
        if (pg == null || c.postgradStudy() != pg.level()) return null;
        if (!Npcs.nearInstitution(p, "university")) {
            Chat.say(p, "Экзамен принимают только в университете: подойдите к профессору.", ChatFormatting.RED);
            return null;
        }
        UUID id = p.getUUID();
        long now = System.currentTimeMillis();
        ExamSession s = session(id);
        if (s != null && (s.kind() != SessionKind.POSTGRAD || s.postgrad() != pg || s.isExpired(now))) { clearSession(id); s = null; }
        if (s == null) {
            long left = c.retryAt() - now;
            if (left > 0) {
                Chat.say(p, "Пересдача возможна через " + (left / 1000 + 1) + " с.", ChatFormatting.RED);
                return open(p, "university");
            }
            int fee = feeForPost(c);
            if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                Chat.say(p, "Попытка платная: нужно " + fee + " р.", ChatFormatting.RED);
                return open(p, "university");
            }
            MoneyJournal.add(p, "Экзамен: степень", Money.of(-fee));
            s = newSession(null, null, pg, SessionKind.POSTGRAD, "university");
            setSession(id, s);
        }
        return sendQuestion(p, s);
    }

    /** Платные курсы: 2 вопроса, +1 разряд. */
    public static Panel startCourses(ServerPlayer p) {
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
        ExamSession s = session(id);
        if (s != null && s.kind() == SessionKind.COURSE) {
            if (System.currentTimeMillis() <= s.expiresAt()) { return sendQuestion(p, s); }
            clearSession(id);
        }
        long today = new GameClock().day(p.getServer()).value();
        if (c.counter("course_day", -1) == (int) today) {
            Chat.say(p, "Курсы проходят раз в сутки. Приходите завтра.", ChatFormatting.RED);
            return null;
        }
        if (!Wallet.take(p, ModItems.RUBLE, COURSE_FEE)) {
            Chat.say(p, "Курсы платные: " + COURSE_FEE + " р.", ChatFormatting.RED);
            return null;
        }
        c.setCounter("course_day", (int) today);
        MoneyJournal.add(p, "Курсы", Money.of(-COURSE_FEE));
        s = newSession(null, null, null, SessionKind.COURSE, "hr");
        s.clearQuestions();
        List<QuestionBank.Q> pool = new ArrayList<>(QuestionBank.coursePool());
        Collections.shuffle(pool);
        for (QuestionBank.Q q : pool.subList(0, Math.min(COURSE_QUESTIONS, pool.size()))) {
            List<String> opts = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(opts);
            s.addQuestion(q.text(), opts, opts.indexOf(q.right()));
        }
        s.setExpiresAt(System.currentTimeMillis() + SESSION_MS);
        setSession(id, s);
        return sendQuestion(p, s);
    }

    public static Panel answer(ServerPlayer p, String arg) {
        ExamSession s = session(p.getUUID());
        if (s == null) return null;
        if (s.isExpired(System.currentTimeMillis())) {
            clearSession(p.getUUID());
            Chat.say(p, "Время экзамена вышло. Начните заново.", ChatFormatting.RED);
            return null;
        }
        if (s.kind() == SessionKind.LESSON) {
            Lesson le = QuestionBank.lessonById(s.lessonId());
            if (le == null || !inLessonRoom(p, le)) {
                recordTruancy(p);
                clearSession(p.getUUID());
                Chat.say(p, "Вы покинули аудиторию: урок аннулирован.", ChatFormatting.RED);
                return null;
            }
        } else if (!Npcs.nearPlace(p, s.institution())) {
            clearSession(p.getUUID());
            Chat.say(p, "Вы покинули аудиторию: экзамен аннулирован.", ChatFormatting.RED);
            return null;
        }
        int choice;
        try { choice = Integer.parseInt(arg); } catch (NumberFormatException e) { return null; }
        if (choice < 0 || choice >= s.currentOptions().size()) return null;

        return s.answer(choice) ? sendQuestion(p, s) : finish(p, s);
    }

    // ----------------------------------------------------------------- внутреннее

    private static ExamSession newSession(Stage st, Faculty f, Postgrad pg, SessionKind kind, String institution) {
        List<QuestionBank.Q> pool = new ArrayList<>(switch (kind) {
            case POSTGRAD -> QuestionBank.pool(pg);
            case COURSE -> QuestionBank.coursePool();
            default -> QuestionBank.pool(st, f);
        });
        Collections.shuffle(pool);
        ExamSession session = new ExamSession(st, pg, kind, institution, null,
            System.currentTimeMillis() + SESSION_MS);
        for (QuestionBank.Q q : pool.subList(0, Math.min(QUESTIONS, pool.size()))) {
            List<String> options = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(options);
            session.addQuestion(q.text(), options, options.indexOf(q.right()));
        }
        return session;
    }

    private static Panel sendQuestion(ServerPlayer p, ExamSession s) {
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

    /** Шпаргалка: списать один ответ. 25 % — КГБ назначит проверку. */
    public static void cheat(ServerPlayer p) {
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

    /** Подсказка соседа: только урок, только если рядом есть сдавший этот урок. Без награды. */
    public static void neighborHint(ServerPlayer p) {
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

    /** Второй игрок в этой же аудитории, сдавший данный урок (мультиплеерная механика). */
    private static ServerPlayer neighborHelper(ServerPlayer p, String lessonId) {
        if (lessonId == null) return null;
        Lesson le = QuestionBank.lessonById(lessonId);
        if (le == null) return null;
        for (ServerPlayer o : p.getServer().getPlayerList().getPlayers()) {
            if (o == p || !o.level().equals(p.level())) continue;
            if (!inLessonRoom(o, le)) continue;
            if (SovietWorld.active().profile(o.getUUID()).career().hasLesson(lessonId)) return o;
        }
        return null;
    }

    private static Panel finish(ServerPlayer p, ExamSession s) {
        clearSession(p.getUUID());
        if (s.kind() == SessionKind.LESSON)
            p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.35f);
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        int total = s.questionCount();
        boolean pass = switch (s.kind()) {
            case COURSE -> s.correctAnswers() >= COURSE_QUESTIONS;
            case LESSON -> s.correctAnswers() >= LESSON_QUESTIONS;
            default -> s.correctAnswers() >= PASS_MARK;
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
                if (first && allCorePassed(c) && c.stage() == 3) {
                    c.setStage(4);
                    Currency.give(p, Money.of(GENERAL_REWARD));
                    MoneyJournal.add(p, "Стипендия: общие дисциплины", Money.of(GENERAL_REWARD));
                    SovietWorld.active().profile(p.getUUID()).changeRating(GENERAL_RATING);
                    pan.text("Все общие дисциплины сданы! Общий курс закрыт: " + GENERAL_REWARD
                             + " р. и рейтинг +" + GENERAL_RATING + ".");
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
                boolean extra = extra(c);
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
                .setLessonRetryAt(s.lessonId(), System.currentTimeMillis() + LESSON_RETRY_MS);
            boolean school = s.lessonId().startsWith("sch");
            pan.text("Нужно " + LESSON_QUESTIONS + " верных из " + total + ". Пересдача через 60 с (или сразу за "
                     + (school ? LESSON_RETRY_FEE_SCHOOL : LESSON_RETRY_FEE_UNI) + " р.).");
        } else {
            c.setRetryAt(System.currentTimeMillis() + RETRY_MS);
            pan.text("Экзамен не сдан. Перечитайте конспект: пересдача через 2 минуты"
                     + (s.kind() == SessionKind.POSTGRAD ? " (и новая оплата)." : s.stage() == Stage.UNI_2 && extra(c) ? " (и новая оплата " + EXAM_FEE + " р.)." : "."));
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
        Currency.give(p, Money.of(rubles));
        MoneyJournal.add(p, st == Stage.UNI_1 || st == Stage.UNI_2 ? "Стипендия" : "Экзамен сдан", Money.of(rubles));
        SovietWorld.active().profile(p.getUUID()).changeRating(rating);
        return "Награда: " + rubles + " р." + note + ", партийный рейтинг +" + rating + ".";
    }

    // ------------------------------------------------------- реформа: уроки

    /** Все четыре общих дисциплины сданы. */
    static boolean allCorePassed(Career c) {
        for (Lesson l : QuestionBank.coreLessons()) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    /** Все уроки этапа школы сданы (1 — начальная, 2 — средняя, 3 — старшая). */
    static boolean schoolStagePassed(Career c, int stage) {
        for (Lesson l : QuestionBank.schoolStageLessons(stage)) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    /** Все уроки факультета сданы (4 общих + 8 профильных). */
    static boolean facultyPassed(Career c, Faculty f) {
        for (Lesson l : QuestionBank.facultyLessons(f)) if (!c.hasLesson(l.id())) return false;
        return true;
    }

    /** Сколько уроков из списка сдано (для прогресса в окнах и деле). */
    static int countPassed(Career c, List<Lesson> ls) {
        int n = 0;
        for (Lesson l : ls) if (c.hasLesson(l.id())) n++;
        return n;
    }

    /** Игрок стоит в кабинете преподавателя этого урока (прямоугольник кабинета, не радиус). */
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

    /** Предыдущий урок кабинета должен быть сдан (1 → 2 → …). */
    static boolean lessonOrderOk(Career c, Lesson le) {
        if (le.number() <= 1) return true;
        for (Lesson other : QuestionBank.lessonsOfTeacher(le.teacher()))
            if (other.number() == le.number() - 1) return c.hasLesson(other.id());
        return true;
    }

    /** Почему урок недоступен (null — доступен). */
    private static String lessonBlockReason(Career c, Lesson le) {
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

    /** Запуск урока: аргумент — id урока (sch101-1, uni-core-2, …). Проверено на сервере. */
    public static Panel startLesson(ServerPlayer p, String arg) {
        Lesson le = QuestionBank.lessonById(arg);
        if (le == null) return null;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (c.hasLesson(le.id())) {
            Chat.say(p, "Урок «" + le.title() + "» уже сдан.", ChatFormatting.YELLOW);
            return null;
        }
        if ("sch102-2".equals(le.id()) && !Wallet.take(p, Items.OAK_PLANKS, PRACTICE_PLANKS)) {
            Chat.say(p, "К уроку «Труд» нужно принести 8 досок.", ChatFormatting.RED);
            return null;
        }
        String blocked = lessonBlockReason(c, le);
        if (blocked != null) { returnPlanks(p, le); Chat.say(p, blocked, ChatFormatting.RED); return null; }
        if (!lessonOrderOk(c, le)) {
            returnPlanks(p, le);
            Chat.say(p, "Сначала сдайте предыдущий урок этого кабинета.", ChatFormatting.RED);
            return null;
        }
        if (!inLessonRoom(p, le)) {
            returnPlanks(p, le);
            Chat.say(p, "Урок сдаётся в кабинете преподавателя.", ChatFormatting.RED);
            return null;
        }
        var educationState = SovietWorld.active().profile(p.getUUID()).education();
        long now = System.currentTimeMillis();
        long until = educationState.lessonRetryAt(le.id());
        boolean school = le.id().startsWith("sch");
        int fee = school ? LESSON_RETRY_FEE_SCHOOL : LESSON_RETRY_FEE_UNI;
        if (until > now) {
            if (!Wallet.take(p, ModItems.RUBLE, fee)) {
                returnPlanks(p, le);
                Chat.say(p, "Пересдача возможна через " + ((until - now) / 1000 + 1) + " с. (ускорить — " + fee + " р.)", ChatFormatting.RED);
                return null;
            }
            MoneyJournal.add(p, "Досрочная пересдача: " + le.title(), Money.of(-fee));
            Chat.say(p, "Оплачена досрочная пересдача: " + fee + " р.", ChatFormatting.YELLOW);
            educationState.clearLessonRetryAt(le.id());
        }
        UUID id = p.getUUID();
        clearSession(id);   // одновременно только один урок/экзамен
        List<QuestionBank.Q> pool = new ArrayList<>(le.questions());
        Collections.shuffle(pool);
        ExamSession s = new ExamSession(null, null, SessionKind.LESSON,
            school ? "school" : "university", le.id(), now + LESSON_SESSION_MS);
        for (QuestionBank.Q q : pool.subList(0, Math.min(LESSON_QUESTIONS, pool.size()))) {
            List<String> options = new ArrayList<>(List.of(q.right(), q.w1(), q.w2(), q.w3()));
            Collections.shuffle(options);
            s.addQuestion(q.text(), options, options.indexOf(q.right()));
        }
        setSession(id, s);
        p.level().playSound(null, p.blockPosition(), ModSounds.BELL, SoundSource.BLOCKS, 0.8f, 1.0f);
        return sendQuestion(p, s);
    }

    // ------------------------------------------------- реформа: окна и навигация

    static String cabinetOf(Lesson le) {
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

    static Lesson nextSchoolLesson(Career c) {
        for (int st = 1; st <= 3; st++)
            for (Lesson l : QuestionBank.schoolStageLessons(st))
                if (!c.hasLesson(l.id())) return l;
        return null;
    }

    private static String surname(String shortName) {
        int i = shortName.lastIndexOf(' ');
        return i >= 0 ? shortName.substring(i + 1) : shortName;
    }

    /** Клик по преподавателю: его кабинет (директор/декан — служебное окно). */
    public static Panel openTeacher(ServerPlayer p, String teacherId) {
        Teacher t = NpcRegistry.teacher(teacherId);
        if (t == null) return null;
        if (teacherId.equals("sch203")) { return openDirector(p); }
        if (teacherId.equals("uni104") || teacherId.equals("uni204") || teacherId.equals("uni304")) { return openDean(p, t); }
        return openCabinet(p, t);
    }

    /** Навигация «назад» без повторной проверки близости. */
    public static Panel studyBack(ServerPlayer p, String arg) {
        if (arg.startsWith("school:")) return openSchoolFloor(p, arg.substring(7));
        if (arg.startsWith("uni:")) return openUniversityFloor(p, arg.substring(4));
        if (arg.equals("school") || arg.equals("university")) return open(p, arg);
        return null;
    }

    /** Конспекты кабинета (окно урока). */
    public static Panel openLessonNote(ServerPlayer p, String teacherId) {
        Teacher t = NpcRegistry.teacher(teacherId);
        if (t == null) return null;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        List<Lesson> ls = QuestionBank.lessonsOfTeacher(teacherId);
        Lesson nextCheck = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !lessonOrderOk(c, nextCheck)) {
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

    private static Panel openCabinet(ServerPlayer p, Teacher t) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        String inst = t.id().startsWith("sch") ? "ШКОЛА №1" : "УНИВЕРСИТЕТ";
        List<Lesson> ls = QuestionBank.lessonsOfTeacher(t.id());
        Lesson nextCheck = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { nextCheck = l; break; }
        if (nextCheck != null && !lessonOrderOk(c, nextCheck)) {
            Chat.say(p, "Сначала сдайте предыдущий урок этого кабинета (урок " + (nextCheck.number() - 1) + ").", ChatFormatting.RED);
            return null;
        }
        int done = countPassed(c, ls);
        PanelBuilder pan = PanelBuilder.of(inst + " · КАБ. " + t.cabinet() + " · " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        pan.progress(floorLine(t.id()) + " · " + done + "/" + ls.size() + " уроков");
        for (Lesson l : ls)
            pan.text((c.hasLesson(l.id()) ? "[✓] " : "[ ] ") + l.number() + ". " + l.title());
        Lesson next = null;
        for (Lesson l : ls) if (!c.hasLesson(l.id())) { next = l; break; }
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
            pan.button("Сдать урок " + next.number() + " · " + next.title(), Command.of(Kind.LESSON_START, next.id()), ok, hint);
        }
        if (t.id().equals("sch101") && c.stage() == 0 && schoolStagePassed(c, 1))
            examButton(pan, p, c, Stage.SCHOOL_1, null, SessionKind.REGULAR);
        if (t.id().equals("sch103") && c.stage() == 1 && schoolStagePassed(c, 2))
            examButton(pan, p, c, Stage.SCHOOL_2, null, SessionKind.REGULAR);
        pan.button("Конспект", Command.of(Kind.LESSON_NOTE, t.id()));
        pan.close();
        return pan.build();
    }

    private static Panel openSchoolReform(ServerPlayer p, Career c) {
        List<Lesson> st1 = QuestionBank.schoolStageLessons(1);
        List<Lesson> st2 = QuestionBank.schoolStageLessons(2);
        List<Lesson> st3 = QuestionBank.schoolStageLessons(3);
        int d1 = countPassed(c, st1) + countPassed(c, st2);
        int d2 = countPassed(c, st3);
        PanelBuilder pan = PanelBuilder.of("ШКОЛА №1");
        pan.text("1 этаж · Начальная и средняя школа: " + d1 + "/8",
                 "2 этаж · Старшая школа: " + d2 + "/8", "");
        Lesson next = nextSchoolLesson(c);
        if (next != null) pan.text("Следующий урок: каб. " + cabinetOf(next) + " · " + next.title());
        if (c.stage() < 3) {
            for (int s = 1; s <= 3; s++) {
                if (c.stage() == s - 1 && schoolStagePassed(c, s)) {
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

    private static Panel openSchoolFloor(ServerPlayer p, String arg) {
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
            pan.button(t.cabinet() + " · " + surname(t.shortName()) + " · " + countPassed(c, ls) + "/" + ls.size(), Command.of(Kind.STUDY_TEACHER, t.id()), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        if (floor == 2) pan.text("КАБ. 204 · Актовый зал");
        pan.button("Назад", Command.of(Kind.STUDY, "school"));
        pan.close();
        return pan.build();
    }

    private static Panel openDirector(ServerPlayer p) {
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("ШКОЛА №1 · КАБ. 203 · ДИРЕКТОР П. С. ГРОМОВ");
        if (c.stage() < 2) {
            pan.text("Старшая школа открывается после средней (каб. 103–104).");
        } else if (c.stage() == 2) {
            boolean ready = schoolStagePassed(c, 3);
            pan.text(ready ? "Все 8 уроков старшей школы сданы."
                           : "Нужны все 8 уроков старшей школы: каб. 201–202.");
            examButton(pan, p, c, Stage.SCHOOL_3, null, SessionKind.REGULAR);
        } else {
            pan.text("Школа окончена: аттестат зрелости у вас на руках.",
                     "Дорога в университет — деканаты на 1–3 этажах.");
        }
        pan.close();
        return pan.build();
    }

    private static Panel openUniversityReform(ServerPlayer p, Career c) {
        PanelBuilder pan = PanelBuilder.of("УНИВЕРСИТЕТ");
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
            pan.button("В школу", Command.of(Kind.STUDY, "school"));
            pan.close(); return pan.build();
        }
        if (c.hasDegrees()) {
            List<String> t = new ArrayList<>();
            for (String d : c.degrees()) t.add(facultyTitle(d));
            pan.text("Ваши дипломы: " + String.join(", ", t) + ".");
        }
        int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
        pan.text("Приём: аттестат зрелости и рейтинг не ниже " + REQUIRED_RATING + " (сейчас " + rating + ").",
                 "Общий курс одинаковый на всех факультетах: сдал один раз — зачёт стоит на всех.", "");
        if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + QUESTIONS + " вопросов, нужно верных: "
                     + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
            examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
        } else if (c.faculty() != null) {
            Faculty f = Faculty.of(c.faculty());
            pan.text("Вы учитесь: " + facultyTitle(c.faculty()) + " · " + countPassed(c, QuestionBank.facultyLessons(f)) + "/12.",
                     "Диплом защищают у декана своего этажа (каб. 104, 204 или 304).", "");
        }
        pan.button("1 этаж · Горный · " + facultyProgress(c, 0), Command.of(Kind.STUDY_BACK, "uni:1"));
        pan.button("2 этаж · Агрономический · " + facultyProgress(c, 1), Command.of(Kind.STUDY_BACK, "uni:2"));
        pan.button("3 этаж · Строительный · " + facultyProgress(c, 2), Command.of(Kind.STUDY_BACK, "uni:3"));
        postgradButtons(pan, p, c);
        pan.close();
        return pan.build();
    }

    private static String facultyProgress(Career c, int index) {
        Faculty f = Faculty.values()[index];
        return countPassed(c, QuestionBank.facultyLessons(f)) + "/12";
    }

    private static Panel openUniversityFloor(ServerPlayer p, String arg) {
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
            pan.button(t.cabinet() + " · " + name + " · " + countPassed(c, ls) + "/" + ls.size(), Command.of(Kind.STUDY_TEACHER, t.id()), true, "Каб. " + t.cabinet() + " · " + t.shortName());
        }
        pan.button("Назад", Command.of(Kind.STUDY, "university"));
        pan.close();
        return pan.build();
    }

    private static Panel openDean(ServerPlayer p, Teacher t) {
        Faculty f = switch (t.id()) {
            case "uni104" -> Faculty.MINING;
            case "uni204" -> Faculty.AGRO;
            case "uni304" -> Faculty.BUILD;
            default -> Faculty.BUILD;
        };
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        PanelBuilder pan = PanelBuilder.of("УНИВЕРСИТЕТ · КАБ. " + t.cabinet() + " · ДЕКАН " + t.shortName().toUpperCase(java.util.Locale.ROOT));
        if (c.stage() < 3) {
            pan.text("Без аттестата зрелости вас не примут. Сначала закончите школу.");
        } else if (c.postgradStudy() > 0) {
            Postgrad pg = Postgrad.ofLevel(c.postgradStudy());
            if (pg != null) {
                pan.text("Вы учитесь: " + pg.title + ". Экзамен у декана: " + QUESTIONS + " вопросов, нужно верных: "
                         + PASS_MARK + ". Попытка стоит " + feeForPost(c) + " р.", "");
                examButton(pan, p, c, null, pg, SessionKind.POSTGRAD);
            }
        } else if (c.hasDegree(f.name())) {
            pan.text("Вы окончили этот факультет: диплом уже стоит у вас дома на полке.",
                     "Два высших подряд — и тогда аспирантура (приём у любого декана).");
            if (c.faculty() == null) postgradButtons(pan, p, c);
        } else if (c.faculty() == null) {
            int rating = SovietWorld.active().profile(p.getUUID()).rating().value();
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
                pan.button(extra ? "Поступить на «" + f.title + "» · " + ENROLL_FEE + " р." : "Поступить на «" + f.title + "»", Command.of(Kind.FACULTY, f.name()), canPay, canPay ? null : "Не хватает денег: поступление — " + ENROLL_FEE + " р.");
            }
            if (c.hasDegrees()) postgradButtons(pan, p, c);
        } else if (c.faculty().equals(f.name())) {
            int done = countPassed(c, QuestionBank.facultyLessons(f));
            boolean ready = facultyPassed(c, f);
            boolean labDone = c.hasLab(f.name());
            boolean dipDone = c.hasDiplomaWork(f.name());
            pan.text("Вы учитесь на «" + facultyTitle(c.faculty()) + "» · " + done + "/12 уроков.");
            if (ready && !labDone) {
                pan.text("Лабораторная работа (не в план, один раз):",
                         "«" + labDescription(f) + "» — принесите декану.");
                pan.button("Сдать лабораторную · " + labDescription(f), Command.of(Kind.LAB_SUBMIT, f.name()));
            } else if (ready && !dipDone) {
                pan.text("Лабораторная сдана. Дипломная работа:",
                         "«" + diplomaDescription(f) + "» — не засчитывается в пятилетку.");
                pan.button("Сдать дипломную · " + diplomaDescription(f), Command.of(Kind.DIPLOMA_SUBMIT, f.name()));
            } else if (ready) {
                pan.text("Лабораторная и дипломная сданы.",
                         "Защита дипломного экзамена (" + QUESTIONS + " вопросов, нужно верных: " + PASS_MARK + ").");
                examButton(pan, p, c, Stage.UNI_2, null, SessionKind.REGULAR);
            } else {
                pan.text("Нужны все 12 уроков (4 общих + 8 профильных).");
            }
        } else {
            pan.text("Вы уже учитесь на «" + facultyTitle(c.faculty()) + "».",
                     "Сначала получите диплом там — второе высшее открывается после выпуска.");
        }
        pan.close();
        return pan.build();
    }

    private static Journal.Note groupNote(String title, String shortTitle, Career c, List<Lesson> ls) {
        Journal.Note n = new Journal.Note();
        n.title = title; n.shortTitle = shortTitle;
        int done = countPassed(c, ls);
        n.status = done == 0 ? 0 : done == ls.size() ? 2 : 1;
        for (Lesson l : ls) {
            String mark = c.hasLesson(l.id()) ? "[✓]" : "[ ]";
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
    private static void recordTruancy(ServerPlayer p) {
        long day = new GameClock().day(p.getServer()).value();
        if (SovietWorld.active().profile(p.getUUID()).education().recordTruancy(day)) {
            SovietWorld.active().profile(p.getUUID()).changeRating(-1);
            Chat.say(p, "Три прогула за сутки — замечание: партийный рейтинг −1.", ChatFormatting.GOLD);
        }
    }

    /** Если урок «Труд» не начался, доски возвращаются. */
    private static void returnPlanks(ServerPlayer p, Lesson le) {
        if (!"sch102-2".equals(le.id())) return;
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(Items.OAK_PLANKS, PRACTICE_PLANKS);
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    /** Все профильные уроки факультета сданы (лабораторная открывается после них). */
    static boolean profileLessonsDone(Career c, Faculty f) {
        for (Lesson l : QuestionBank.profileLessons(f)) if (!c.hasLesson(l.id())) return false;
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
            case MINING -> { Wallet.take(p, Items.COAL, LAB_COAL); Wallet.take(p, Items.IRON_ORE, LAB_IRON_ORE); }
            case AGRO -> { Wallet.take(p, Items.WHEAT, LAB_WHEAT); Wallet.take(p, Items.POTATO, LAB_POTATO); }
            default -> { Wallet.take(p, Items.COBBLESTONE, LAB_COBBLE); Wallet.take(p, Items.GLASS, LAB_GLASS); }
        }
    }

    private static boolean hasLabItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Wallet.count(p, Items.COAL) >= LAB_COAL && Wallet.count(p, Items.IRON_ORE) >= LAB_IRON_ORE;
            case AGRO -> Wallet.count(p, Items.WHEAT) >= LAB_WHEAT && Wallet.count(p, Items.POTATO) >= LAB_POTATO;
            default -> Wallet.count(p, Items.COBBLESTONE) >= LAB_COBBLE && Wallet.count(p, Items.GLASS) >= LAB_GLASS;
        };
    }

    private static void takeDiplomaItems(ServerPlayer p, Faculty f) {
        switch (f) {
            case MINING -> Wallet.take(p, Items.IRON_PICKAXE, DIPLOMA_PICKAXES);
            case AGRO -> Wallet.take(p, Items.BREAD, DIPLOMA_BREAD);
            default -> Wallet.take(p, Items.GLASS, DIPLOMA_GLASS);
        }
    }

    private static boolean hasDiplomaItems(ServerPlayer p, Faculty f) {
        return switch (f) {
            case MINING -> Wallet.count(p, Items.IRON_PICKAXE) >= DIPLOMA_PICKAXES;
            case AGRO -> Wallet.count(p, Items.BREAD) >= DIPLOMA_BREAD;
            default -> Wallet.count(p, Items.GLASS) >= DIPLOMA_GLASS;
        };
    }

    /** Лабораторная работа: принимает декан своего этажа, один раз, после профильных уроков. */
    public static void submitLab(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (!NpcRegistry.nearAnyDean(p)) {
            Chat.say(p, "Лабораторную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty() == null || !c.faculty().equals(f.name())) {
            Chat.say(p, "Лабораторную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (c.hasLab(f.name())) {
            Chat.say(p, "Лабораторная уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!profileLessonsDone(c, f)) {
            Chat.say(p, "Лабораторная открывается после восьми профильных уроков.", ChatFormatting.RED);
            return;
        }
        if (!hasLabItems(p, f)) {
            Chat.say(p, "Нужно принести: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeLabItems(p, f);
        c.submitLab(f.name());
        Chat.say(p, "Лабораторная принята. Осталось дипломная работа: " + diplomaDescription(f) + ".", ChatFormatting.GREEN);
    }

    /** Дипломная работа: принимает декан, после всех 12 уроков и лабораторной. */
    public static void submitDiploma(ServerPlayer p, String arg) {
        Faculty f = Faculty.of(arg);
        if (f == null) return;
        Career c = SovietWorld.active().profile(p.getUUID()).career();
        if (!NpcRegistry.nearAnyDean(p)) {
            Chat.say(p, "Дипломную принимает декан в своём деканате (каб. x04).", ChatFormatting.RED);
            return;
        }
        if (c.faculty() == null || !c.faculty().equals(f.name())) {
            Chat.say(p, "Дипломную принимает декан вашего факультета.", ChatFormatting.RED);
            return;
        }
        if (!facultyPassed(c, f)) {
            Chat.say(p, "Сначала все 12 уроков (4 общих + 8 профильных).", ChatFormatting.RED);
            return;
        }
        if (!c.hasLab(f.name())) {
            Chat.say(p, "Сначала лабораторная: " + labDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        if (c.hasDiplomaWork(f.name())) {
            Chat.say(p, "Дипломная работа уже сдана.", ChatFormatting.YELLOW);
            return;
        }
        if (!hasDiplomaItems(p, f)) {
            Chat.say(p, "Нужно принести: " + diplomaDescription(f) + ".", ChatFormatting.RED);
            return;
        }
        takeDiplomaItems(p, f);
        c.submitDiplomaWork(f.name());
        Chat.say(p, "Дипломная работа принята. Осталась защита — у декана.", ChatFormatting.GREEN);
    }
}
