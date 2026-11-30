package ru.sovietcraft;

import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.Locale;

/** Медали-достижения. Полученная медаль остаётся навсегда, даже если условие позже перестало выполняться. */
public final class Medals {
    public enum Medal {
        HOME("Новосёл", "Получить жилплощадь и прописку.", 1),
        SCHOOL("Аттестат зрелости", "Окончить школу (3 этапа).", 3),
        DIPLOMA("Дипломник", "Получить высшее образование.", 1),
        SECOND("Второе высшее", "Получить два диплома (второй платно).", 2),
        WORKER("Трудоустроен", "Устроиться на работу.", 1),
        STAKHANOV("Стахановец", "Выполнить пятилетку на 200%.", 1),
        SHOCK("Ударник пятилетки", "Выполнить 3 пятилетки.", 3),
        SUBBOTNIK("Общественник", "Отработать 3 субботника.", 3),
        SAVER("Сберкнижка", "Иметь на руках 500 рублей.", 500),
        CLEAN("Чист перед законом", "Пройти 3 обыска КГБ без нарушений.", 3),
        PARTY("Член партии", "Достичь партийного рейтинга 80.", 80),
        HERO("Герой труда", "Достичь партийного рейтинга 150.", 150),
        SNITCH("Бдительный", "Донос, который подтвердился.", 1),
        BORDER("Выездной", "Пересечь границу по визе.", 1),
        DEALER("Фарцовщик", "Купить товар у фарцовщика.", 1),
        EXILE("Ссыльный", "Быть сосланным по решению КГБ.", 1),
        BRIGADE("Бригада коммунистического труда", "Бригада трижды выполнила план.", 3),
        RANK("Разрядник", "Достичь 6-го разряда.", 6),
        SENIOR("Ветеран труда", "Накопить 100 суток стажа.", 100),
        POSTGRAD("Кандидат наук", "Получить учёную степень.", 2),
        DOCTOR("Доктор наук", "Стать доктором наук.", 3),
        RATIONAL("Рационализатор", "Внести 3 рацпредложения.", 3),
        TRAIN("Другой город", "Съездить поездом.", 1),
        CONGRESS("Делегат съезда", "Побывать на съезде партии.", 1),
        PENSION("Пенсионер", "Прожить в Союзе 1000 суток.", 1000),
        HONOR("Почётный гражданин", "Достичь партийного рейтинга 200.", 200),
        SPEC("Спекулянт", "Перепродать дефицит государству.", 1),
        QUEUE("Очередник", "Получить жильё по очереди.", 1),
        UTIL("Аккуратный плательщик", "Оплатить коммуналку 30 раз.", 30),
        TRAM("Пассажир", "Совершить 5 поездок на поезде.", 5),
        EXCELLENT("Отличник", "Сдать все 44 урока реформы с первой попытки.", 44),
        POLYGLOT("Полиглот", "Получить дипломы всех трёх факультетов.", 3);

        public final String title, desc;
        public final int goal;
        Medal(String title, String desc, int goal) { this.title = title; this.desc = desc; this.goal = goal; }
        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    public static void inc(ServerPlayer p, String counter) {
        Careers.get(p).counters.merge(counter, 1, Integer::sum);
    }

    public static int progress(ServerPlayer p, Careers.Career c, Medal m) {
        int v = switch (m) {
            case HOME -> Housing.registered(p) ? 1 : 0;
            case SCHOOL -> Math.min(c.stage, 3);
            case DIPLOMA, SECOND -> c.degrees.size();
            case WORKER -> c.counters.getOrDefault("hires", 0);
            case STAKHANOV -> c.counters.getOrDefault("plan200", 0);
            case SHOCK -> c.counters.getOrDefault("plans", 0);
            case SUBBOTNIK -> c.counters.getOrDefault("subbotniks", 0);
            case SAVER -> Currency.balance(p);
            case CLEAN -> c.counters.getOrDefault("clean", 0);
            case PARTY, HERO -> Party.get(p.getUUID());
            case SNITCH -> c.counters.getOrDefault("snitch", 0);
            case BORDER -> c.counters.getOrDefault("crossings", 0);
            case DEALER -> c.counters.getOrDefault("deals", 0);
            case EXILE -> c.counters.getOrDefault("exiles", 0);
            case BRIGADE -> c.counters.getOrDefault("brigade_wins", 0);
            case RANK -> c.rank;
            case SENIOR -> c.seniority;
            case POSTGRAD, DOCTOR -> c.postgrad;
            case RATIONAL -> c.counters.getOrDefault("inventions", 0);
            case TRAIN -> c.counters.getOrDefault("train", 0);
            case CONGRESS -> c.counters.getOrDefault("congress", 0);
            case PENSION -> Housing.daysInUnion(p);
            case HONOR -> Party.get(p.getUUID());
            case SPEC -> c.counters.getOrDefault("spec", 0);
            case QUEUE -> c.counters.getOrDefault("queue", 0);
            case UTIL -> c.counters.getOrDefault("utilities", 0);
            case TRAM -> c.counters.getOrDefault("train", 0);
            case EXCELLENT -> {
                int first = 0;
                for (String id : c.lessons) if (c.attempts.getOrDefault(id, 1) == 1) first++;
                yield first;
            }
            case POLYGLOT -> c.degrees.size();
        };
        return Math.max(0, v);
    }

    public static boolean earned(Careers.Career c, Medal m) { return c.medals.contains(m.id()); }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (Party.exempt(p)) continue;
            Careers.Career c = Careers.get(p);
            for (Medal m : Medal.values()) {
                if (earned(c, m) || progress(p, c, m) < m.goal) continue;
                c.medals.add(m.id());
                Party.say(p, "Награда: медаль «" + m.title + "»! " + m.desc + " (личное дело — клавиша J)", ChatFormatting.GOLD);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.0f);
            }
        }
    }
}
