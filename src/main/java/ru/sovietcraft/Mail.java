package ru.sovietcraft;

import ru.sovietcraft.persistence.WorldState;

import ru.sovietcraft.ui.Command;
import ru.sovietcraft.ui.Command.Kind;
import ru.sovietcraft.ui.Panel;
import ru.sovietcraft.ui.PanelBuilder;


import ru.sovietcraft.city.City;

import ru.sovietcraft.core.SovietWorld;

import ru.sovietcraft.core.Chat;
import ru.sovietcraft.core.PlayerAccess;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import ru.sovietcraft.core.Day;
import ru.sovietcraft.core.GameClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Почтовые ящики подъездов: ключ — номер квартиры {@code apt.index()} (0..119), ровно как в {@link City}. */
public final class Mail {
    public static final int MAX_LETTERS = 20;
    public static final int SHOWN = 8;
    public static final int BOX_RANGE = 8;

    /** Письмо в ящике: имена полей совпадают с прежним JSON-контрактом. */
    public static final class Letter {
        private int day;
        private String from = "";
        private String subject = "";
        private String body = "";
        private boolean read;

        /** Конструктор для Gson. */
        public Letter() {
        }

        /** Создаёт письмо на указанные сутки. */
        public Letter(int day, String from, String subject, String body) {
            this.day = day;
            this.from = from;
            this.subject = subject;
            this.body = body;
        }

        /** Возвращает сутки отправки. */
        public int day() { return day; }

        /** Возвращает отправителя. */
        public String from() { return from; }

        /** Возвращает тему письма. */
        public String subject() { return subject; }

        /** Возвращает текст письма. */
        public String body() { return body; }

        /** Прочитано ли письмо. */
        public boolean read() { return read; }

        /** Помечает письмо прочитанным. */
        public void markRead() { read = true; }
    }

    /** Состояние системы в этом мире: раньше жило в статических картах. */
    private static final class State {
        private final Map<Integer, List<Letter>> boxes = new HashMap<>();
        private final Map<UUID, BlockPos> opened = new HashMap<>();
    }

    private static State state() {
        return SovietWorld.active().registry(State.class, State::new);
    }

    private Mail() { }

    // ---------------------------------------------------------------- отправка

    public static void send(int apartment, long day, String from, String subject, String body) {
        List<Letter> list = state().boxes.computeIfAbsent(apartment, k -> new ArrayList<>());
        Letter l = new Letter((int) day, from, subject,
            body.length() > 200 ? body.substring(0, 200) : body);
        list.add(l);
        while (list.size() > MAX_LETTERS) list.remove(0);
    }

    /** Письмо в ящик квартиры игрока (если он живёт в городской квартире). */
    public static void sendTo(ServerPlayer p, String from, String subject, String body) {
        int apt = aptOf(p.getUUID());
        if (apt < 0) return;
        Day day = new GameClock().day(p.getServer());
        send(apt, day.value(), from, subject, body);
    }

    public static int aptOf(UUID id) {
        Housing.Flat f = Housing.flatOf(id);
        if (f == null || f.id < Housing.APT_ID_BASE) return -1;
        return f.id - Housing.APT_ID_BASE;
    }

    static List<Letter> letters(int apartment) { return state().boxes.getOrDefault(apartment, List.of()); }

    static int unread(int apartment) {
        int n = 0;
        for (Letter l : letters(apartment)) if (!l.read()) n++;
        return n;
    }

    // --------------------------------------------------------------------- окна

    /** ПКМ по блоку ящиков: список квартир подъезда. */
    public static Panel openBox(ServerPlayer p, BlockPos pos) {
        int base = City.mailBase(pos);
        if (base < 0) {
            Chat.say(p, "Ящики пусты и заколочены.", ChatFormatting.GRAY);
            return null;
        }
        state().opened.put(p.getUUID(), pos);
        int own = aptOf(p.getUUID());
        int section = base / 10;
        PanelBuilder pan = PanelBuilder.of("Почтовые ящики, подъезд " + (section % 3 + 1) + " (дом " + (section / 3 + 1) + ")");
        pan.text("Свой ящик — по номеру квартиры. В чужой лучше не лезть: любопытство не поощряется.");
        for (int i = 0; i < 10; i++) {
            int apt = base + i;
            int number = (section % 3) * 10 + i + 1;
            if (apt == own) {
                int u = unread(apt);
                pan.button("★ Кв. " + number + " (ваша)" + (u > 0 ? " · новых: " + u : ""), Command.of(Kind.MAIL_BOX, String.valueOf(apt)), true, "Открыть свой ящик");
            } else {
                pan.button("Кв. " + number, Command.of(Kind.MAIL_BOX, String.valueOf(apt)), true, "Чужой ящик");
            }
        }
        pan.close();
        return pan.build();
    }

