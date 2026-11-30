package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Учитель, профессор и начальник отдела кадров: особые неубиваемые жители у спавна. Клик открывает окно. */
public final class Npcs {
    public static final String SCHOOL = "sovietcraft_school";
    public static final String UNIVERSITY = "sovietcraft_university";
    public static final String HR = "sovietcraft_hr";
    public static final String SHOP = "sovietcraft_shop";
    public static final String STATION = "sovietcraft_station";
    public static final String TOWN_STATION = "sovietcraft_station_town";
    public static final double RANGE = 8.0;

    public static final String EDU_TAG = "sovietcraft_edu_";

    /** Преподаватель реформы: id, тег, имя на табличке, кабинет, короткое имя, этаж (0-based), профессия. */
    public record Teacher(String id, String tag, String name, String cabinet, String shortName, int floor,
                          VillagerProfession profession) { }

    /** Все 19 преподавателей реформы (7 школьных + 12 университетских). */
    public static final List<Teacher> TEACHERS = List.of(
        new Teacher("sch101", EDU_TAG + "sch101", "Учитель 1-А · М. И. Соколова", "101", "М. И. Соколова", 0, VillagerProfession.LIBRARIAN),
        new Teacher("sch102", EDU_TAG + "sch102", "Учитель 1-Б · А. П. Кузнецова", "102", "А. П. Кузнецова", 0, VillagerProfession.CLERIC),
        new Teacher("sch103", EDU_TAG + "sch103", "Учитель 2-А · И. С. Морозов", "103", "И. С. Морозов", 0, VillagerProfession.LIBRARIAN),
        new Teacher("sch104", EDU_TAG + "sch104", "Учитель 2-Б · О. Н. Волкова", "104", "О. Н. Волкова", 0, VillagerProfession.CLERIC),
        new Teacher("sch201", EDU_TAG + "sch201", "Учитель 3-А · В. П. Крылов", "201", "В. П. Крылов", 1, VillagerProfession.LIBRARIAN),
        new Teacher("sch202", EDU_TAG + "sch202", "Учитель 3-Б · Н. А. Белова", "202", "Н. А. Белова", 1, VillagerProfession.CLERIC),
        new Teacher("sch203", EDU_TAG + "sch203", "Директор · П. С. Громов", "203", "П. С. Громов", 1, VillagerProfession.CARTOGRAPHER),
        new Teacher("uni101", EDU_TAG + "uni101", "Доцент · общие науки (Горный)", "101", "Общие науки", 0, VillagerProfession.LIBRARIAN),
        new Teacher("uni102", EDU_TAG + "uni102", "Профессор геологии", "102", "Геология", 0, VillagerProfession.CLERIC),
        new Teacher("uni103", EDU_TAG + "uni103", "Профессор горного дела", "103", "Горное дело", 0, VillagerProfession.CLERIC),
        new Teacher("uni104", EDU_TAG + "uni104", "Декан горного факультета", "104", "Декан · Горный", 0, VillagerProfession.CARTOGRAPHER),
        new Teacher("uni201", EDU_TAG + "uni201", "Доцент · общие науки (Агро)", "201", "Общие науки", 1, VillagerProfession.LIBRARIAN),
        new Teacher("uni202", EDU_TAG + "uni202", "Профессор растениеводства", "202", "Растениеводство", 1, VillagerProfession.CLERIC),
        new Teacher("uni203", EDU_TAG + "uni203", "Профессор животноводства", "203", "Животноводство и механизация", 1, VillagerProfession.CLERIC),
        new Teacher("uni204", EDU_TAG + "uni204", "Декан агрономического факультета", "204", "Декан · Агрономический", 1, VillagerProfession.CARTOGRAPHER),
        new Teacher("uni301", EDU_TAG + "uni301", "Доцент · общие науки (Строй)", "301", "Общие науки", 2, VillagerProfession.LIBRARIAN),
        new Teacher("uni302", EDU_TAG + "uni302", "Профессор стройматериалов", "302", "Стройматериалы", 2, VillagerProfession.MASON),
        new Teacher("uni303", EDU_TAG + "uni303", "Профессор конструкций", "303", "Конструкции", 2, VillagerProfession.MASON),
        new Teacher("uni304", EDU_TAG + "uni304", "Декан строительного факультета", "304", "Декан · Строительный", 2, VillagerProfession.CARTOGRAPHER));

