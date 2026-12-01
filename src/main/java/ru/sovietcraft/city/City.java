package ru.sovietcraft.city;


import ru.sovietcraft.persistence.WorldState;


import ru.sovietcraft.Board;
import ru.sovietcraft.Farcovshik;
import ru.sovietcraft.Housing;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.world.Transport;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Город, в котором начинается игра: площадь, дороги, школа, университет, отдел кадров, хрущёвки.
 * Строится кодом вокруг мирового спавна по шагам (несколько миллисекунд за тик), прогресс сохраняется.
 */
public final class City {
    private static final Logger LOG = LoggerFactory.getLogger("sovietcraft");

    public static final int NONE = 0, BUILDING = 1, DONE = 2, SKIPPED = 3;
    public static final String LABEL_TAG = "sovietcraft_label";

    private static int state = NONE;
    private static int ox, oy, oz, step;
    /** Кэш шагов стройки в этом мире: раньше жил в статических полях. */
    private static final class Caches {
        private List<BuildStep> steps = null;
        private List<BuildStep> extraSteps = null;
    }

    private static Caches caches() {
        return SovietWorld.active().registry(Caches.class, Caches::new);
    }

    public static int state() { return state; }

    static int ox() { return ox; }
    static int oy() { return oy; }
    static int oz() { return oz; }
    public static boolean isDone() { return state == DONE; }
    public static boolean isLegacy() { return state == SKIPPED; }
    private static BlockPos w(int x, int y, int z) { return new BlockPos(ox + x, oy + y, oz + z); }

    public static BlockPos plazaSpawn() { return w(0, 1, 6); }

    // ----------------------------------------------------------------- запуск

