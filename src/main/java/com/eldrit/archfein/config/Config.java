package com.eldrit.archfein.config;

import com.eldrit.archfein.Archfein;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Settings, kept in config/archfein/settings.json. */
public final class Config {
    public enum PriceMode {
        /** What you'd get selling right away: bazaar insta-sell, or just under lowest BIN. */
        SELL("Sell value"),
        /** What it costs to buy: bazaar insta-buy, or lowest BIN. */
        BUY("Buy price");

        public final String label;

        PriceMode(String label) {
            this.label = label;
        }
    }

    public static final class Hud {
        public boolean enabled = true;
        /** Top-left corner as a fraction of the screen. */
        public double x = 0.008;
        public double y = 0.32;
        public double scale = 1.0;
        /** Session numbers when true, all-time when false. */
        public boolean session = true;
        /** Recent drops listed under the totals (0-6). */
        public int recentLines = 3;
        public boolean luckBar = true;
        /** Only show the panel (and run the session timer) while the helmet is on your head. */
        public boolean onlyWithHelmet = true;
        /** Hide the panel until the helmet has done something this session. */
        public boolean hideWhenEmpty = false;
    }

    /** Medal.tv auto-clips (see {@link com.eldrit.archfein.medal.Medal}). */
    public static final class Medal {
        public boolean enabled = true;
        /** The player's own Medal developer public key ("pub_..."). Nothing is sent without one. */
        public String publicKey = "";
        /** Clip every helmet drop, not just rare ones (rare threshold, named rares and dyes). */
        public boolean everyDrop = false;
        public boolean clipDoubled = true;
        public boolean clipDeleted = true;
        /** How much of the past the clip keeps. */
        public int seconds = 30;
        /** How long after the drop the clip is cut, so the moment itself is in it. */
        public int delayMs = 2000;
    }

    /** The Archfein server: leaderboards, the line over nametags, VIP names. */
    public static final class Online {
        /** Sign in and share stats (doubled, deleted, coins) on the public leaderboards. */
        public boolean enabled = true;
        public String url = DEFAULT_URL;
        /** SHA-256 fingerprint of the server's certificate; the connection is refused if it doesn't match. */
        public String pin = DEFAULT_PIN;
        /** Which board shows over your head for other mod users: net, gained, lost, doubled, ... or none. */
        public String nametagBoard = "net";
        /** Show other players' board lines and VIP names. */
        public boolean showOthers = true;
        /** Your VIP name style (only used if Eldritt gave you VIP). */
        public String vipRank = "VIP";
        /** Old single rank colour; moved into vipRankColors on load. */
        public String vipRankColor = "#FFAA00";
        public java.util.List<String> vipRankColors = new java.util.ArrayList<>(java.util.List.of("#FFAA00"));
        public String vipRankAnimation = "none";
        public java.util.List<String> vipColors = new java.util.ArrayList<>(java.util.List.of("#FF3B4E", "#FFB347"));
        public String vipAnimation = "wave";
        public double vipSpeed = 1.0;
        public boolean vipBold = false;
    }

    public static final String DEFAULT_URL = "https://213.146.165.141:8443";
    /** The server's certificate (made on the server); public, it only says which certificate to trust. */
    public static final String DEFAULT_PIN =
            "25:56:89:79:78:AA:D2:97:13:23:B7:06:C7:34:5F:51:AE:E0:BA:42:30:8B:B6:8B:F3:8E:33:BB:74:39:5C:D4";

    public Online online = new Online();
    public Hud hud = new Hud();
    public Medal medal = new Medal();
    /** Drops worth this much or more count as rare: pop-up, Hall of Fame and achievements. */
    public long rareThreshold = 30_000_000L;
    /** Drops worth less than this (when their price is known) aren't tracked at all. 0 tracks everything. */
    public long minPrice = 0L;
    /** Drops worth less than this are still tracked, but get no coin flip (0 = every drop flips). */
    public long flipMinPrice = 0L;
    public PriceMode priceMode = PriceMode.SELL;
    public boolean popups = true;
    public boolean sounds = true;
    /**
     * Each roll is revealed by a coin toss in the middle of the screen; the helmet's chat line waits until the
     * coin lands.
     */
    public boolean coinFlip = true;
    /** Your own player model flicks the coin, and the camera zooms in on it. Off: just the coin. */
    public boolean coinFlipPlayer = true;
    /** After each drop, a short chat line with what it was worth. */
    public boolean chatValue = true;
    /**
     * Optional SkyCofl API key, sent as a Bearer token when set. The price endpoints work without one; it only
     * lives in this local file (set it with /archfein apikey &lt;key&gt;) and never in the mod itself.
     */
    public String skycoflApiKey = "";
    /** Dyes you can buy; they don't count as rare dye drops (achievements, Hall of Fame, Medal). */
    public java.util.List<String> purchasableDyes = new java.util.ArrayList<>(com.eldrit.archfein.core.Dyes.DEFAULT_PURCHASABLE);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance = new Config();

    public static Config get() {
        return instance;
    }

    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve("archfein");
    }

    private static Path file() {
        return folder().resolve("settings.json");
    }

    public static void load() {
        Path file = file();
        if (!Files.exists(file)) {
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Config loaded = GSON.fromJson(reader, Config.class);
            if (loaded != null) instance = loaded.repair();
        } catch (Exception e) {
            Archfein.LOG.warn("Couldn't read {}, using defaults", file, e);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(folder());
            Path tmp = file().resolveSibling("settings.json.tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Archfein.LOG.warn("Couldn't save settings", e);
        }
    }

    private Config repair() {
        if (hud == null) hud = new Hud();
        if (priceMode == null) priceMode = PriceMode.SELL;
        if (skycoflApiKey == null) skycoflApiKey = "";
        if (purchasableDyes == null) purchasableDyes = new java.util.ArrayList<>(com.eldrit.archfein.core.Dyes.DEFAULT_PURCHASABLE);
        com.eldrit.archfein.core.Dyes.setPurchasable(purchasableDyes);
        if (online == null) online = new Online();
        if (online.url == null || online.url.isBlank()) online.url = DEFAULT_URL;
        if (online.pin == null || online.pin.isBlank()) online.pin = DEFAULT_PIN;
        if (online.nametagBoard == null) online.nametagBoard = "net";
        if (online.vipColors == null || online.vipColors.isEmpty()) online.vipColors = new java.util.ArrayList<>(java.util.List.of("#FF3B4E"));
        if (online.vipRank == null) online.vipRank = "";
        if (online.vipRankColor == null) online.vipRankColor = "#FFAA00";
        if (online.vipRankColors == null || online.vipRankColors.isEmpty()) {
            online.vipRankColors = new java.util.ArrayList<>(java.util.List.of(online.vipRankColor));
        }
        if (online.vipRankAnimation == null) online.vipRankAnimation = "none";
        if (online.vipAnimation == null) online.vipAnimation = "none";
        online.vipSpeed = Math.clamp(online.vipSpeed, 0.25, 4.0);
        if (medal == null) medal = new Medal();
        if (medal.publicKey == null) medal.publicKey = "";
        medal.seconds = Math.clamp(medal.seconds, 10, 120);
        medal.delayMs = Math.clamp(medal.delayMs, 0, 10_000);
        if (rareThreshold < 0) rareThreshold = 30_000_000L;
        if (minPrice < 0) minPrice = 0L;
        if (flipMinPrice < 0) flipMinPrice = 0L;
        hud.scale = Math.clamp(hud.scale, 0.5, 2.5);
        hud.recentLines = Math.clamp(hud.recentLines, 0, 6);
        return this;
    }
}
