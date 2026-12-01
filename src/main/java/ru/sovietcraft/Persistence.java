package ru.sovietcraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Сохранение состояния мода в папку мира (sovietcraft_state.json). */
public final class Persistence {
    private static final Logger LOG = LoggerFactory.getLogger("sovietcraft");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "sovietcraft_state.json";
    private static final int AUTOSAVE_TICKS = 6000; // 5 минут

    private static boolean loaded = false;

    static final class FlatData {
        int id, x, y, z;
        int capacity = 5;
        String label;
        List<String> residents = new ArrayList<>();
    }

    static final class Data {
        Map<String, Integer> rating = new HashMap<>();

        int nextFlatId = 1;
        List<FlatData> flats = new ArrayList<>();
        Map<String, Long> firstDay = new HashMap<>();
        Map<String, String> names = new HashMap<>();

        Map<String, Long> issued = new HashMap<>();
        long currentDay = -1;
        String deficit = null;

        String planResource = null;
        String planGood = null;          // подтип изделий для плана GOODS (v7)
        long planStart = -1;
        Map<String, Integer> planProgress = new HashMap<>();

        boolean subbotnikActive = false;
        Map<String, List<Long>> planted = new HashMap<>();

        Map<String, Integer> offenses = new HashMap<>();
        Map<String, long[]> bought = new HashMap<>();
        Map<String, int[]> deficitBought = new HashMap<>();   // {день, куплено} дефицита (v7)
        Map<String, Careers.Career> careers = new HashMap<>();

        int version = 0;                 // 6+ — формат с городом
        int cityState = 0;               // 0 нет, 1 строится, 2 готов, 3 пропущен (старый мир)
        int cityX, cityY, cityZ, cityStep;
        List<String> assigned = new ArrayList<>();

        Map<String, List<Ledger.Entry>> ledger = new HashMap<>();
        int nextCase = 1;
        int planNo = 0;

        List<String> housingQueue = new ArrayList<>();   // UUID в порядке подачи (v7)

        Map<String, Brigade.B> brigades = new HashMap<>();   // бригады (v7, этап 4)
        Map<String, int[]> productionStats = new HashMap<>();   // приёмка в цехе (v7, этап 5)
        Map<String, java.util.List<String>> proposed = new HashMap<>();   // внедрённые рацпредложения

        Map<Integer, List<Mail.Letter>> mail = new HashMap<>();   // почтовые ящики: квартира → письма (v7)
        Map<String, Long> benchDay = new HashMap<>();             // лавочка: день последних бонусов
        Map<String, Integer> benchCount = new HashMap<>();        // лавочка: маска полученных за день бонусов
        Map<String, Long> posterDay = new HashMap<>();            // плакат «Пятилетка»: день последнего бонуса
        int cityExtras = 0;                                       // версия достроек города (радио, ящики, столовая…)

        int lastCongress = 0;          // номер пятилетки последнего съезда (этап 6)
        int lastReform;                // сутки последних реформ (этап 6)
        int townVersion;               // версия постройки посёлка (этап 5)
        int stationVersion;            // версия постройки вокзала
        int trainX, trainY, trainZ;
    }

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
    }

    /** Загрузка при старте мира. Всегда полностью перезаписывает состояние (важно для одиночной игры). */
    public static void load(MinecraftServer server) {
        Data d = null;
        Path f = file(server);
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
                d = GSON.fromJson(r, Data.class);
            } catch (IOException | JsonParseException e) {
                LOG.error("SovietCraft: файл состояния повреждён, начинаем с чистого листа", e);
                try {
                    Files.move(f, f.resolveSibling(FILE_NAME + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) { }
            }
        }
        boolean legacy = d != null && d.version < 6;   // мир создан до появления города
        if (d == null) d = new Data();
        if (legacy) d.cityState = City.SKIPPED;
        if (d.rating == null) d.rating = new HashMap<>();
        if (d.flats == null) d.flats = new ArrayList<>();
        if (d.firstDay == null) d.firstDay = new HashMap<>();
        if (d.names == null) d.names = new HashMap<>();
        if (d.issued == null) d.issued = new HashMap<>();
        if (d.planProgress == null) d.planProgress = new HashMap<>();
        if (d.planted == null) d.planted = new HashMap<>();
        if (d.offenses == null) d.offenses = new HashMap<>();
        if (d.bought == null) d.bought = new HashMap<>();
        if (d.careers == null) d.careers = new HashMap<>();
        if (d.assigned == null) d.assigned = new ArrayList<>();
        if (d.ledger == null) d.ledger = new HashMap<>();
        if (d.housingQueue == null) d.housingQueue = new ArrayList<>();   // миграция v6 → v7
        if (d.mail == null) d.mail = new HashMap<>();
        if (d.benchDay == null) d.benchDay = new HashMap<>();
        if (d.benchCount == null) d.benchCount = new HashMap<>();
        if (d.posterDay == null) d.posterDay = new HashMap<>();

        try {
            Party.load(d);
            Housing.load(d);
            Economy.load(d);
            FivePlan.load(d);
            Subbotnik.load(d);
            Kgb.load(d);
            Currency.load(d);
            Careers.load(d);
            Ledger.load(d);
            Brigade.load(d);
            Production.load(d);
            Campaign.load(d);
            Transport.load(d);
            Mail.load(d);
            Bench.load(d);
            Posters.load(d);
            Radio.reset();
            Education.reset();
            Hud.reset();
            Npcs.reset();
            City.load(d);
            Queue.reset();
            Border.reset();
            Farcovshik.reset();
            Transport.reset();
        } catch (RuntimeException e) {
            LOG.error("SovietCraft: ошибка при разборе состояния", e);
        }
        loaded = true;
        LOG.info("SovietCraft: состояние загружено ({} прописок-квартир, {} игроков в рейтинге)", d.flats.size(), d.rating.size());
    }

    public static void save(MinecraftServer server) {
        if (!loaded) return;
        Data d = new Data();
        d.version = 8;   // v8: уроки в Career (реформа образования); v7 загружается миграцией в Careers.load
        Party.save(d);
        Housing.save(d);
        Economy.save(d);
        FivePlan.save(d);
        Subbotnik.save(d);
        Kgb.save(d);
        Currency.save(d);
        Careers.save(d);
        Ledger.save(d);
        Brigade.save(d);
        Production.save(d);
        Campaign.save(d);
        Transport.save(d);
        Mail.save(d);
        Bench.save(d);
        Posters.save(d);
        City.save(d);

        Path f = file(server);
        Path tmp = f.resolveSibling(FILE_NAME + ".tmp");
        try {
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(d, w);
            }
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.error("SovietCraft: не удалось сохранить состояние", e);
        }
    }

    public static void onStopping(MinecraftServer server) {
        save(server);
        Radio.clearAll();
        loaded = false;
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % AUTOSAVE_TICKS == 0) save(server);
    }

}
