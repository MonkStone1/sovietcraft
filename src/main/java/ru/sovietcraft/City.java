package ru.sovietcraft;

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

    /** Квартира в хрущёвке: область, кровать, точка «дома». Вместимость = число кроватей. */
    public record Apartment(int index, String label, BlockPos min, BlockPos max, BlockPos bed, BlockPos spawn) {
        public int capacity() { return 2; }
        public boolean contains(BlockPos p) {
            return p.getX() >= min.getX() && p.getX() <= max.getX()
                && p.getY() >= min.getY() && p.getY() <= max.getY()
                && p.getZ() >= min.getZ() && p.getZ() <= max.getZ();
        }
    }

    private static int state = NONE;
    private static int ox, oy, oz, step;
    private static List<Runnable> steps = null;
    private static List<Apartment> apartments = List.of();

    public static int state() { return state; }
    public static boolean isDone() { return state == DONE; }
    public static boolean isLegacy() { return state == SKIPPED; }
    public static List<Apartment> apartments() { return apartments; }

    public static Apartment apartmentAt(BlockPos p) {
        for (Apartment a : apartments) if (a.contains(p)) return a;
        return null;
    }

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
        steps = null;
        planApartments();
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
                if (server.getTickCount() % 20 == 0) {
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

    private static List<Runnable> buildSteps(ServerLevel ow) {
        List<Runnable> st = new ArrayList<>();
        Pen c = new Pen(ow, ox, oy, oz);

        for (int z = CityBuild.Z0; z <= CityBuild.Z1; z++) {
            final int zz = z;
            st.add(() -> CityBuild.terraformRow(c, zz));
        }
        st.add(() -> CityBuild.decor(c));

        for (int[] pos : CityBuild.KHRUSH) {
            Pen b = c.at(pos[0], pos[1]);
            for (int k = 0; k < CityBuild.KH_FLOORS; k++) {
                final int kk = k;
                st.add(() -> CityBuild.khrushFloor(b, kk));
            }
            st.add(() -> CityBuild.khrushRoof(b));
        }
        for (CityBuild.Inst in : CityBuild.INSTITUTIONS) {
            Pen b = c.at(in.bx, in.bz);
            for (int f = 0; f < in.floors; f++) {
                final int ff = f;
                st.add(() -> CityBuild.instFloor(b, in, ff));
            }
            st.add(() -> CityBuild.instRoof(b, in));
        }
        st.addAll(buildExtraSteps(ow));
        return st;
    }

    /** Городская жизнь: столовая, радио, ящики, картины, стенды, лавочки. Для новых миров и достройки старых. */
    private static List<Runnable> buildExtraSteps(ServerLevel ow) {
        List<Runnable> st = new ArrayList<>();
        Pen c = new Pen(ow, ox, oy, oz);
        for (int[] pos : CityBuild.KHRUSH) {
            Pen b = c.at(pos[0], pos[1]);
            for (int k = 0; k < CityBuild.KH_FLOORS; k++) {
                final int kk = k;
                st.add(() -> CityBuild.khrushExtras(b, kk));
            }
        }
        Pen cb = c.at(CityBuild.CANTEEN.bx, CityBuild.CANTEEN.bz);
        st.add(() -> CityBuild.instFloor(cb, CityBuild.CANTEEN, 0));
        st.add(() -> CityBuild.instRoof(cb, CityBuild.CANTEEN));
        st.add(() -> CityBuild.canteenInterior(cb));
        for (CityBuild.Inst in : new CityBuild.Inst[] { CityBuild.SCHOOL, CityBuild.UNIVERSITY, CityBuild.HR, CityBuild.CANTEEN }) {
            Pen b = c.at(in.bx, in.bz);
            st.add(() -> CityBuild.instExtras(b, in));
        }
        st.add(() -> CityBuild.decorExtras(c));
        st.add(() -> spawnExtras(ow));
        st.add(() -> spawnEducationExtras(ow));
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
        for (CityBuild.Room r : CityBuild.ROOMS) {
            Npcs.Teacher t = Npcs.teacher(r.teacher);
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
                text, 0xCC1B1B1B, ROOM_LABEL_TAG, yaw, 0.85f);
        }
        // актовый зал — школа, 2 этаж, юго-восточное крыло, дверь на запад (в коридор)
        spawnTextDisplay(ow, ox + CityBuild.SCHOOL.bx + 19.5 - 0.35, oy + 5 + 3.6, oz + CityBuild.SCHOOL.bz + 15.5,
            "КАБ. 204 · АКТОВЫЙ ЗАЛ", 0xCC1B1B1B, ROOM_LABEL_TAG, 90f, 0.85f);
        floorLabel(ow, CityBuild.SCHOOL, 0, "1 ЭТАЖ · НАЧАЛЬНАЯ\nИ СРЕДНЯЯ ШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityBuild.SCHOOL, 1, "2 ЭТАЖ · СТАРШАЯ\nШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityBuild.UNIVERSITY, 0, "1 ЭТАЖ · ГОРНЫЙ ФАКУЛЬТЕТ", 0xCC7A1F1F);
        floorLabel(ow, CityBuild.UNIVERSITY, 1, "2 ЭТАЖ · АГРОНОМИЧЕСКИЙ ФАКУЛЬТЕТ", 0xCC1F5A1F);
        floorLabel(ow, CityBuild.UNIVERSITY, 2, "3 ЭТАЖ · СТРОИТЕЛЬНЫЙ ФАКУЛЬТЕТ", 0xCC1F2F5A);
    }

    /** Табличка этажа учреждения (зал, у лестницы). */
    private static void floorLabel(ServerLevel ow, CityBuild.Inst in, int floor, String text, int bg) {
        spawnTextDisplay(ow, ox + in.bx + in.cx() + 0.5, oy + floor * in.h + 3.6, oz + in.bz + 6.5, text, bg, FLOOR_LABEL_TAG, 0f, 0.8f);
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
        Canteen.spawnAt(ow, w(CityBuild.CANTEEN.bx + 4, 1, CityBuild.CANTEEN.bz + 1));
        // вахтёр — у входа в школу, слева от двери (вход не блокирует)
        Watchman.spawnAt(ow, w(CityBuild.SCHOOL.bx + CityBuild.SCHOOL.cx() - 2, 1, CityBuild.SCHOOL.bz + CityBuild.SCHOOL.d - 2));
        // стенд «Расписание» в вестибюле, справа от двери (смотрит на вход)
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(SCHEDULE_LABEL_TAG))) td.discard();
        spawnTextDisplay(ow, ox + CityBuild.SCHOOL.bx + CityBuild.SCHOOL.cx() + 2.5, oy + 3.0,
            oz + CityBuild.SCHOOL.bz + CityBuild.SCHOOL.d - 1.6, SCHEDULE_TEXT, 0xCC1E3A24, SCHEDULE_LABEL_TAG, 0f, 0.75f);
        // доска отличников на фасаде школы
        HonorRoll.invalidate();
        HonorRoll.spawnOrUpdate(ow);
        for (ArmorStand a : ow.getEntities(EntityType.ARMOR_STAND, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) a.discard();
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) td.discard();
        // объёмные буквы из блоков на парапете столовой (вместо парящей ArmorStand)
        Pen c = new Pen(ow, ox, oy, oz);
        // красный бетон на светлом фоне столовой
        CityBuild.instBlockLabel(c, CityBuild.CANTEEN, Blocks.RED_CONCRETE.defaultBlockState());
        // для совместимости — маленький TextDisplay у входа, если буквы не видно издалека
        spawnTextDisplay(ow, ox + CityBuild.CANTEEN.bx + CityBuild.CANTEEN.cx() + 0.5, oy + 4,
            oz + CityBuild.CANTEEN.bz + CityBuild.CANTEEN.d + 0.5, CityBuild.CANTEEN.label, 0xCC8B0000, CANTEEN_LABEL_TAG);
    }

    // ------------------------------------------------ достройка существующих миров

    private static final int EXTRAS_VERSION = 6;
    private static int extras = 0;
    private static List<Runnable> extraSteps = null;
    private static int extraStep = 0;

    /** Оператор: повторить достройку (радио, ящики, картины, столовая). */
    public static boolean requestUpgrade() {
        if (state != DONE || extraSteps != null) return false;
        extras = 0;
        return true;
    }

    private static void advanceExtras(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (extraSteps == null) {
            extraSteps = buildExtraSteps(ow);
            extraStep = 0;
            forceChunks(ow, true);
            server.getPlayerList().broadcastSystemMessage(Component.literal(
                "Город благоустраивается: столовая, радиоточки, почтовые ящики, лавочки.").withStyle(ChatFormatting.YELLOW), false);
        }
        long t0 = System.nanoTime();
        while (extraStep < extraSteps.size() && System.nanoTime() - t0 < 20_000_000L) {
            try {
                extraSteps.get(extraStep).run();
            } catch (RuntimeException e) {
                LOG.error("SovietCraft: ошибка на шаге достройки {}", extraStep, e);
            }
            extraStep++;
        }
        if (extraStep >= extraSteps.size()) {
            extraSteps = null;
            forceChunks(ow, false);
            extras = EXTRAS_VERSION;
            Board.init(ow);
            Persistence.save(server);
        }
    }

    /** Номер первой квартиры секции подъезда для блока ящиков в этой точке (или −1). */
    public static int mailBase(BlockPos p) {
        if (state != DONE && state != BUILDING) return -1;
        int lx = p.getX() - ox, lz = p.getZ() - oz;
        for (int b = 0; b < CityBuild.KHRUSH.length; b++) {
            int rx = lx - CityBuild.KHRUSH[b][0], rz = lz - CityBuild.KHRUSH[b][1];
            if (rx >= 0 && rx < CityBuild.KH_LEN && rz >= 0 && rz < CityBuild.KH_DEPTH) {
                int s = Math.min(rx / CityBuild.KH_PITCH, CityBuild.KH_SECTIONS - 1);
                return (b * CityBuild.KH_SECTIONS + s) * 10;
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
        int cx0 = (ox + CityBuild.X0) >> 4, cx1 = (ox + CityBuild.X1) >> 4;
        int cz0 = (oz + CityBuild.Z0) >> 4, cz1 = (oz + CityBuild.Z1) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++)
                ow.setChunkForced(cx, cz, forced);
    }

    private static void advance(MinecraftServer server) {
        ServerLevel ow = server.overworld();
        if (steps == null) {
            steps = buildSteps(ow);
            forceChunks(ow, true);
        }
        long t0 = System.nanoTime();
        while (step < steps.size() && System.nanoTime() - t0 < 20_000_000L) {
            try {
                steps.get(step).run();
            } catch (RuntimeException e) {
                LOG.error("SovietCraft: ошибка на шаге стройки {}", step, e);
            }
            step++;
        }
        if (server.getTickCount() % 20 == 0) {
            int pct = step * 100 / Math.max(1, steps.size());
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                // на время стройки игроки неуязвимы (чтобы не задохнуться в растущих стенах)
                p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 4, false, false));
                Party.bar(p, "Идёт строительство города: " + pct + "%");
            }
        }
        if (step >= steps.size()) finish(server);
    }

    private static boolean isServiceNpc(Villager v) {
        return v.getTags().contains(Npcs.SCHOOL) || v.getTags().contains(Npcs.UNIVERSITY)
            || v.getTags().contains(Npcs.HR) || v.getTags().contains(Npcs.SHOP)
            || v.getTags().contains(Npcs.STATION) || v.getTags().contains(Farcovshik.TAG)
            || Npcs.isEducationTag(v);
    }

    private static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag) {
        spawnTextDisplay(ow, x, y, z, text, bgColor, tag, 0f, 1.0f);
    }

    /** Табличка настенная: зафиксировать текст (без поворота к игроку), yaw — куда смотрит надпись. */
    private static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag,
                                         float yaw, float scale) {
        try {
            var disp = EntityType.TEXT_DISPLAY.create(ow);
            if (disp == null) return;
            disp.moveTo(x, y, z, yaw, 0f);
            disp.setText(Component.literal(text).withStyle(ChatFormatting.WHITE));
            disp.setBillboardConstraints(Display.BillboardConstraints.FIXED);
            if (scale != 1.0f) disp.setScale(new org.joml.Vector3f(scale, scale, scale));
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
        steps = null;
        forceChunks(ow, false);

        // убрать прежних служебных жителей и надписи (если город строился на старом мире)
        List<? extends Villager> old = ow.getEntities(EntityType.VILLAGER, City::isServiceNpc);
        for (Villager v : old) v.discard();
        List<? extends ArmorStand> oldLabels = ow.getEntities(EntityType.ARMOR_STAND,
            a -> a.getTags().contains(LABEL_TAG));
        for (ArmorStand a : oldLabels) a.discard();

        Npcs.spawnAt(ow, w(0, 1, -19), "hr");
        Npcs.spawnAt(ow, w(CityBuild.SHOP.bx + CityBuild.SHOP.cx(), 1, CityBuild.SHOP.bz + CityBuild.SHOP.d - 2), "shop");
        Farcovshik.spawnAt(ow, w(31, 1, 22));

        // объёмные буквы из блоков на фасадах (вместо парящих ArmorStand)
        Pen cityPen = new Pen(ow, ox, oy, oz);
        // школа — красный на светлом песчанике
        CityBuild.instBlockLabel(cityPen, CityBuild.SCHOOL, Blocks.RED_CONCRETE.defaultBlockState());
        // университет — красный на белом бетоне
        CityBuild.instBlockLabel(cityPen, CityBuild.UNIVERSITY, Blocks.RED_CONCRETE.defaultBlockState());
        // отдел кадров — белый на красном кирпиче
        CityBuild.instBlockLabel(cityPen, CityBuild.HR, Blocks.WHITE_CONCRETE.defaultBlockState());
        // цех — красный на сером кирпиче
        CityBuild.instBlockLabel(cityPen, CityBuild.SHOP, Blocks.RED_CONCRETE.defaultBlockState());
        // столовая уже в spawnExtras, но продублируем на случай прямого finish
        CityBuild.instBlockLabel(cityPen, CityBuild.CANTEEN, Blocks.RED_CONCRETE.defaultBlockState());
        // На узком цехе объёмное слово не помещается на крыше.
        spawnTextDisplay(ow, ox + CityBuild.SHOP.bx + CityBuild.SHOP.cx() + 0.5, oy + 4,
            oz + CityBuild.SHOP.bz + CityBuild.SHOP.d + 0.5, CityBuild.SHOP.label, 0xCC8B0000, LABEL_TAG, 0f, 1.0f);
        // кумачовый транспарант на площади
        CityBuild.plazaBanner(cityPen);
        for (var e : ow.getEntities(EntityType.TEXT_DISPLAY, a -> {
            Component name = a.getCustomName();
            return a.getTags().contains(LABEL_TAG) && name != null && name.getString().contains("ПЛОЩАДЬ");
        })) e.discard();
        spawnTextDisplay(ow, ox + 0.5, oy + 11.5, oz - 9.0, "ПЛОЩАДЬ ТРУДА", 0xCCB22222, LABEL_TAG, 0f, 1.2f);

        Transport.ensureStation(server);
        Transport.ensureTownReady(server);
        // столбы-указатели у подъездов вместо парящих надписей
        for (int b = 0; b < CityBuild.KHRUSH.length; b++) {
            for (int s = 0; s < CityBuild.KH_SECTIONS; s++) {
                int entranceX = CityBuild.KHRUSH[b][0] + s * CityBuild.KH_PITCH + 6;
                int entranceZ = CityBuild.KHRUSH[b][1] - 3;
                // столб в 2 блоках перед подъездом
                CityBuild.entrancePillar(cityPen, ox + entranceX + 1, oz + entranceZ, b * CityBuild.KH_SECTIONS + s, Blocks.ANDESITE_WALL.defaultBlockState());
                for (var e : ow.getEntities(EntityType.TEXT_DISPLAY, a -> a.getTags().contains(LABEL_TAG) && a.getX() == ox + entranceX + 1.0 && Math.abs(a.getZ() - (oz + entranceZ)) < 2)) e.discard();
                String txtPillar = "п. " + (s + 1);
                spawnTextDisplay(ow, ox + entranceX + 1.0, oy + 2.5, oz + entranceZ + 0.2, "Хрущ. " + (b + 1) + " " + txtPillar, 0xAA000000, LABEL_TAG, 180f, 0.8f);
            }
        }

        spawnEducationExtras(ow);   // снести старых учителей/профессора, поставить преподавателей и таблички
        spawnExtras(ow);            // буфетчица, вахтёр, стенд «Расписание», доска отличников (идемпотентно)
        extras = EXTRAS_VERSION;   // в новом мире всё это уже построено шагами стройки
        Board.init(ow);

        ow.setDefaultSpawnPos(plazaSpawn(), 0f);
        server.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(3, server);

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Party.exempt(p)) {
                BlockPos s = plazaSpawn();
                p.teleportTo(ow, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, 0f, 0f);
            }
        }
        server.getPlayerList().broadcastSystemMessage(Component.literal(
            "Город построен! Жилплощадь распределяется, школа, университет и отдел кадров открыты.")
            .withStyle(ChatFormatting.GREEN), false);
        Persistence.save(server);
    }

    // ------------------------------------------------------------ квартиры

    private static void planApartments() {
        List<Apartment> list = new ArrayList<>();
        int idx = 0;
        for (int b = 0; b < CityBuild.KHRUSH.length; b++) {
            int bx = CityBuild.KHRUSH[b][0], bz = CityBuild.KHRUSH[b][1];
            for (int s = 0; s < CityBuild.KH_SECTIONS; s++) {
                int xs = s * CityBuild.KH_PITCH;
                for (int k = 0; k < CityBuild.KH_FLOORS; k++) {
                    int fy = CityBuild.KH_H * k;
                    for (int side = 0; side < 2; side++) {
                        int xa = side == 0 ? xs + 1 : xs + 9;
                        int bedX = side == 0 ? xs + 1 : xs + 12;
                        int spawnX = side == 0 ? xs + 3 : xs + 10;
                        int number = s * 10 + k * 2 + side + 1;
                        String label = "Хрущёвка №" + (b + 1) + ", подъезд " + (s + 1)
                            + ", этаж " + (k + 1) + ", кв. " + number;
                        list.add(new Apartment(idx++, label,
                            w(bx + xa, fy + 1, bz + 1), w(bx + xa + 3, fy + 3, bz + 10),
                            w(bx + bedX, fy + 1, bz + 2), w(bx + spawnX, fy + 1, bz + 3)));
                    }
                }
            }
        }
        apartments = list;
    }

    // ----------------------------------------------------------- сохранение

    static void save(Persistence.Data d) {
        d.cityState = state;
        d.cityX = ox; d.cityY = oy; d.cityZ = oz;
        d.cityStep = step;
        d.cityExtras = extras;
    }

    static void load(Persistence.Data d) {
        state = d.cityState;
        ox = d.cityX; oy = d.cityY; oz = d.cityZ;
        step = d.cityStep;
        extras = d.cityExtras;
        extraSteps = null;
        steps = null;
        apartments = List.of();
        if (state == BUILDING || state == DONE) planApartments();
    }
}
