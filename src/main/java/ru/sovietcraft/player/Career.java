package ru.sovietcraft.player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Инкапсулированные состояние образования, должности и достижений игрока. */
public class Career {
    private int stage;
    private String name;
    private String faculty;
    private List<String> degrees = new ArrayList<>();
    private String job;
    private long retryAt;
    private int caseNo;
    private List<String> medals = new ArrayList<>();
    private Map<String, Integer> counters = new HashMap<>();
    private int rank = 1;
    private long jobSinceDay = -1;
    private int seniority;
    private int reprimands;
    private long jobBanUntil = -1;
    private int postgrad;
    private int postgradStudy;
    private String brigade;
    private List<String> lessons = new ArrayList<>();
    private Map<String, Integer> attempts = new HashMap<>();
    private List<String> labs = new ArrayList<>();
    private List<String> diplomaWorks = new ArrayList<>();

    /** Создаёт пустую карьеру с начальными значениями. */
    public Career() {
    }

    public int stage() { return stage; }
    public void setStage(int value) { stage = value; }
    public String name() { return name; }
    public void setName(String value) { name = value; }
    public String faculty() { return faculty; }
    public void setFaculty(String value) { faculty = value; }
    public String job() { return job; }
    public void setJob(String value) { job = value; }
    public long retryAt() { return retryAt; }
    public void setRetryAt(long value) { retryAt = value; }
    public int caseNo() { return caseNo; }
    public void setCaseNo(int value) { caseNo = value; }
    public int rank() { return rank; }
    public void setRank(int value) { rank = value; }
    public long jobSinceDay() { return jobSinceDay; }
    public void setJobSinceDay(long value) { jobSinceDay = value; }
    public int seniority() { return seniority; }
    public void setSeniority(int value) { seniority = value; }
    public int reprimands() { return reprimands; }
    public void setReprimands(int value) { reprimands = value; }
    public long jobBanUntil() { return jobBanUntil; }
    public void setJobBanUntil(long value) { jobBanUntil = value; }
    public int postgrad() { return postgrad; }
    public void setPostgrad(int value) { postgrad = value; }
    public int postgradStudy() { return postgradStudy; }
    public void setPostgradStudy(int value) { postgradStudy = value; }
    public String brigade() { return brigade; }
    public void setBrigade(String value) { brigade = value; }

    /** Возвращает снимок полученных дипломов. */
    public List<String> degrees() { return immutableList(degrees); }
    public boolean hasDegree(String id) { return list(degrees).contains(id); }
    public boolean hasDegrees() { return !list(degrees).isEmpty(); }
    public int degreeCount() { return list(degrees).size(); }
    public void addDegree(String id) { if (!list(degrees).contains(id)) list(degrees).add(id); }

    /** Возвращает снимок полученных медалей. */
    public List<String> medals() { return immutableList(medals); }
    public boolean hasMedal(String id) { return list(medals).contains(id); }
    public void awardMedal(String id) { if (!list(medals).contains(id)) list(medals).add(id); }

    /** Возвращает снимок строковых счётчиков до их миграции на enum. */
    public Map<String, Integer> counters() { return immutableMap(counters); }
    public int counter(String id, int fallback) { return map(counters).getOrDefault(id, fallback); }
    public void setCounter(String id, int value) { map(counters).put(id, value); }
    public int incrementCounter(String id) { return map(counters).merge(id, 1, Integer::sum); }

    /** Возвращает снимок пройденных уроков. */
    public List<String> lessons() { return immutableList(lessons); }
    public boolean hasLesson(String id) { return list(lessons).contains(id); }
    public int lessonCount() { return list(lessons).size(); }
    public boolean completeLesson(String id) {
        if (list(lessons).contains(id)) return false;
        list(lessons).add(id);
        return true;
    }

    /** Возвращает снимок количества попыток по урокам. */
    public Map<String, Integer> attempts() { return immutableMap(attempts); }
    public int attemptsFor(String id) { return attemptsFor(id, 0); }
    public int attemptsFor(String id, int fallback) { return map(attempts).getOrDefault(id, fallback); }
    public int recordAttempt(String id) { return map(attempts).merge(id, 1, Integer::sum); }

    /** Возвращает снимок факультетов со сданными лабораторными. */
    public List<String> labs() { return immutableList(labs); }
    public boolean hasLab(String id) { return list(labs).contains(id); }
    public void submitLab(String id) { if (!list(labs).contains(id)) list(labs).add(id); }

    /** Возвращает снимок факультетов со сданными дипломными работами. */
    public List<String> diplomaWorks() { return immutableList(diplomaWorks); }
    public boolean hasDiplomaWork(String id) { return list(diplomaWorks).contains(id); }
    public void submitDiplomaWork(String id) {
        if (!list(diplomaWorks).contains(id)) list(diplomaWorks).add(id);
    }

    /** Подготавливает старые/частично заполненные JSON-данные к работе. */
    public void normalizeAfterLoad() {
        degrees = list(degrees);
        medals = list(medals);
        counters = map(counters);
        lessons = list(lessons);
        attempts = map(attempts);
        labs = list(labs);
        diplomaWorks = list(diplomaWorks);
        if (rank < 1 || rank > 6) rank = 1;
        if (job != null && jobSinceDay < 0) jobSinceDay = 0;
        if (postgrad < 0 || postgrad > 3) postgrad = 0;
        if (postgradStudy < 0 || postgradStudy > 3) postgradStudy = 0;
    }

    /** Возвращает, отсутствовал ли список уроков в старом файле сохранения. */
    public boolean lessonsMissing() { return lessons == null; }

    private static List<String> list(List<String> source) {
        return source == null ? new ArrayList<>() : source;
    }

    private static Map<String, Integer> map(Map<String, Integer> source) {
        return source == null ? new HashMap<>() : source;
    }

    private static List<String> immutableList(List<String> source) {
        return Collections.unmodifiableList(new ArrayList<>(list(source)));
    }

    private static Map<String, Integer> immutableMap(Map<String, Integer> source) {
        return Collections.unmodifiableMap(new HashMap<>(map(source)));
    }
}
