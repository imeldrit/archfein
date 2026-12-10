package com.eldrit.archfein.data;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads and writes one {@link PlayerData} file per account: config/archfein/players/&lt;uuid&gt;.json. */
public final class DataStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Archfein data writer");
        thread.setDaemon(true);
        return thread;
    });

    private DataStore() {
    }

    private static Path file(UUID player) {
        return Config.folder().resolve("players").resolve(player + ".json");
    }

    public static PlayerData load(UUID player) {
        Path file = file(player);
        if (!Files.exists(file)) return new PlayerData();
        try {
            PlayerData data = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), PlayerData.class);
            return data == null ? new PlayerData() : data.repair();
        } catch (Exception e) {
            Archfein.LOG.error("Couldn't read {}; keeping it aside and starting fresh", file, e);
            try {
                Files.move(file, file.resolveSibling(player + ".broken-" + System.currentTimeMillis() + ".json"));
            } catch (IOException ignored) {
                // nothing else to do
            }
            return new PlayerData();
        }
    }

    /** Serialises now (on the calling thread, so the data can't change underneath) and writes in the background. */
    public static void save(UUID player, PlayerData data) {
        String json = GSON.toJson(data);
        Path file = file(player);
        WRITER.execute(() -> write(file, json));
    }

    /** Same as {@link #save} but waits for the write; for shutdown. */
    public static void saveNow(UUID player, PlayerData data) {
        write(file(player), GSON.toJson(data));
    }

    private static synchronized void write(Path file, String json) {
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Archfein.LOG.warn("Couldn't save {}", file, e);
        }
    }
}
