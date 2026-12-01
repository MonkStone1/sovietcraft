package ru.sovietcraft.education;

import java.util.List;

/** Урок реформы: вопросы, конспект, преподаватель и стабильный id для прогресса. */
public record Lesson(String id, String title, String teacher, int number,
                     List<String> note, List<QuestionBank.Q> questions) { }
