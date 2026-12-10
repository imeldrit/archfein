package com.eldrit.archfein.online;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.Tracker;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.Dyes;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.data.PlayerData;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Your connection to the Archfein server.
 *
 * <p>Signing in proves who you are the way Minecraft servers do: the game tells Mojang it's joining a one-time id
 * the server handed out, and the server asks Mojang whether you did. Your access token never leaves your game
 * (it only goes to Mojang). The server then gives back its own session token.
 *
 * <p>While signed in, your stats go up a little after each drop, and the board lines and VIP styles of players
 * around you are fetched now and then.
 */
public final class Online {
    /** What the server says about one player: their board line and VIP style. */
    public record Tag(String name, String board, double value, int rank, boolean vip, VipNames.Style style) {
        static final Tag NONE = new Tag(null, "none", 0, 0, false, null);
    }

    private static volatile String token;
    private static volatile boolean vip;
    private static volatile boolean admin;
    private static volatile String status = "Not signed in";
    private static volatile boolean signingIn;

    private static final Map<UUID, Tag> TAGS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> ASKED = new ConcurrentHashMap<>();
    private static final long TAG_TTL_MS = 60_000;

    private static long statsDueAt;
    private static int ticks;
    /** Every VIP's style by lower-case name (for names in chat, wherever the player is). */
    private static final Map<String, Tag> CHAT_VIPS = new ConcurrentHashMap<>();
    private static long vipsFetchedAt;
    private static final long VIPS_EVERY_MS = 5 * 60_000;
    /** The style last sent, and a changed one waiting to be sent once you stop editing. */
    private static volatile String sentStyle;
    private static String pendingStyle;
    private static long pendingSince;

    private Online() {
    }

    public static String status() {
        return status;
    }

    public static boolean signedIn() {
        return token != null;
    }

    public static boolean vip() {
        return vip;
    }

    public static boolean admin() {
        return admin;
    }

    // ---- Sign in ---------------------------------------------------------------------------------

    /** On joining a server: sign in (once per game) and send stats. */
    public static void onJoin() {
        if (!ServerApi.configured()) {
            status = Config.get().online.enabled ? "Server not set up yet" : "Online features off";
            return;
        }
        if (token == null) signIn();
        else pushStatsSoon(2_000);
    }