    private static boolean nearBox(ServerPlayer p) {
        BlockPos pos = state().opened.get(p.getUUID());
        return pos != null && p.blockPosition().closerThan(pos, BOX_RANGE);
    }

    private static int parse(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    /** Действие «mail_box»: выбрана ячейка. Своя — список писем, чужая — штраф. */
    public static Panel box(ServerPlayer p, String arg) {
        if (!nearBox(p)) return null;
        int apt = parse(arg);
        if (apt < 0 || apt >= 120) return null;
        if (apt == aptOf(p.getUUID())) { return list(p, apt); }

        if (!PlayerAccess.exempt(p)) {
            SovietWorld.active().profile(p.getUUID()).changeRating(-1);
            Chat.say(p, "Любопытство не поощряется. Рейтинг −1.", ChatFormatting.RED);
            if (Radio.hears(p) && p.getRandom().nextFloat() < 0.10f) {
                Chat.say(p, "Сосед по подъезду всё видел...", ChatFormatting.DARK_RED);
                Kgb.schedule(p.getServer(), p, 200);
            }
        }
        return null;
    }

    /** Действие «mail_list»: список писем своего ящика. */
    public static Panel list(ServerPlayer p, String arg) {
        if (!nearBox(p)) return null;
        int apt = parse(arg);
        if (apt == aptOf(p.getUUID())) return list(p, apt);
        return null;
    }

    private static Panel list(ServerPlayer p, int apt) {
        List<Letter> ls = letters(apt);
        PanelBuilder pan = PanelBuilder.of("Ваш почтовый ящик");
        if (ls.isEmpty()) pan.text("В ящике пусто. Только пыль и реклама пятилетки.");
        else pan.text("Последние письма (новые сверху). Клик — прочитать.");
        int shown = 0;
        for (int i = ls.size() - 1; i >= 0 && shown < SHOWN; i--, shown++) {
            Letter l = ls.get(i);
            pan.button((l.read() ? "" : "● ") + "Сут. " + l.day() + " · " + l.from() + ": " + l.subject(), Command.of(Kind.MAIL_READ, apt + ":" + i));
        }
        pan.button("К ящикам", Command.of(Kind.MAIL_BACK));
        pan.close();
        return pan.build();
    }

    public static Panel back(ServerPlayer p) {
        BlockPos pos = state().opened.get(p.getUUID());
        return pos == null ? null : openBox(p, pos);
    }

    /** Действие «mail_read»: «квартира:номер письма». */
    public static Panel read(ServerPlayer p, String arg) {
        if (!nearBox(p)) return null;
        String[] a = arg.split(":");
        if (a.length != 2) return null;
        int apt = parse(a[0]), idx = parse(a[1]);
        if (apt != aptOf(p.getUUID())) return null;
        List<Letter> ls = letters(apt);
        if (idx < 0 || idx >= ls.size()) return null;
        Letter l = ls.get(idx);
        l.markRead();
        PanelBuilder pan = PanelBuilder.of(l.subject());
        pan.text("От: " + l.from() + ", сутки " + l.day(), "", l.body(), "", "Прочитано.");
        pan.button("К письмам", Command.of(Kind.MAIL_LIST, String.valueOf(apt)));
        pan.close();
        return pan.build();
    }

    // ------------------------------------------------------------ сохранение

    public static void reset() { state().boxes.clear(); state().opened.clear(); }

    public static void save(WorldState d) {
        d.mail().boxes().clear();
        state().boxes.forEach((k, v) -> d.mail().boxes().put(k, new ArrayList<>(v)));
    }

    public static void load(WorldState d) {
        state().boxes.clear();
        state().opened.clear();
        d.mail().boxes().forEach((k, v) -> { if (k != null && v != null) state().boxes.put(k, new ArrayList<>(v)); });
    }
}
