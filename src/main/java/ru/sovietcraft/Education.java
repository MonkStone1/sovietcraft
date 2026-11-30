package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;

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
    /** Поступление в аспирантуру/докторантуру: 100 / 150 / 250 р. */
    public static final int[] POSTGRAD_FEE = { 100, 150, 250 };
    private static final long RETRY_MS = 120_000;
    private static final long SESSION_MS = 600_000;

    private static final int KIND_REGULAR = 0, KIND_POST = 1, KIND_COURSE = 2;

    private static final class Session {
        Stage stage;
        Postgrad post;
        int kind;
        String place = "university";
        final List<String> texts = new ArrayList<>();
        final List<List<String>> options = new ArrayList<>();
        final List<Integer> right = new ArrayList<>();
        int idx, correct;
        long expires;

        String title() {
            if (kind == KIND_POST && post != null) return post.title;
            if (kind == KIND_COURSE) return "Курсы повышения квалификации";
            return stage == null ? "Экзамен" : stage.title;
        }

        String institution() { return place; }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    static void reset() { SESSIONS.clear(); }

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

    /** Конспекты всех этапов (открытые содержат текст). */
    public static List<Journal.Note> notes(ServerPlayer p) {
        Careers.Career c = Careers.get(p);
        List<Journal.Note> list = new ArrayList<>();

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

    // ------------------------------------------------------------------ окна

    public static void open(ServerPlayer p, String institution) {
        Careers.Career c = Careers.get(p);
        if (institution.equals("school")) openSchool(p, c); else openUniversity(p, c);
    }

    private static void openSchool(ServerPlayer p, Careers.Career c) {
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
        if (s != null && s.kind == KIND_COURSE) { sendQuestion(p, s); return; }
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
        if (!Npcs.nearPlace(p, s.institution())) {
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
        Ui.send(p, pan);
    }

    private static void finish(ServerPlayer p, Session s) {
        SESSIONS.remove(p.getUUID());
        Careers.Career c = Careers.get(p);
        int total = s.texts.size();
        boolean pass = s.correct >= (s.kind == KIND_COURSE ? COURSE_QUESTIONS : PASS_MARK);

        Panel pan = new Panel("Результат: " + s.title());
        pan.text("Верных ответов: " + s.correct + " из " + total + ".", "");
        if (pass) {
            c.retryAt = 0;
            if (s.kind == KIND_COURSE) {
                boolean grew = c.rank < Jobs.MAX_RANK;   // рейтинг даётся, только пока есть куда расти
                Jobs.addRank(p, 1, "курсы повышения квалификации");
                Currency.give(p, 10);
                Ledger.add(p, "Курсы сданы", 10);
                if (grew) Party.add(p, 3);
                pan.text("Курсы сданы! Присвоен разряд " + c.rank + ", премия 10 р., рейтинг +3.");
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
        } else {
            c.retryAt = System.currentTimeMillis() + RETRY_MS;
            pan.text("Экзамен не сдан. Перечитайте конспект: пересдача через 2 минуты"
                     + (s.kind == KIND_POST ? " (и новая оплата)." : s.stage == Stage.UNI_2 && extra(c) ? " (и новая оплата " + EXAM_FEE + " р.)." : "."));
        }
        pan.button(pass ? "Дальше" : "К конспекту", s.kind == KIND_COURSE ? "close" : "study", s.institution());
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
}
