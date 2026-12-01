package ru.sovietcraft.work;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Мировая бригада: состав, руководство и результаты пятилетних планов. */
public final class Brigade {
    // These field names intentionally remain unchanged for the v7/v8 Gson save shape.
    private String name = "";
    private UUID leader;
    private Set<String> members = new LinkedHashSet<>();
    private int rating;
    private int wins;

    /** Конструктор для Gson при чтении прежней формы JSON. */
    public Brigade() { }

    static Brigade create(String name, UUID leader) {
        Brigade brigade = new Brigade();
        brigade.name = name;
        brigade.leader = leader;
        brigade.members.add(leader.toString());
        return brigade;
    }

    /** Название бригады. */
    public String name() { return name; }

    /** UUID бригадира. */
    public UUID leader() { return leader; }

    /** Снимок состава в порядке вступления. */
    public List<String> members() { return List.copyOf(members); }

    /** Количество участников. */
    public int size() { return members.size(); }

    /** Проверяет, состоит ли UUID в бригаде. */
    public boolean containsMember(String id) { return members.contains(id); }

    /** Рейтинг бригады. */
    public int rating() { return rating; }

    /** Число выполненных всеми участниками планов. */
    public int wins() { return wins; }

    void addMember(String id) { members.add(id); }
    void removeMember(String id) { members.remove(id); }
    void setLeader(UUID id) { leader = id; }
    void addRating(int amount) { rating += amount; }
    void setRating(int value) { rating = value; }
    void recordWin(int ratingAward) { wins++; rating += ratingAward; }

    /** Восстанавливает допустимые значения после чтения старого JSON. */
    void normalize() {
        if (name == null) name = "";
        if (members == null) members = new LinkedHashSet<>();
    }
}
