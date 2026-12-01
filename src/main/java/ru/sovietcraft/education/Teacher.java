package ru.sovietcraft.education;

import net.minecraft.world.entity.npc.VillagerProfession;

/** Метаданные преподавателя, используемые кабинетом, стройкой и окнами образования. */
public record Teacher(NpcKind kind, String name, String cabinet, String shortName, int floor,
                      VillagerProfession profession) {
    /** Стабильный id преподавателя, общий с банком уроков. */
    public String id() { return kind.teacherId(); }

    /** Minecraft tag для поиска соответствующего NPC в мире. */
    public String tag() { return kind.tag(); }
}