    /** Преподаватель по id (null, если нет). */
    public static Teacher teacher(String id) {
        for (Teacher t : TEACHERS) if (t.id().equals(id)) return t;
        return null;
    }

    /** Есть ли у жителя тег преподавателя реформы. */
    public static boolean isEducationTag(net.minecraft.world.entity.Entity v) {
        for (Teacher t : TEACHERS) if (v.getTags().contains(t.tag())) return true;
        return false;
    }

    /** Игрок рядом с конкретным преподавателем. */
    public static boolean nearTeacher(ServerPlayer p, String teacherId) {
        Teacher t = teacher(teacherId);
        return t != null && near(p, t.tag());
    }

    /** Игрок рядом с любым деканом. */
    public static boolean nearAnyDean(ServerPlayer p) {
        for (String d : List.of("uni104", "uni204", "uni304")) if (nearTeacher(p, d)) return true;
        return false;
    }

    /** Декан факультета игрока (null, если факультет не выбран). */
    public static String deanFor(String faculty) {
        return switch (faculty == null ? "" : faculty) {
            case "MINING" -> "uni104";
            case "AGRO" -> "uni204";
            case "BUILD" -> "uni304";
            default -> null;
        };
    }

    private record Spec(String kind, String tag, String name, int dx, int dz) { }

    private static final List<Spec> SPECS = List.of(
        new Spec("school", SCHOOL, "Школа №1 — Учитель", -10, 8),
        new Spec("university", UNIVERSITY, "Университет — Профессор", -10, -8),
        new Spec("hr", HR, "Отдел кадров", 0, 14),
        new Spec("shop", SHOP, "Цех — Приёмщик", 6, 6),
        new Spec("station", STATION, "Вокзал — Касса", 0, 0),
        new Spec("town_station", TOWN_STATION, "Вокзал — Касса (Другой город)", 0, 0));

    private static boolean spawnChecked = false;

    static void reset() { spawnChecked = false; }

