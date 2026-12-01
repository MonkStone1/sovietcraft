package ru.sovietcraft.city;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import ru.sovietcraft.city.CityGeometry;
import ru.sovietcraft.Canteen;
import ru.sovietcraft.Farcovshik;
import ru.sovietcraft.HonorRoll;
import ru.sovietcraft.Npcs;
import ru.sovietcraft.Watchman;
import ru.sovietcraft.education.Teacher;
import ru.sovietcraft.world.NpcRegistry;

/** Убранство города: вывески, таблички, служебные сущности и принудительные чанки. */
final class CityDecor {
    private CityDecor() { }

    /** Таблички: над дверью кабинета, на этаже учреждения, у столовой и стенда с расписанием. */
    static final String CANTEEN_LABEL_TAG = "sovietcraft_canteen_label";
    static final String ROOM_LABEL_TAG = "sovietcraft_room_label";
    static final String FLOOR_LABEL_TAG = "sovietcraft_floor_label";
    static final String SCHEDULE_LABEL_TAG = "sovietcraft_schedule_stand";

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

    static boolean isServiceNpc(Villager v) {
        return v.getTags().contains(Npcs.SCHOOL) || v.getTags().contains(Npcs.UNIVERSITY)
            || v.getTags().contains(Npcs.HR) || v.getTags().contains(Npcs.SHOP)
            || v.getTags().contains(Npcs.STATION) || v.getTags().contains(Farcovshik.TAG)
            || Npcs.isEducationTag(v);
    }

    static void spawnEducationExtras(ServerLevel ow) {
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
            double signX = City.ox() + r.inst.bx + doorX + 0.5 + (westRoom ? 0.35 : -0.35);
            float yaw = westRoom ? 270f : 90f;
            String text;
            if (r.teacher.equals("sch203")) text = "КАБ. 203 · ДИРЕКТОР";
            else if (r.teacher.startsWith("uni") && r.teacher.endsWith("04")) text = "КАБ. " + t.cabinet() + " · ДЕКАНАТ";
            else text = "КАБ. " + t.cabinet() + " · " + roomSign(r.teacher);
            spawnTextDisplay(ow, signX, City.oy() + r.floor * r.inst.h + 3.6, City.oz() + r.inst.bz + doorZ + 0.5,
                text, 0xCC1B1B1B, ROOM_LABEL_TAG, yaw);
        }
        // актовый зал — школа, 2 этаж, юго-восточное крыло, дверь на запад (в коридор)
        spawnTextDisplay(ow, City.ox() + CityGeometry.SCHOOL.bx + 19.5 - 0.35, City.oy() + 5 + 3.6, City.oz() + CityGeometry.SCHOOL.bz + 15.5,
            "КАБ. 204 · АКТОВЫЙ ЗАЛ", 0xCC1B1B1B, ROOM_LABEL_TAG, 90f);
        floorLabel(ow, CityGeometry.SCHOOL, 0, "1 ЭТАЖ · НАЧАЛЬНАЯ\nИ СРЕДНЯЯ ШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityGeometry.SCHOOL, 1, "2 ЭТАЖ · СТАРШАЯ\nШКОЛА", 0xCC3B2F1E);
        floorLabel(ow, CityGeometry.UNIVERSITY, 0, "1 ЭТАЖ · ГОРНЫЙ ФАКУЛЬТЕТ", 0xCC7A1F1F);
        floorLabel(ow, CityGeometry.UNIVERSITY, 1, "2 ЭТАЖ · АГРОНОМИЧЕСКИЙ ФАКУЛЬТЕТ", 0xCC1F5A1F);
        floorLabel(ow, CityGeometry.UNIVERSITY, 2, "3 ЭТАЖ · СТРОИТЕЛЬНЫЙ ФАКУЛЬТЕТ", 0xCC1F2F5A);
    }

    private static void floorLabel(ServerLevel ow, CityGeometry.Inst in, int floor, String text, int bg) {
        spawnTextDisplay(ow, City.ox() + in.bx + in.cx() + 0.5, City.oy() + floor * in.h + 3.6, City.oz() + in.bz + 6.5, text, bg, FLOOR_LABEL_TAG, 0f);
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

    static void spawnExtras(ServerLevel ow) {
        Canteen.spawnAt(ow, City.local(CityGeometry.CANTEEN.bx + 4, 1, CityGeometry.CANTEEN.bz + 1));
        // вахтёр — у входа в школу, слева от двери (вход не блокирует)
        Watchman.spawnAt(ow, City.local(CityGeometry.SCHOOL.bx + CityGeometry.SCHOOL.cx() - 2, 1, CityGeometry.SCHOOL.bz + CityGeometry.SCHOOL.d - 2));
        // стенд «Расписание» в вестибюле, справа от двери (смотрит на вход)
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(SCHEDULE_LABEL_TAG))) td.discard();
        spawnTextDisplay(ow, City.ox() + CityGeometry.SCHOOL.bx + CityGeometry.SCHOOL.cx() + 2.5, City.oy() + 3.0,
            City.oz() + CityGeometry.SCHOOL.bz + CityGeometry.SCHOOL.d - 1.6, SCHEDULE_TEXT, 0xCC1E3A24, SCHEDULE_LABEL_TAG, 0f);
        // доска отличников на фасаде школы
        HonorRoll.invalidate();
        HonorRoll.spawnOrUpdate(ow);
        for (ArmorStand a : ow.getEntities(EntityType.ARMOR_STAND, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) a.discard();
        for (var td : ow.getEntities(EntityType.TEXT_DISPLAY, x -> x.getTags().contains(CANTEEN_LABEL_TAG))) td.discard();
        // объёмные буквы из блоков на парапете столовой (вместо парящей ArmorStand)
        Pen c = new Pen(ow, City.ox(), City.oy(), City.oz());
        CityBuilder builder = new CityBuilder();
        // красный бетон на светлом фоне столовой
        builder.instBlockLabel(c, CityGeometry.CANTEEN, Blocks.RED_CONCRETE.defaultBlockState());
        // для совместимости — маленький TextDisplay у входа, если буквы не видно издалека
        spawnTextDisplay(ow, City.ox() + CityGeometry.CANTEEN.bx + CityGeometry.CANTEEN.cx() + 0.5, City.oy() + 4,
            City.oz() + CityGeometry.CANTEEN.bz + CityGeometry.CANTEEN.d + 0.5, CityGeometry.CANTEEN.label, 0xCC8B0000, CANTEEN_LABEL_TAG);
    }

    static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag) {
        spawnTextDisplay(ow, x, y, z, text, bgColor, tag, 0f);
    }

    static void spawnTextDisplay(ServerLevel ow, double x, double y, double z, String text, int bgColor, String tag,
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

    static void forceChunks(ServerLevel ow, boolean forced) {
        int cx0 = (City.ox() + CityGeometry.X0) >> 4, cx1 = (City.ox() + CityGeometry.X1) >> 4;
        int cz0 = (City.oz() + CityGeometry.Z0) >> 4, cz1 = (City.oz() + CityGeometry.Z1) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++)
                ow.setChunkForced(cx, cz, forced);
    }
}
