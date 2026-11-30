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
        return near(p, institution.equals("school") ? SCHOOL : UNIVERSITY);
    }

    /** Место сдачи экзамена: школа, университет или отдел кадров (курсы). */
    public static boolean nearPlace(ServerPlayer p, String place) {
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
        if (!school && !uni && !hr && !shop && !station) return InteractionResult.PASS;
        if (level.isClientSide || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;

        if (school) Education.open(sp, "school");
        else if (uni) Education.open(sp, "university");
        else if (hr) Jobs.openHr(sp);
        else if (shop) Production.open(sp);
        else Transport.open(sp);
        return InteractionResult.SUCCESS;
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
        Villager v = EntityType.VILLAGER.create(level);
        if (v == null) return;
        v.moveTo(x + 0.5, y, z + 0.5, 0f, 0f);
        v.addTag(s.tag());
        v.setVillagerData(v.getVillagerData().setProfession(profession(s.kind())));
        v.setVillagerXp(1);
        v.setCustomName(Component.literal(s.name()).withStyle(ChatFormatting.GOLD));
        v.setCustomNameVisible(true);
        v.setNoAi(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        level.addFreshEntity(v);
    }
}