    public static boolean near(ServerPlayer p, String tag) {
        return !p.level().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(RANGE),
            v -> v.getTags().contains(tag)).isEmpty();
    }

    public static boolean nearStation(ServerPlayer p) {
        return !p.level().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(RANGE),
            v -> v.getTags().contains(STATION) || v.getTags().contains(TOWN_STATION)).isEmpty();
    }

    public static boolean nearInstitution(ServerPlayer p, String institution) {
        if (!City.isLegacy()) {
            String prefix = institution.equals("school") ? "sch" : "uni";
            for (Teacher t : TEACHERS) if (t.id().startsWith(prefix) && near(p, t.tag())) return true;
            return false;
        }
        return near(p, institution.equals("school") ? SCHOOL : UNIVERSITY);
    }

    /** Место сдачи экзамена: школа, университет или отдел кадров (курсы). */
    public static boolean nearPlace(ServerPlayer p, String place) {
        if (!City.isLegacy()) {
            if (place.equals("hr")) return near(p, HR);
            String prefix = place.equals("school") ? "sch" : "uni";
            for (Teacher t : TEACHERS) if (t.id().startsWith(prefix) && near(p, t.tag())) return true;
            return false;
        }
        return switch (place) {
            case "school" -> near(p, SCHOOL);
            case "hr" -> near(p, HR);
            default -> near(p, UNIVERSITY);
        };
    }

    public static InteractionResult onUseEntity(Player player, Level level, InteractionHand hand,
                                                Entity entity, @Nullable EntityHitResult hit) {
        boolean school = entity.getTags().contains(SCHOOL);
        boolean uni = entity.getTags().contains(UNIVERSITY);
        boolean hr = entity.getTags().contains(HR);
        boolean shop = entity.getTags().contains(SHOP);
        boolean station = entity.getTags().contains(STATION) || entity.getTags().contains(TOWN_STATION);
        String teacherId = null;
        for (Teacher t : TEACHERS) if (entity.getTags().contains(t.tag())) { teacherId = t.id(); break; }
        if (!school && !uni && !hr && !shop && !station && teacherId == null) return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;

        if (teacherId != null) Education.openTeacher(sp, teacherId);
        else if (school) Education.open(sp, "school");
        else if (uni) Education.open(sp, "university");
        else if (hr) Jobs.openHr(sp);
        else if (shop) {
            // присесть + клик по приёмщику с предметом — сдать сырьё государству; пустой рукой — про талоны
            if (sp.isShiftKeyDown()) Currency.shopInteraction(sp);
            else Production.open(sp);
        }
        else Transport.open(sp);
        return InteractionResult.SUCCESS;
    }

    /** Поставить преподавателей реформы по их кабинетам (дубли сносят вызывающие). */
    public static void spawnEducation(ServerLevel level) {
        for (Teacher t : TEACHERS) {
            BlockPos local = CityBuild.teacherSpotLocal(t.id());
            if (local == null) continue;
            BlockPos w = City.local(local.getX(), local.getY(), local.getZ());
            create(level, w.getX(), w.getY(), w.getZ(), t.tag(), t.name(), t.profession());
        }
    }

    /** При первом запуске мира расставляем NPC вокруг спавна (если их ещё нет). */
    public static void tick(MinecraftServer server) {
        if (spawnChecked || !City.isLegacy() || server.getTickCount() < 200) return;
        spawnChecked = true;
        ServerLevel ow = server.overworld();
        BlockPos spawn = ow.getSharedSpawnPos();
        for (Spec s : SPECS) {
            boolean exists = !ow.getEntities(EntityType.VILLAGER, v -> v.getTags().contains(s.tag())).isEmpty();
            if (!exists) spawn(ow, spawn.offset(s.dx(), 0, s.dz()), s);
        }
    }

    public static boolean spawnHere(ServerPlayer p, String kind) {
        for (Spec s : SPECS) {
            if (s.kind().equals(kind)) {
                spawn(p.serverLevel(), p.blockPosition().offset(2, 0, 0), s);
                return true;
            }
        }
        return false;
    }

    private static VillagerProfession profession(String kind) {
        return switch (kind) {
            case "school" -> VillagerProfession.LIBRARIAN;
            case "university" -> VillagerProfession.CLERIC;
            case "shop" -> VillagerProfession.MASON;
            case "station", "town_station" -> VillagerProfession.CARTOGRAPHER;
            default -> VillagerProfession.CARTOGRAPHER;
        };
    }

    private static void spawn(ServerLevel level, BlockPos near, Spec s) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near.getX(), near.getZ());
        create(level, near.getX(), y, near.getZ(), s);
    }

    /** Поставить служебного жителя точно в указанный блок (используется при постройке города). */
    public static void spawnAt(ServerLevel level, BlockPos pos, String kind) {
        for (Spec s : SPECS) {
            if (s.kind().equals(kind)) { create(level, pos.getX(), pos.getY(), pos.getZ(), s); return; }
        }
    }

    private static void create(ServerLevel level, int x, int y, int z, Spec s) {
        create(level, x, y, z, s.tag(), s.name(), profession(s.kind()));
    }

    private static void create(ServerLevel level, int x, int y, int z, String tag, String name, VillagerProfession prof) {
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return;
        v.moveTo(x + 0.5, y, z + 0.5, 0f, 0f);
        v.addTag(tag);
        v.setVillagerData(v.getVillagerData().setProfession(prof));
        v.setVillagerXp(1);
        v.setCustomName(Component.literal(name).withStyle(ChatFormatting.GOLD));
        v.setCustomNameVisible(true);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        level.addFreshEntity(v);
    }
}