    public static CompletableFuture<Void> signIn() {
        if (signingIn) return CompletableFuture.completedFuture(null);
        if (!ServerApi.configured()) {
            status = Config.get().online.enabled ? "Server not set up yet" : "Online features off";
            return CompletableFuture.completedFuture(null);
        }
        signingIn = true;
        status = "Signing in…";
        Minecraft mc = Minecraft.getInstance();
        User user = mc.getUser();
        return ServerApi.get("/v1/challenge", null).thenCompose(json -> {
            String serverId = json.getAsJsonObject().get("serverId").getAsString();
            try {
                mc.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), serverId);
            } catch (Exception e) {
                throw new ServerApi.Failure(0, "Mojang refused the sign-in (" + e.getMessage() + ")");
            }
            JsonObject body = new JsonObject();
            body.addProperty("name", user.getName());
            body.addProperty("serverId", serverId);
            return ServerApi.post("/v1/login", null, body);
        }).thenAccept(json -> {
            JsonObject o = json.getAsJsonObject();
            token = o.get("token").getAsString();
            vip = o.get("vip").getAsBoolean();
            admin = o.get("admin").getAsBoolean();
            status = "Signed in as " + o.get("name").getAsString() + (admin ? " (admin)" : vip ? " (VIP)" : "");
            TAGS.clear();
            ASKED.clear();
            setNametag(Config.get().online.nametagBoard);
            pushStatsSoon(1_000);
            if (vip) sendVipStyle();
        }).exceptionally(e -> {
            status = "Offline: " + reason(e);
            Archfein.LOG.warn("Archfein sign-in failed: {}", reason(e));
            return null;
        }).whenComplete((ok, e) -> signingIn = false);
    }

    /** Leaves the boards (when you turn online features off). */
    public static void stopSharing() {
        String t = token;
        if (t != null) ServerApi.post("/v1/stats/stop", t, new JsonObject()).exceptionally(e -> null);
        token = null;
        vip = false;
        admin = false;
        status = "Online features off";
    }

    // ---- Stats -----------------------------------------------------------------------------------

    /** After a drop: send stats in a little while (several drops in a burst become one upload). */
    public static void pushStatsSoon(long delayMs) {
        long due = System.currentTimeMillis() + delayMs;
        if (statsDueAt == 0 || due < statsDueAt) statsDueAt = due;
    }

    private static void pushStats() {
        String t = token;
        if (t == null) return;
        ServerApi.post("/v1/stats", t, stats()).exceptionally(e -> {
            expired(e);
            return null;
        });
    }

    /** Your value on a board, from your own data (what the server ranks you by). */
    public static double myValue(String board) {
        JsonObject s = stats();
        return switch (board) {
            case "rolls" -> s.get("doubled").getAsDouble() + s.get("deleted").getAsDouble();
            case "best_double" -> s.get("bestDouble").getAsDouble();
            case "best_delete" -> s.get("bestDelete").getAsDouble();
            default -> s.has(board) ? s.get(board).getAsDouble() : 0;
        };
    }

    /** Your position on the board over your head, if the server has told us; 0 if not. */
    public static int myRank() {
        Player p = Minecraft.getInstance().player;
        Tag tag = p == null ? null : TAGS.get(p.getUUID());
        return tag == null || !Config.get().online.nametagBoard.equals(tag.board()) ? 0 : tag.rank();
    }

    private static JsonObject stats() {
        PlayerData d = Tracker.data();
        Ledger total = d.total;
        double bestDouble = 0;
        double bestDelete = 0;
        List<DropRecord> seen = new ArrayList<>(d.hallOfFame);
        seen.addAll(total.recent);
        for (DropRecord r : seen) {
            if (r.type == com.eldrit.archfein.core.DropType.DOUBLED) bestDouble = Math.max(bestDouble, r.coins);
            else bestDelete = Math.max(bestDelete, r.coins);
        }
        long dyes = total.items.values().stream().filter(i -> Dyes.isRareDye(i.name))
                .mapToLong(i -> i.doubledRolls + i.deletedRolls).sum();
        JsonObject body = new JsonObject();
        body.addProperty("doubled", total.doubled());
        body.addProperty("deleted", total.deleted());
        body.addProperty("gained", Math.max(0, total.gained()));
        body.addProperty("lost", Math.max(0, total.lost()));
        body.addProperty("net", total.net());
        body.addProperty("bestDouble", bestDouble);
        body.addProperty("bestDelete", bestDelete);
        body.addProperty("dyes", dyes);
        return body;
    }

    public static CompletableFuture<Void> setNametag(String board) {
        Config.get().online.nametagBoard = board;
        Config.save();
        String t = token;
        if (t == null) return CompletableFuture.completedFuture(null);
        JsonObject body = new JsonObject();
        body.addProperty("board", board);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) ASKED.remove(mc.player.getUUID());
        return ServerApi.post("/v1/nametag", t, body).thenAccept(j -> {
        });
    }

    public record Row(int rank, UUID uuid, String name, double value) {
    }

    public static CompletableFuture<List<Row>> leaderboard(String board) {
        return ServerApi.get("/v1/leaderboard/" + board + "?limit=50", null).thenApply(json -> {
            List<Row> rows = new ArrayList<>();
            for (JsonElement e : json.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                rows.add(new Row(o.get("rank").getAsInt(), UUID.fromString(o.get("uuid").getAsString()),
                        o.get("name").getAsString(), o.get("value").getAsDouble()));
            }
            return rows;
        });
    }

    // ---- Other players ---------------------------------------------------------------------------

    /** The server's line and style for this player, or null (not a mod user, or not fetched yet). */
    public static Tag tag(UUID uuid) {
        if (!Config.get().online.showOthers && !isMe(uuid)) return null;
        Tag t = TAGS.get(uuid);
        return t == null || t == Tag.NONE ? null : t;
    }

    private static boolean isMe(UUID uuid) {
        Player p = Minecraft.getInstance().player;
        return p != null && p.getUUID().equals(uuid);
    }

    /** Every client tick: send stats when due, and fetch lines for players nearby every two seconds. */
    public static void tick(Minecraft mc) {
        sendChangedStyle();
        long clock = System.currentTimeMillis();
        if (ServerApi.configured() && clock - vipsFetchedAt > VIPS_EVERY_MS) {
            vipsFetchedAt = clock;
            fetchChatVips();
        }
        if (statsDueAt != 0 && System.currentTimeMillis() >= statsDueAt) {
            statsDueAt = 0;
            pushStats();
        }
        if (++ticks % 40 != 0 || mc.level == null || !ServerApi.configured()) return;
        long now = System.currentTimeMillis();
        JsonArray wanted = new JsonArray();
        for (Player p : mc.level.players()) {
            UUID id = p.getUUID();
            if (id.version() != 4) continue;            // Hypixel's NPCs use made-up (version 2) ids
            Long at = ASKED.get(id);
            if (at != null && now - at < TAG_TTL_MS) continue;
            ASKED.put(id, now);
            wanted.add(id.toString());
            if (wanted.size() == 100) break;
        }
        if (wanted.isEmpty()) return;
        JsonObject body = new JsonObject();
        body.add("uuids", wanted);
        ServerApi.post("/v1/tags", null, body).thenAccept(json -> {
            List<UUID> answered = new ArrayList<>();
            for (JsonElement e : json.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                UUID id = UUID.fromString(o.get("uuid").getAsString());
                answered.add(id);
                VipNames.Style style = o.has("style") ? VipNames.Style.from(o.getAsJsonObject("style")) : null;
                TAGS.put(id, new Tag(o.get("name").getAsString(), o.get("board").getAsString(),
                        o.get("value").getAsDouble(), o.get("rank").getAsInt(), o.has("vip"), style));
            }
            for (JsonElement e : wanted) {
                UUID id = UUID.fromString(e.getAsString());
                if (!answered.contains(id)) TAGS.put(id, Tag.NONE);
            }
        }).exceptionally(e -> null);
    }

    // ---- VIP -------------------------------------------------------------------------------------

    /** Sends your style from the config (VIPs only). */
    public static CompletableFuture<Void> sendVipStyle() {
        String t = token;
        if (t == null || !vip) return CompletableFuture.failedFuture(new ServerApi.Failure(403, "VIP only"));
        JsonObject body = styleBody();
        sentStyle = body.toString();
        Minecraft mc = Minecraft.getInstance();
        UUID me = mc.player == null ? null : mc.player.getUUID();
        return ServerApi.post("/v1/vip/style", t, body).thenAccept(j -> {
            if (me != null) ASKED.remove(me);
        });
    }

    private static JsonObject styleBody() {
        Config.Online o = Config.get().online;
        JsonObject body = new JsonObject();
        body.addProperty("rank", o.vipRank);
        body.addProperty("rankColor", o.vipRankColors.getFirst());
        JsonArray rankColours = new JsonArray();
        o.vipRankColors.forEach(rankColours::add);
        body.add("rankColors", rankColours);
        body.addProperty("rankAnimation", o.vipRankAnimation);
        JsonArray colours = new JsonArray();
        o.vipColors.forEach(colours::add);
        body.add("nameColors", colours);
        body.addProperty("animation", o.vipAnimation);
        body.addProperty("speed", o.vipSpeed);
        body.addProperty("bold", o.vipBold);
        return body;
    }

    /** Every tick: a style you changed (in the menu or by command) goes to the server a moment after you stop. */
    private static void sendChangedStyle() {
        if (token == null || !vip) return;
        String now = styleBody().toString();
        if (now.equals(sentStyle)) return;
        long time = System.currentTimeMillis();
        if (!now.equals(pendingStyle)) {
            pendingStyle = now;
            pendingSince = time;
        } else if (time - pendingSince > 1_200) {
            sendVipStyle().exceptionally(e -> {
                Archfein.LOG.warn("Archfein couldn't save your name style: {}", reason(e));
                return null;
            });
        }
    }

    private static void fetchChatVips() {
        ServerApi.get("/v1/vips/styles", null).thenAccept(json -> {
            Map<String, Tag> fresh = new java.util.HashMap<>();
            for (JsonElement e : json.getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                String name = o.get("name").getAsString();
                fresh.put(name.toLowerCase(java.util.Locale.ROOT), new Tag(name, "none", 0, 0, true,
                        VipNames.Style.from(o.getAsJsonObject("style"))));
            }
            CHAT_VIPS.keySet().retainAll(fresh.keySet());
            CHAT_VIPS.putAll(fresh);
        }).exceptionally(e -> null);
    }

    /** The style to show {@code name} with, or null: yours from your settings, others' from the server. */
    public static VipNames.Style styleFor(String name) {
        if (name == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (vip && mc != null && mc.getUser() != null && name.equalsIgnoreCase(mc.getUser().getName())) {
            return VipNames.Style.fromConfig(Config.get().online);
        }
        Tag tag = CHAT_VIPS.get(name.toLowerCase(java.util.Locale.ROOT));
        if (tag != null) return tag.style();
        for (Tag t : TAGS.values()) {
            if (t.vip() && t.style() != null && name.equalsIgnoreCase(t.name())) return t.style();
        }
        return null;
    }

    /** Tests and the dev tour only: a VIP the server would have listed. */
    public static void putChatVip(String name, VipNames.Style style) {
        CHAT_VIPS.put(name.toLowerCase(java.util.Locale.ROOT), new Tag(name, "none", 0, 0, true, style));
    }

    /** The dev tour only: what the server would say about a player nearby. */
    public static void putTag(UUID uuid, Tag tag) {
        TAGS.put(uuid, tag);
    }

    /**
     * Every name that gets a style: the VIPs the server listed, VIPs nearby, and you if you're one (others only
     * with "show other players' lines" on).
     */
    public static List<String> allVipNames() {
        List<String> names = new ArrayList<>();
        if (Config.get().online.showOthers) {
            for (Tag t : CHAT_VIPS.values()) names.add(t.name());
            for (Tag t : TAGS.values()) if (t.vip() && t.style() != null && t.name() != null) names.add(t.name());
        }
        Minecraft mc = Minecraft.getInstance();
        if (vip && mc != null && mc.getUser() != null) names.add(mc.getUser().getName());
        return names;
    }

    /** Eldritt only (the server checks): give or take VIP. */
    public static CompletableFuture<String> setVip(String name, boolean give) {
        String t = token;
        if (t == null) return CompletableFuture.failedFuture(new ServerApi.Failure(401, "not signed in"));
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.addProperty("vip", give);
        return ServerApi.post("/v1/admin/vip", t, body).thenApply(j -> {
            String who = j.getAsJsonObject().get("name").getAsString();
            // Giving it to yourself counts at once (no need to sign in again).
            if (who.equalsIgnoreCase(Minecraft.getInstance().getUser().getName())) vip = give;
            return who;
        });
    }

    public static CompletableFuture<List<String>> vips() {
        String t = token;
        if (t == null) return CompletableFuture.failedFuture(new ServerApi.Failure(401, "not signed in"));
        return ServerApi.get("/v1/admin/vips", t).thenApply(j -> {
            List<String> names = new ArrayList<>();
            j.getAsJsonArray().forEach(e -> names.add(e.getAsString()));
            return names;
        });
    }

    private static void expired(Throwable e) {
        Throwable cause = e instanceof java.util.concurrent.CompletionException && e.getCause() != null ? e.getCause() : e;
        if (cause instanceof ServerApi.Failure f && f.status == 401) {
            token = null;
            status = "Session expired; signing in again on next join";
        }
    }

    public static String reason(Throwable e) {
        Throwable cause = e;
        while ((cause instanceof java.util.concurrent.CompletionException
                || cause instanceof java.util.concurrent.ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        String m = cause.getMessage();
        if (cause instanceof javax.net.ssl.SSLHandshakeException) return "server certificate doesn't match";
        if (cause instanceof java.net.ConnectException) return "can't reach the server";
        return m == null ? cause.getClass().getSimpleName() : m;
    }
}
