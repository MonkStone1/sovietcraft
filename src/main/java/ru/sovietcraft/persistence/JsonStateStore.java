package ru.sovietcraft.persistence;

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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * Файловое хранилище состояния мира: Gson, {@code .corrupt} и атомарная запись.
 * Логика перенесена из прежнего {@code Persistence} без изменений.
 */
public final class JsonStateStore {
    private static final Logger LOG = LoggerFactory.getLogger("sovietcraft");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "sovietcraft_state.json";

    private JsonStateStore() { }

    /** Возвращает файл состояния в папке мира. */
    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(FILE_NAME);
    }

    /** Читает состояние мира; пусто — если файла нет или он повреждён (тогда он откладывается в .corrupt). */
    public static Optional<WorldState> load(MinecraftServer server) {
        Path file = file(server);
        if (!Files.exists(file)) return Optional.empty();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return Optional.ofNullable(GSON.fromJson(reader, WorldState.class));
        } catch (IOException | JsonParseException e) {
            LOG.error("SovietCraft: файл состояния повреждён, начинаем с чистого листа", e);
            try {
                Files.move(file, file.resolveSibling(FILE_NAME + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) { }
            return Optional.empty();
        }
    }

    /** Записывает состояние мира атомарно через временный файл. */
    public static void save(MinecraftServer server, WorldState state) {
        Path file = file(server);
        Path tmp = file.resolveSibling(FILE_NAME + ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(state, writer);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.error("SovietCraft: не удалось сохранить состояние", e);
        }
    }
}
