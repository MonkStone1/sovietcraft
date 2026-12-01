package ru.sovietcraft.city;


import ru.sovietcraft.persistence.WorldState;


import ru.sovietcraft.Board;
import ru.sovietcraft.Canteen;
import ru.sovietcraft.Farcovshik;
import ru.sovietcraft.HonorRoll;
import ru.sovietcraft.Housing;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.Watchman;
import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.GameClock;
import ru.sovietcraft.core.PlayerAccess;
import ru.sovietcraft.core.SovietWorld;
import ru.sovietcraft.education.Teacher;
import ru.sovietcraft.city.CityGeometry.HouseSite;
import ru.sovietcraft.world.NpcRegistry;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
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

    private static List<BuildStep> buildSteps(ServerLevel ow) {
        List<BuildStep> st = new ArrayList<>();
        CityBuilder builder = new CityBuilder();
        Pen c = new Pen(ow, ox, oy, oz);

        for (int z = CityGeometry.Z0; z <= CityGeometry.Z1; z++) {
            final int zz = z;
            st.add(new BuildStep("выравнивание z=" + zz, () -> builder.terraformRow(c, zz)));
        }
        st.add(new BuildStep("декор площади", () -> builder.decor(c)));

        for (HouseSite pos : CityGeometry.khrushkas()) {
            Pen b = c.at(pos.x, pos.z);
            for (int k = 0; k < CityGeometry.KH_FLOORS; k++) {
                final int kk = k;
                st.add(new BuildStep("хрущёвка " + pos.x + "," + pos.z + " · этаж " + kk, () -> builder.khrushFloor(b, kk)));
            }
            st.add(new BuildStep("крыша хрущёвки " + pos.x + "," + pos.z, () -> builder.khrushRoof(b)));
        }
        for (CityGeometry.Inst in : CityGeometry.institutions()) {
            Pen b = c.at(in.bx, in.bz);
            for (int f = 0; f < in.floors; f++) {
                final int ff = f;
                st.add(new BuildStep(in.label + " · этаж " + ff, () -> builder.instFloor(b, in, ff)));
            }
            st.add(new BuildStep(in.label + " · крыша", () -> builder.instRoof(b, in)));
        }
        st.addAll(buildExtraSteps(ow));
        return st;
    }

    /** Городская жизнь: столовая, радио, ящики, картины, стенды, лавочки. Для новых миров и достройки старых. */
    private static List<BuildStep> buildExtraSteps(ServerLevel ow) {
        List<BuildStep> st = new ArrayList<>();
        CityBuilder builder = new CityBuilder();
        Pen c = new Pen(ow, ox, oy, oz);
        for (HouseSite pos : CityGeometry.khrushkas()) {
            Pen b = c.at(pos.x, pos.z);
            for (int k = 0; k < CityGeometry.KH_FLOORS; k++) {
                final int kk = k;
                st.add(new BuildStep("обстановка хрущёвки " + pos.x + "," + pos.z + " · этаж " + kk, () -> builder.khrushExtras(b, kk)));
            }
        }
        Pen cb = c.at(CityGeometry.CANTEEN.bx, CityGeometry.CANTEEN.bz);
        st.add(new BuildStep("столовая · стены", () -> builder.instFloor(cb, CityGeometry.CANTEEN, 0)));
        st.add(new BuildStep("столовая · крыша", () -> builder.instRoof(cb, CityGeometry.CANTEEN)));
        st.add(new BuildStep("столовая · интерьер", () -> builder.canteenInterior(cb)));
        for (CityGeometry.Inst in : new CityGeometry.Inst[] { CityGeometry.SCHOOL, CityGeometry.UNIVERSITY, CityGeometry.HR, CityGeometry.CANTEEN }) {
            Pen b = c.at(in.bx, in.bz);
            st.add(new BuildStep(in.label + " · обстановка", () -> builder.instExtras(b, in)));
        }
        st.add(new BuildStep("дворовые площадки и озеленение", () -> builder.decorExtras(c)));
        st.add(new BuildStep("службы и стенды", () -> spawnExtras(ow)));
        st.add(new BuildStep("преподаватели и таблички", () -> spawnEducationExtras(ow)));
        return st;
    }

    /** Реформа образования: старые служебники школы/университета сносятся, новые преподаватели и таблички ставятся (идемпотентно). */
    private static void spawnEducationExtras(ServerLevel ow) {
        for (Villager v : ow.getEntities(EntityType.VILLAGER,
                x -> x.getTags().contains(Npcs.SCHOOL) || x.getTags().contains(Npcs.UNIVERSITY) || Npcs.isEducationTag(x))) {
            v.discard();
        }
        for (var e : ow.getEntities(EntityType.TEXT_DISPLAY,
                x -> x.getTags().contains(ROOM_LABEL_TAG) || x.getTags().contains(FLOOR_LABEL_TAG))) {
            e.discard();
        }
        Npcs.spawnEducation(ow);
        spawnEducationLabels(ow);
    }

    /** Таблички: над каждой дверью кабинета и на каждом этаже школы и университета. */
    private static void spawnEducationLabels(ServerLevel ow) {
        for (CityGeometry.Room r : CityGeometry.rooms()) {
            Teacher t = NpcRegistry.teacher(r.teacher);
            if (t == null) continue;
            int zm = r.inst.d / 2;
            int zA = zm / 2, zB = (zm + r.inst.d - 1) / 2;
            int doorZ = r.z1 <= zm ? zA : zB;
            boolean westRoom = r.tx < r.inst.cx();
            int doorX = westRoom ? r.inst.cx() - 5 : r.inst.cx() + 5;
            // надпись висит чуть снаружи от стены (в сторону коридора) и смотрит в проход
            double signX = ox + r.inst.bx + doorX + 0.5 + (westRoom ? 0.35 : -0.35);
            float yaw = westRoom ? 270f : 90f;
            String text;
            if (r.teacher.equals("sch203")) text = "КАБ. 203 · ДИРЕКТОР";
            else if (r.teacher.startsWith("uni") && r.teacher.endsWith("04")) text = "КАБ. " + t.cabinet() + " · ДЕКАНАТ";
            else text = "КАБ. " + t.cabinet() + " · " + roomSign(r.teacher);
            spawnTextDisplay(ow, signX, oy + r.floor * r.inst.h + 3.6, oz + r.inst.bz + doorZ + 0.5,
                text, 0xCC1B1B1B, ROOM_LABEL_TAG, yaw);
        }
        // актовый зал — школа, 2 этаж, юго-восточное крыло, дверь на запад (в коридор)
        spawnTextDisplay(ow, ox + CityGeometry.SCHOOL.bx + 19.5 - 0.35, oy + 5 + 3.6, oz + CityGeometry.SCHOOL.bz + 15.5,
            "КАБ. 204 · АКТОВЫЙ ЗАЛ", 0xCC1B1B1B, ROOM_LABEL_TAG, 90f);
        floorLabel(ow, CityGeometry.SCHOOL, 0, "1 ЭТАЖ · НАЧАЛЬНАЯ\nИ СРЕДНЯЯ ШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityGeometry.SCHOOL, 1, "2 ЭТАЖ · СТАРШАЯ\nШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityGeometry.UNIVERSITY, 0, "1 ЭТАЖ · ГОРНЫЙ ФАКУЛЬТЕТ", 0xCC7A1F1F);
        floorLabel(ow, CityGeometry.UNIVERSITY, 1, "2 ЭТАЖ · АГРОНОМИЧЕСКИЙ ФАКУЛЬТЕТ", 0xCC1F5A1F);
        floorLabel(ow, CityGeometry.UNIVERSITY, 2, "3 ЭТАЖ · СТРОИТЕЛЬНЫЙ ФАКУЛЬТЕТ", 0xCC1F2F5A);
    }

    /** Табличка этажа учреждения (зал, у лестницы). */
    private static void floorLabel(ServerLevel ow, CityGeometry.Inst in, int floor, String text, int bg) {
        spawnTextDisplay(ow, ox + in.bx + in.cx() + 0.5, oy + floor * in.h + 3.6, oz + in.bz + 6.5, text, bg, FLOOR_LABEL_TAG, 0f);
    }

    private static String roomSign(String teacher) {
        return switch (teacher) {
            case "sch101", "sch102" -> "НАЧАЛЬНАЯ ШКОЛА";
            case "sch103", "sch104" -> "СРЕДНЯЯ ШКОЛА";
            case "sch201" -> "ГУМАНИТАРНЫЕ НАУКИ";
            case "sch202" -> "ТОЧНЫЕ НАУКИ";
            case "uni101", "uni201", "uni301" -> "ОБЩЕСТВЕННЫЕ НАУКИ";
            case "uni102" -> "ГЕОЛОГИЯ";
            case "uni103" -> "ГОРНОЕ ДЕЛО";
            case "uni202" -> "РАСТЕНИЕВОДСТВО";
            case "uni203" -> "ЖИВОТНОВОДСТВО";
            case "uni302" -> "СТРОЙМАТЕРИАЛЫ";
            case "uni303" -> "КОНСТРУКЦИИ";
            default -> teacher.toUpperCase();
        };
    }

    private static final String CANTEEN_LABEL_TAG = "sovietcraft_canteen_label";
    private static final String ROOM_LABEL_TAG = "sovietcraft_room_label";
    private static final String FLOOR_LABEL_TAG = "sovietcraft_floor_label";

    private static final String SCHEDULE_LABEL_TAG = "sovietcraft_schedule_stand";

    /** Расписание (кто в каком кабинете) для стенда в вестибюле школы. */
    private static final String SCHEDULE_TEXT = String.join("\n",
        "РАСПИСАНИЕ ЗАНЯТИЙ",
        "— ШКОЛА —",
        "101, 102 · начальные",
        "103, 104 · средние",
        "201, 202 · старшая",
        "203 · дир. · 204 · зал",
        "— УНИВЕРСИТЕТ —",
        "101·201·301 · общие",
        "102 · геология",
        "103 · горное дело",
        "202 · растениеводство",
        "203 · животноводство",
        "302 · стройматериалы",
        "303 · конструкции",
        "Деканаты: 104, 204, 304");

    /** Буфетчица, вывеска столовой, вахтёр и стенд в школе (идемпотентно). */
    private static void spawnExtras(ServerLevel ow) {
        Canteen.spawnAt(ow, w(CityGeometry.CANTEEN.bx + 4, 1, CityGeometry.CANTEEN.bz + 1));
        // вахтёр — у входа в школу, слева от двери (вход не блокирует)
        Watchman.spawnAt(ow, w(CityGeometry.SCHOOL.bx + CityGeometry.SCHOOL.cx() - 2, 1, CityGeometry.SCHOOL.bz + CityGeometry.SCHOOL.d - 2));
        // стенд «Расписание» в вестибюле, справа от двери (смотрит на вход)
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(SCHEDULE_LABEL_TAG))) td.discard();
        spawnTextDisplay(ow, ox + CityGeometry.SCHOOL.bx + CityGeometry.SCHOOL.cx() + 2.5, oy + 3.0,
            oz + CityGeometry.SCHOOL.bz + CityGeometry.SCHOOL.d - 1.6, SCHEDULE_TEXT, 0xCC1E3A24, SCHEDULE_LABEL_TAG, 0f);
        // доска отличников на фасаде школы
        HonorRoll.invalidate();
        HonorRoll.spawnOrUpdate(ow);
        for (ArmorStand a : ow.getEntities(EntityType.ARMOR_STAND, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) a.discard();
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) td.discard();
        // объёмные буквы из блоков на парапете столовой (вместо парящей ArmorStand)
        Pen c = new Pen(ow, ox, oy, oz);
        CityBuilder builder = new CityBuilder();
        // красный бетон на светлом фоне столовой
        builder.instBlockLabel(c, CityGeometry.CANTEEN, Blocks.RED_CONCRETE.defaultBlockState());
        // для совместимости — маленький TextDisplay у входа, если буквы не видно издалека
        spawnTextDisplay(ow, ox + CityGeometry.CANTEEN.bx + CityGeometry.CANTEEN.cx() + 0.5, oy + 4,
            oz + CityGeometry.CANTEEN.bz + CityGeometry.CANTEEN.d + 0.5, CityGeometry.CANTEEN.label, 0xCC8B0000, CANTEEN_LABEL_TAG);
    }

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
            caches().extraSteps = buildExtraSteps(ow);
            extraStep = 0;
            forceChunks(ow, true);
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
            forceChunks(ow, false);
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

    private static void forceChunks(ServerLevel ow, boolean forced) {
        int cx0 = (ox + CityGeometry.X0) >> 4, cx1 = (ox + CityGeometry.X1) >> 4;
        int cz0 = (oz + CityGeometry.Z0) >> 4, cz1 = (oz + CityGeometry.Z1) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++)
                ow.setChunkForced(cx, cz, forced);
    }

    private static void advance(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (caches().steps == null) {
            caches().steps = buildSteps(ow);
            forceChunks(ow, true);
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

    private static boolean isServiceNpc(Villager v) {
        return v.getTags().contains(Npcs.SCHOOL) || v.getTags().contains(Npcs.UNIVERSITY)
            || v.getTags().contains(Npcs.HR) || v.getTags().contains(Npcs.SHOP)
            || v.getTags().contains(Npcs.STATION) || v.getTags().contains(Farcovshik.TAG)
            || Npcs.isEducationTag(v);
    }

    private static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag) {
        spawnTextDisplay(ow, x, y, z, text, bgColor, tag, 0f);
    }

    /** Табличка настенная: зафиксировать текст (без поворота к игроку), yaw — куда смотрит надпись. */
    private static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag,
                                         float yaw) {
        try {
            var disp = EntityType.TEXT_DISPLAY.create(ow);
            if (disp == null) return;
            disp.moveTo(x, y, z, yaw, 0f);
            disp.setText(Component.literal(text).withStyle(ChatFormatting.WHITE));
            disp.setBillboardConstraints(Display.BillboardConstraints.FIXED);
            disp.setBackgroundColor(bgColor);
            disp.setLineWidth(230);
            // тень и «видно сквозь стены» выключены по умолчанию (флаги стиля TextDisplay = 0)
            disp.addTag(tag);
            disp.setInvulnerable(true);
            ow.addFreshEntity(disp);
        } catch (Exception e) {
            // fallback — старый ArmorStand если TextDisplay не доступен
            ArmorStand st = EntityType.ARMOR_STAND.create(ow);
            if (st == null) return;
            st.moveTo(x, y, z, 0f, 0f);
            st.setInvisible(true);
            st.setNoGravity(true);
            st.setInvulnerable(true);
            st.setCustomName(Component.literal(text).withStyle(ChatFormatting.GOLD));
            st.setCustomNameVisible(true);
            st.addTag(tag);
            ow.addFreshEntity(st);
        }
    }

    private static void finish(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        state = DONE;
        caches().steps = null;
        forceChunks(ow, false);

        // убрать прежних служебных жителей и надписи (если город строился на старом мире)
        List<? extends Villager> old = ow.getEntities(EntityType.VILLAGER, City::isServiceNpc);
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
        spawnTextDisplay(ow, ox + CityGeometry.SHOP.bx + CityGeometry.SHOP.cx() + 0.5, oy + 4,
            oz + CityGeometry.SHOP.bz + CityGeometry.SHOP.d + 0.5, CityGeometry.SHOP.label, 0xCC8B0000, LABEL_TAG, 0f);
        // кумачовый транспарант на площади
        builder.plazaBanner(cityPen);
        for (var e : ow.getEntities(EntityType.TEXT_DISPLAY, a -> {
            Component name = a.getCustomName();
            return a.getTags().contains(LABEL_TAG) && name != null && name.getString().contains("ПЛОЩАДЬ");
        })) e.discard();
        spawnTextDisplay(ow, ox + 0.5, oy + 11.5, oz - 9.0, "ПЛОЩАДЬ ТРУДА", 0xCCB22222, LABEL_TAG, 0f);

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
                spawnTextDisplay(ow, ox + entranceX + 1.0, oy + 2.5, oz + entranceZ + 0.2, "Хрущ. " + (b + 1) + " " + txtPillar, 0xAA000000, LABEL_TAG, 180f);
            }
        }

        spawnEducationExtras(ow);   // снести старых учителей/профессора, поставить преподавателей и таблички
        spawnExtras(ow);            // буфетчица, вахтёр, стенд «Расписание», доска отличников (идемпотентно)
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
