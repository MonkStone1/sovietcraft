package ru.sovietcraft.ui;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;

/** Снимок «Личного дела» игрока: собирается на сервере, рисуется клиентским JournalScreen. */
public final class Journal {
    public static final class Medal {
        public String id, title, desc;
        public boolean earned;
        public int progress, goal;
    }

    /** Конспект зачётки: status 0 — закрыт, 1 — изучается, 2 — зачёт стоит. */
    public static final class Note {
        public String title, shortTitle;
        public int status;
        public List<String> lines = new ArrayList<>();
    }

    /** Строка доски почёта. */
    public static final class Honor {
        public int place;
        public String name = "";
        public int rating;
        public String rank = "";
    }

    public static final class Entry {
        public int day, amount;
        public String text;
    }

    private static final Gson GSON = new Gson();

    public int caseNo;
    public String name = "";
    public int rubles, talons, rating;
    public int talonsGoods, talonsTransport;
    public int grade = 1, seniority;
    public String brigade = "", postgrad = "";
    public String rank = "";

    public int planNo, planProgress, planTarget;
    public String planTitle = "", planDays = "", subbotnik = "";

    public List<String> education = new ArrayList<>();
    public List<String> job = new ArrayList<>();
    public List<String> housing = new ArrayList<>();
    public List<String> transport = new ArrayList<>();
    public String campaign = "";
    public List<Honor> honor = new ArrayList<>();

    public List<Medal> medals = new ArrayList<>();
    public List<Note> notes = new ArrayList<>();
    public List<Entry> log = new ArrayList<>();

    public String toJson() { return GSON.toJson(this); }
    public static Journal fromJson(String json) { return GSON.fromJson(json, Journal.class); }
}