    public static boolean startAt(MinecraftServer server, BlockPos pos) {
        if (state == BUILDING || state == DONE) return false;
        ServerLevel ow = server.overworld();
        ox = pos.getX();
        oz = pos.getZ();
        oy = ow.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ox, oz) - 1;
        state = BUILDING;
        extras = 0;
        step = 0;
        caches().steps = null;
        SovietWorld.active().cityFlats().planApartments(ox, oy, oz);
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "Партия и правительство постановили: строить город! Территория выравнивается, соблюдайте спокойствие.")
            .withStyle(ChatFormatting.RED), false);
        return true;
    }

    public static void tick(MinecraftServer server) {
        switch (state) {
            case NONE -> {
                if (server.getTickCount() >= 40) startAt(server, server.overworld().getSharedSpawnPos());
            }
            case BUILDING -> advance(server);
            case DONE -> {
                if (new GameClock().every(server, 20)) {
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) Housing.assignIfNeeded(p);
                }
                Transport.ensureStation(server);
                Transport.ensureTownReady(server);
                if (extras < EXTRAS_VERSION && server.getTickCount() >= 200) advanceExtras(server);
            }
            default -> { }
        }
    }

    // -------------------------------------------------------------- стройка


    /** Городская жизнь: столовая, радио, ящики, картины, стенды, лавочки. Для новых миров и достройки старых. */

    /** Реформа образования: старые служебники школы/университета сносятся, новые преподаватели и таблички ставятся (идемпотентно). */

    // ------------------------------------------------ достройка существующих миров

    private static final int EXTRAS_VERSION = 6;
    private static int extras = 0;
    private static int extraStep = 0;

    /** Оператор: повторить достройку (радио, ящики, картины, столовая). */
    public static boolean requestUpgrade() {
        if (state != DONE || caches().extraSteps != null) return false;
        extras = 0;
        return true;
    }

    private static void advanceExtras(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (caches().extraSteps == null) {
            caches().extraSteps = CityPlan.extraSteps(ow, ox, oy, oz);
            extraStep = 0;
            CityDecor.forceChunks(ow, true);
            server.getPlayerList().broadcastSystemMessage(Component.literal(
                "Город благоустраивается: столовая, радиоточки, почтовые ящики, лавочки.").withStyle(ChatFormatting.YELLOW), false);
        }
        long t0 = System.nanoTime();
        while (extraStep < caches().extraSteps.size() && System.nanoTime() - t0 < 20_000_000L) {
            try {
                caches().extraSteps.get(extraStep).run();
            } catch (RuntimeException e) {
                LOG.error("SovietCraft: ошибка на шаге достройки {} ({})", extraStep, caches().extraSteps.get(extraStep).name(), e);
            }
            extraStep++;
        }
        if (extraStep >= caches().extraSteps.size()) {
            caches().extraSteps = null;
            CityDecor.forceChunks(ow, false);
            extras = EXTRAS_VERSION;
            Board.init(ow);
            SovietWorld.active().save(server);
        }
    }

    /** Номер первой квартиры секции подъезда для блока ящиков в этой точке (или −1). */
    public static int mailBase(BlockPos p) {
        if (state != DONE && state != BUILDING) return -1;
        int lx = p.getX() - ox, lz = p.getZ() - oz;
        for (int b = 0; b < CityGeometry.khrushkas().size(); b++) {
            int rx = lx - CityGeometry.khrushkas().get(b).x(), rz = lz - CityGeometry.khrushkas().get(b).z();
            if (rx >= 0 && rx < CityGeometry.KH_LEN && rz >= 0 && rz < CityGeometry.KH_DEPTH) {
                int s = Math.min(rx / CityGeometry.KH_PITCH, CityGeometry.KH_SECTIONS - 1);
                return (b * CityGeometry.KH_SECTIONS + s) * 10;
            }
        }
        return -1;
    }

    /** Мировая точка по локальным координатам города. */
    public static BlockPos local(int x, int y, int z) { return w(x, y, z); }

    /** Локальные координаты точки мира относительно города (null, если город не построен и не строится). */
    public static BlockPos toLocal(BlockPos world) {
        if (state != DONE && state != BUILDING) return null;
        return new BlockPos(world.getX() - ox, world.getY() - oy, world.getZ() - oz);
    }


    private static void advance(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (caches().steps == null) {
            caches().steps = CityPlan.steps(ow, ox, oy, oz);
            CityDecor.forceChunks(ow, true);
        }
        long t0 = System.nanoTime();
        while (step < caches().steps.size() && System.nanoTime() - t0 < 20_000_000L) {
            try {
                caches().steps.get(step).run();
            } catch (RuntimeException e) {
                LOG.error("SovietCraft: ошибка на шаге стройки {} ({})", step, caches().steps.get(step).name(), e);
            }
            step++;
        }
        if (new GameClock().every(server, 20)) {
            int pct = step * 100 / Math.max(1, caches().steps.size());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                // на время стройки игроки неуязвимы (чтобы не задохнуться в растущих стенах)
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4, false, false));
                Chat.bar(p, "Идёт строительство города: " + pct + "%");
            }
        }
        if (step >= caches().steps.size()) finish(server);
    }



    private static void finish(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        state = DONE;
        caches().steps = null;
        CityDecor.forceChunks(ow, false);

        // убрать прежних служебных жителей и надписи (если город строился на старом мире)
        List<? extends Villager> old = ow.getEntities(EntityType.VILLAGER, CityDecor::isServiceNpc);
        for (Villager v : old) v.discard();
        List<? extends ArmorStand> oldLabels = ow.getEntities(EntityType.ARMOR_STAND,
            a -> a.getTags().contains(LABEL_TAG));
        for (ArmorStand a : oldLabels) a.discard();

        Npcs.spawnAt(ow, w(0, 1, -19), "hr");
        Npcs.spawnAt(ow, w(CityGeometry.SHOP.bx + CityGeometry.SHOP.cx(), 1, CityGeometry.SHOP.bz + CityGeometry.SHOP.d - 2), "shop");
        Farcovshik.spawnAt(ow, w(31, 1, 22));

        // объёмные буквы из блоков на фасадах (вместо парящих ArmorStand)
        Pen cityPen = new Pen(ow, ox, oy, oz);
        CityBuilder builder = new CityBuilder();
        // школа — красный на светлом песчанике
        builder.instBlockLabel(cityPen, CityGeometry.SCHOOL, Blocks.RED_CONCRETE.defaultBlockState());
        // университет — красный на белом бетоне
        builder.instBlockLabel(cityPen, CityGeometry.UNIVERSITY, Blocks.RED_CONCRETE.defaultBlockState());
        // отдел кадров — белый на красном кирпиче
        builder.instBlockLabel(cityPen, CityGeometry.HR, Blocks.WHITE_CONCRETE.defaultBlockState());
        // цех — красный на сером кирпиче
        builder.instBlockLabel(cityPen, CityGeometry.SHOP, Blocks.RED_CONCRETE.defaultBlockState());
        // столовая уже в spawnExtras, но продублируем на случай прямого finish
        builder.instBlockLabel(cityPen, CityGeometry.CANTEEN, Blocks.RED_CONCRETE.defaultBlockState());
        // На узком цехе объёмное слово не помещается на крыше.
        CityDecor.spawnTextDisplay(ow, ox + CityGeometry.SHOP.bx + CityGeometry.SHOP.cx() + 0.5, oy + 4,
            oz + CityGeometry.SHOP.bz + CityGeometry.SHOP.d + 0.5, CityGeometry.SHOP.label, 0xCC8B0000, LABEL_TAG, 0f);
        // кумачовый транспарант на площади
        builder.plazaBanner(cityPen);
        for (var e : ow.getEntities(EntityType.TEXT_DISPLAY, a -> {
            Component name = a.getCustomName();
            return a.getTags().contains(LABEL_TAG) && name != null && name.getString().contains("ПЛОЩАДЬ");
        })) e.discard();
        CityDecor.spawnTextDisplay(ow, ox + 0.5, oy + 11.5, oz - 9.0, "ПЛОЩАДЬ ТРУДА", 0xCCB22222, LABEL_TAG, 0f);

        Transport.ensureStation(server);
        Transport.ensureTownReady(server);
        // столбы-указатели у подъездов вместо парящих надписей
        for (int b = 0; b < CityGeometry.khrushkas().size(); b++) {
            for (int s = 0; s < CityGeometry.KH_SECTIONS; s++) {
                int entranceX = CityGeometry.khrushkas().get(b).x() + s * CityGeometry.KH_PITCH + 6;
                int entranceZ = CityGeometry.khrushkas().get(b).z() - 3;
                // столб в 2 блоках перед подъездом
                builder.entrancePillar(cityPen, ox + entranceX + 1, oz + entranceZ, b * CityGeometry.KH_SECTIONS + s, Blocks.ANDESITE_WALL.defaultBlockState());
                for (var e : ow.getEntities(EntityType.TEXT_DISPLAY, a -> a.getTags().contains(LABEL_TAG) && a.getX() == ox + entranceX + 1.0 && Math.abs(a.getZ() - (oz + entranceZ)) < 2)) e.discard();
                String txtPillar = "п. " + (s + 1);
                CityDecor.spawnTextDisplay(ow, ox + entranceX + 1.0, oy + 2.5, oz + entranceZ + 0.2, "Хрущ. " + (b + 1) + " " + txtPillar, 0xAA000000, LABEL_TAG, 180f);
            }
        }

        CityDecor.spawnEducationExtras(ow);   // снести старых учителей/профессора, поставить преподавателей и таблички
        CityDecor.spawnExtras(ow);            // буфетчица, вахтёр, стенд «Расписание», доска отличников (идемпотентно)
        extras = EXTRAS_VERSION;   // в новом мире всё это уже построено шагами стройки
        Board.init(ow);

        ow.setDefaultSpawnPos(plazaSpawn(), 0f);
        server.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(3, server);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (PlayerAccess.exempt(p)) {
                BlockPos s = plazaSpawn();
                p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            }
        }
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "Город построен! Жилплощадь распределяется, школа, университет и отдел кадров открыты.")
            .withStyle(ChatFormatting.GREEN), false);
        SovietWorld.active().save(server);
    }

    // ----------------------------------------------------------- сохранение

    public static void save(WorldState d) {
        d.city().state(state);
        d.city().x(ox); d.city().y(oy); d.city().z(oz);
        d.city().step(step);
        d.city().extras(extras);
    }

    public static void load(WorldState d) {
        state = d.city().state();
        ox = d.city().x(); oy = d.city().y(); oz = d.city().z();
        step = d.city().step();
        extras = d.city().extras();
        caches().extraSteps = null;
        caches().steps = null;
        SovietWorld.active().cityFlats().clear();
        if (state == BUILDING || state == DONE) SovietWorld.active().cityFlats().planApartments(ox, oy, oz);
    }
}
