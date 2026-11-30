package ru.sovietcraft;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Образование, должность, номер дела, медали и счётчики достижений каждого игрока. */
public final class Careers {
    public static final class Career {
        public int stage = 0;                 // 0..3 — школа, 4 — пройден общий курс университета
        public String name;                   // ник игрока (для доски отличников), обновляется при входе
        public String faculty;                // факультет, на котором учится сейчас (или null)
        public List<String> degrees = new ArrayList<>();   // полученные дипломы
        public String job;
        public long retryAt = 0;
        public int caseNo = 0;                // номер дела (порядок присоединения, с 1)
        public List<String> medals = new ArrayList<>();
        public Map<String, Integer> counters = new HashMap<>();

        // --- карьера (v7, этап 3) ---
        public int rank = 1;                  // разряд 1..6
        public long jobSinceDay = -1;         // сутки, с которых занимает текущую должность
        public int seniority;                 // стаж в текущей должности, сутки
        public int reprimands;                // выговоры (3 — снятие)
        public long jobBanUntil = -1;         // сутки, до которых запрещено занимать должности
        public int postgrad;                  // 0 нет, 1 аспирантура, 2 кандидат, 3 доктор
        public int postgradStudy;             // уровень, который изучает сейчас (0 — не учится)
        public String brigade;                // название бригады или null

        // --- реформа образования: уроки (v8) ---
        public List<String> lessons = new ArrayList<>();   // id пройденных уроков (sch101-1, uni-core-2, …)
        public Map<String, Integer> attempts = new HashMap<>();   // id урока → число попыток
        public List<String> labs = new ArrayList<>();      // факультеты, лабораторная сдана (одноразово)
        public List<String> diplomaWorks = new ArrayList<>();   // факультеты, дипломная работа сдана
    }

    private static final Map<UUID, Career> MAP = new HashMap<>();
    private static int nextCase = 1;

    public static Career get(UUID id) { return MAP.computeIfAbsent(id, k -> new Career()); }
    public static Career get(ServerPlayer p) { return get(p.getUUID()); }

    /** Присваивает номер дела при первом заходе: сколько игроков было до вас, плюс один. */
    public static void ensureCase(ServerPlayer p) {
        Career c = get(p);
        if (c.caseNo == 0) c.caseNo = nextCase++;
        c.name = p.getGameProfile().getName();
    }

    /** Лучшие по числу сданных уроков (для доски отличников и статистики). */
    public static List<Career> topByLessons(int limit) {
        return MAP.values().stream()
            .filter(c -> c != null && c.lessons != null && !c.lessons.isEmpty())
            .sorted(java.util.Comparator.comparingInt((Career c) -> c.lessons.size()).reversed()
                .thenComparingInt(c -> c.caseNo))
            .limit(Math.max(0, limit))
            .toList();
    }

    static void save(Persistence.Data d) {
        d.nextCase = nextCase;
        MAP.forEach((k, v) -> d.careers.put(k.toString(), v));
    }

    static void load(Persistence.Data d) {
        MAP.clear();
        int maxCase = 0;
        for (Map.Entry<String, Career> e : d.careers.entrySet()) {
            Career c = e.getValue() == null ? new Career() : e.getValue();
            if (c.degrees == null) c.degrees = new ArrayList<>();
            boolean freshLessons = c.lessons == null;
            if (c.lessons == null) c.lessons = new ArrayList<>();
            if (c.attempts == null) c.attempts = new HashMap<>();
            if (c.labs == null) c.labs = new ArrayList<>();
            if (c.diplomaWorks == null) c.diplomaWorks = new ArrayList<>();
            if (c.medals == null) c.medals = new ArrayList<>();
            if (c.counters == null) c.counters = new HashMap<>();
            // миграция: разряд и стаж появились в v7 (этап 3)
            if (c.rank < 1 || c.rank > 6) c.rank = 1;
            if (c.job != null && c.jobSinceDay < 0) c.jobSinceDay = 0;
            if (c.postgrad < 0 || c.postgrad > 3) c.postgrad = 0;
            if (c.postgradStudy < 0 || c.postgradStudy > 3) c.postgradStudy = 0;
            // миграция: раньше диплом хранился как stage = 5
            if (c.stage >= 5) {
                c.stage = 4;
                if (c.faculty != null && !c.degrees.contains(c.faculty)) c.degrees.add(c.faculty);
                c.faculty = null;
            }
            // миграция v7 → v8: старые этапы и дипломы засчитываем как пройденные уроки
            if (freshLessons) {
                List<String> migrated = new ArrayList<>();
                for (int st = 1; st <= Math.min(c.stage, 3); st++)
                    migrated.addAll(Exams.idsOf(Exams.schoolStageLessons(st)));
                if (c.stage >= 4) migrated.addAll(Exams.idsOf(Exams.coreLessons()));
                for (String deg : c.degrees) {
                    Education.Faculty f = Education.Faculty.of(deg);
                    if (f != null) migrated.addAll(Exams.idsOf(Exams.facultyLessons(f)));
                }
                for (String id : migrated) if (!c.lessons.contains(id)) c.lessons.add(id);
            }
            maxCase = Math.max(maxCase, c.caseNo);
            MAP.put(UUID.fromString(e.getKey()), c);
        }
        nextCase = Math.max(Math.max(1, d.nextCase), maxCase + 1);
    }
}
