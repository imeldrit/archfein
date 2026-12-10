package com.eldrit.archfein.sound;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.sounds.SoundSource;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Your own sounds for drops. Drop .ogg or .wav files named after a slot into config/archfein/sounds/ and they
 * replace the built-in sound for that moment:
 * <ul>
 *     <li>{@code doubled} / {@code deleted}: any roll</li>
 *     <li>{@code rare_doubled} / {@code rare_deleted}: a roll worth your rare threshold, or a named rare</li>
 *     <li>{@code dye_doubled} / {@code dye_deleted}: a found dye</li>
 * </ul>
 * A more specific slot wins (dye, then rare, then plain). Played through Java's audio system at Minecraft's master
 * volume, off the game thread.
 */
public final class CustomSounds {
    public enum Slot {
        DOUBLED, DELETED, RARE_DOUBLED, RARE_DELETED, DYE_DOUBLED, DYE_DELETED;

        public String fileName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private record Decoded(AudioFormat format, byte[] pcm, long modified) {
    }

    private static final ExecutorService PLAYER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Archfein sounds");
        t.setDaemon(true);
        return t;
    });
    private static final ConcurrentHashMap<Path, Decoded> CACHE = new ConcurrentHashMap<>();

    private CustomSounds() {
    }

    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve(Archfein.MOD_ID).resolve("sounds");
    }

    /** Makes the folder (with a short readme) so it's easy to find. */
    public static Path ensureFolder() {
        Path dir = folder();
        try {
            Files.createDirectories(dir);
            Path readme = dir.resolve("README.txt");
            if (!Files.exists(readme)) {
                Files.writeString(readme, """
                        Put your own drop sounds here as .ogg or .wav files named after a slot:

                          doubled       deleted          any roll
                          rare_doubled  rare_deleted     worth your rare threshold, or a named rare item
                          dye_doubled   dye_deleted      a found dye

                        Example: rare_doubled.ogg. The most specific slot wins. Test with /af sounds test <slot>.
                        """);
            }
        } catch (IOException e) {
            Archfein.LOG.warn("Couldn't create the sounds folder", e);
        }
        return dir;
    }

    /** The file for a slot, if you've added one. */
    public static Path file(Slot slot) {
        for (String ext : new String[]{".ogg", ".wav"}) {
            Path p = folder().resolve(slot.fileName() + ext);
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    public static List<Slot> present() {
        List<Slot> list = new ArrayList<>();
        for (Slot s : Slot.values()) if (file(s) != null) list.add(s);
        return list;
    }

    /**
     * Plays your sound for this roll, most specific slot first. Returns false when you haven't added one (or
     * sounds are off), so the caller plays the built-in sound instead.
     */
    public static boolean playFor(boolean doubled, boolean rare, boolean dye) {
        if (!Config.get().sounds) return false;
        List<Slot> order = new ArrayList<>(3);
        if (dye) order.add(doubled ? Slot.DYE_DOUBLED : Slot.DYE_DELETED);
        if (rare || dye) order.add(doubled ? Slot.RARE_DOUBLED : Slot.RARE_DELETED);
        order.add(doubled ? Slot.DOUBLED : Slot.DELETED);
        for (Slot slot : order) {
            Path p = file(slot);
            if (p != null) {
                play(p);
                return true;
            }
        }
        return false;
    }

    /** Plays one slot's file; false if there isn't one. */
    public static boolean test(Slot slot) {
        Path p = file(slot);
        if (p == null) return false;
        play(p);
        return true;
    }

    private static void play(Path path) {
        float volume = masterVolume();
        PLAYER.execute(() -> {
            try {
                Decoded d = decode(path);
                AudioInputStream in = new AudioInputStream(new ByteArrayInputStream(d.pcm), d.format,
                        d.pcm.length / d.format.getFrameSize());
                Clip clip = AudioSystem.getClip();
                clip.open(in);
                if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                    float db = volume <= 0.0001f ? gain.getMinimum() : (float) (20 * Math.log10(volume));
                    gain.setValue(Math.clamp(db, gain.getMinimum(), gain.getMaximum()));
                }
                clip.addLineListener(e -> {
                    if (e.getType() == LineEvent.Type.STOP) clip.close();
                });
                clip.start();
            } catch (Exception e) {
                Archfein.LOG.warn("Couldn't play {}", path.getFileName(), e);
            }
        });
    }

    private static float masterVolume() {
        try {
            return (float) Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
        } catch (RuntimeException e) {
            return 1f;
        }
    }

    /** Decodes once and keeps the PCM until the file changes. */
    private static Decoded decode(Path path) throws Exception {
        long modified = Files.getLastModifiedTime(path).toMillis();
        Decoded cached = CACHE.get(path);
        if (cached != null && cached.modified == modified) return cached;
        Decoded d;
        if (path.toString().toLowerCase(Locale.ROOT).endsWith(".ogg")) {
            try (InputStream in = Files.newInputStream(path); JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
                ByteBuffer pcm = ogg.readAll();
                byte[] bytes = new byte[pcm.remaining()];
                pcm.get(bytes);
                d = new Decoded(ogg.getFormat(), bytes, modified);
            }
        } else {
            try (AudioInputStream in = AudioSystem.getAudioInputStream(path.toFile())) {
                d = new Decoded(in.getFormat(), in.readAllBytes(), modified);
            }
        }
        CACHE.put(path, d);
        return d;
    }
}
