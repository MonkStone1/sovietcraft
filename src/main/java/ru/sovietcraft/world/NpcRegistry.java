package ru.sovietcraft.world;

import ru.sovietcraft.education.NpcKind;
import ru.sovietcraft.education.Teacher;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;

import java.util.List;

/** Immutable registry of education NPCs and their world-query helpers. */
public final class NpcRegistry {
    /** Радиус взаимодействия, сохранённый прежним NPC-фасадом. */
    public static final double RANGE = 8.0;

    private static final List<Teacher> TEACHERS = List.of(
        new Teacher(NpcKind.SCH_101, "Учитель 1-А · М. И. Соколова", "101", "М. И. Соколова", 0, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.SCH_102, "Учитель 1-Б · А. П. Кузнецова", "102", "А. П. Кузнецова", 0, VillagerProfession.CLERIC),
        new Teacher(NpcKind.SCH_103, "Учитель 2-А · И. С. Морозов", "103", "И. С. Морозов", 0, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.SCH_104, "Учитель 2-Б · О. Н. Волкова", "104", "О. Н. Волкова", 0, VillagerProfession.CLERIC),
        new Teacher(NpcKind.SCH_201, "Учитель 3-А · В. П. Крылов", "201", "В. П. Крылов", 1, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.SCH_202, "Учитель 3-Б · Н. А. Белова", "202", "Н. А. Белова", 1, VillagerProfession.CLERIC),
        new Teacher(NpcKind.SCH_203, "Директор · П. С. Громов", "203", "П. С. Громов", 1, VillagerProfession.CARTOGRAPHER),
        new Teacher(NpcKind.UNI_101, "Доцент · общие науки (Горный)", "101", "Общие науки", 0, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.UNI_102, "Профессор геологии", "102", "Геология", 0, VillagerProfession.CLERIC),
        new Teacher(NpcKind.UNI_103, "Профессор горного дела", "103", "Горное дело", 0, VillagerProfession.CLERIC),
        new Teacher(NpcKind.UNI_104, "Декан горного факультета", "104", "Декан · Горный", 0, VillagerProfession.CARTOGRAPHER),
        new Teacher(NpcKind.UNI_201, "Доцент · общие науки (Агро)", "201", "Общие науки", 1, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.UNI_202, "Профессор растениеводства", "202", "Растениеводство", 1, VillagerProfession.CLERIC),
        new Teacher(NpcKind.UNI_203, "Профессор животноводства", "203", "Животноводство и механизация", 1, VillagerProfession.CLERIC),
        new Teacher(NpcKind.UNI_204, "Декан агрономического факультета", "204", "Декан · Агрономический", 1, VillagerProfession.CARTOGRAPHER),
        new Teacher(NpcKind.UNI_301, "Доцент · общие науки (Строй)", "301", "Общие науки", 2, VillagerProfession.LIBRARIAN),
        new Teacher(NpcKind.UNI_302, "Профессор стройматериалов", "302", "Стройматериалы", 2, VillagerProfession.MASON),
        new Teacher(NpcKind.UNI_303, "Профессор конструкций", "303", "Конструкции", 2, VillagerProfession.MASON),
        new Teacher(NpcKind.UNI_304, "Декан строительного факультета", "304", "Декан · Строительный", 2, VillagerProfession.CARTOGRAPHER));

    private NpcRegistry() { }

    /** Returns all education teachers in stable room order. */
    public static List<Teacher> teachers() { return TEACHERS; }

    /** Finds a teacher by the stable lesson/cabinet identifier. */
    public static Teacher teacher(String id) {
        for (Teacher teacher : TEACHERS) if (teacher.id().equals(id)) return teacher;
        return null;
    }

    /** Checks whether an entity carries one of the education NPC tags. */
    public static boolean isEducationTag(Entity entity) {
        for (Teacher teacher : TEACHERS) if (entity.getTags().contains(teacher.tag())) return true;
        return false;
    }

    /** Checks for a nearby villager with the specified tag. */
    public static boolean near(ServerPlayer player, String tag) {
        return !player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(RANGE),
            villager -> villager.getTags().contains(tag)).isEmpty();
    }

    /** Checks whether the player is near the teacher with the specified id. */
    public static boolean nearTeacher(ServerPlayer player, String teacherId) {
        Teacher teacher = teacher(teacherId);
        return teacher != null && near(player, teacher.tag());
    }

    /** Checks whether the player is near any dean. */
    public static boolean nearAnyDean(ServerPlayer player) {
        return nearTeacher(player, "uni104") || nearTeacher(player, "uni204") || nearTeacher(player, "uni304");
    }
}
