package ru.sovietcraft.core.events;

import ru.sovietcraft.core.Day;

/** Событие наступления новых игровых суток. */
public record DayStarted(Day day) {
}
