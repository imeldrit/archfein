package com.eldrit.archfein.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * The HTTP API, all JSON under /v1/:
 * <pre>
 * GET  /v1/challenge                 → {serverId}            start of login
 * POST /v1/login {name, serverId}    → {token, uuid, name, vip, admin}
 *                                      (the client first tells Mojang it joined serverId; we ask Mojang if it did)
 * POST /v1/stats {...}               store my stats and show me on the boards        (signed in)
 * POST /v1/stats/stop                take me off the boards                         (signed in)
 * POST /v1/nametag {board}           which board shows over my head, or "none"       (signed in)
 * GET  /v1/leaderboard/{board}?limit → [{rank, uuid, name, value}]
 * POST /v1/tags {uuids: [...]}       → nametag lines and VIP styles of those players
 * POST /v1/vip/style {...}           my name style                                  (VIP only)
 * POST /v1/admin/vip {name, vip}     grant or take VIP                              (ADMIN_UUID only)
 * GET  /v1/admin/vips                → names of every VIP                           (ADMIN_UUID only)
 * GET  /v1/vips/styles               → [{name, style}] every VIP with a style (for names in chat)
 * </pre>
 * Stats are what each player's mod reports; they can't be checked against Hypixel.
 */
final class Api implements HttpHandler {
    private static final Duration SESSION = Duration.ofDays(30);
    private static final Duration CHALLENGE = Duration.ofMinutes(2);
    private static final int MAX_BODY = 16 * 1024;
    private static final double MAX_COINS = 1e15;

    private final Db db;
    private final Mojang mojang;
    private final UUID admin;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Instant> challenges = new ConcurrentHashMap<>();
    private final Map<String, long[]> buckets = new ConcurrentHashMap<>();

    Api(Db db, Mojang mojang, UUID admin) {
        this.db = db;
        this.mojang = mojang;
        this.admin = admin;
    }

    /** A refusal with an HTTP status. */
    static final class Refused extends Exception {
        final int status;

        Refused(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        try {
            if (!allowed(ex)) throw new Refused(429, "slow down");
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            JsonElement result = switch (method + " " + path.replaceFirst("^/v1/leaderboard/.*", "/v1/leaderboard/*")) {
                case "GET /v1/challenge" -> challenge();
                case "POST /v1/login" -> login(body(ex));
                case "POST /v1/stats" -> stats(auth(ex), body(ex));
                case "POST /v1/stats/stop" -> stopSharing(auth(ex));
                case "POST /v1/nametag" -> nametag(auth(ex), body(ex));
                case "GET /v1/leaderboard/*" -> leaderboard(path.substring("/v1/leaderboard/".length()),
                        ex.getRequestURI().getQuery());
                case "POST /v1/tags" -> tags(body(ex));
                case "POST /v1/vip/style" -> vipStyle(auth(ex), body(ex));
                case "POST /v1/admin/vip" -> grantVip(auth(ex), body(ex));
                case "GET /v1/admin/vips" -> vips(auth(ex));
                case "GET /v1/vips/styles" -> vipStyles();
                default -> throw new Refused(404, "no such endpoint");
            };
            send(ex, 200, result);
        } catch (Refused r) {
            send(ex, r.status, error(r.getMessage()));
        } catch (IllegalArgumentException | IllegalStateException | NullPointerException | ClassCastException
                 | UnsupportedOperationException e) {
            send(ex, 400, error("bad request: " + e.getMessage()));
        } catch (Exception e) {
            Main.LOG.log(Level.WARNING, "request failed", e);
            send(ex, 500, error("server error"));
        } finally {
            ex.close();
        }
    }

    // ---- Login -----------------------------------------------------------------------------------

    private JsonElement challenge() {
        byte[] bytes = new byte[20];
        random.nextBytes(bytes);
        String id = HexFormat.of().formatHex(bytes);
        Instant now = Instant.now();
        challenges.values().removeIf(t -> t.isBefore(now));
        challenges.put(id, now.plus(CHALLENGE));
        JsonObject o = new JsonObject();
        o.addProperty("serverId", id);
        return o;
    }

    private JsonElement login(JsonObject in) throws Exception {
        String name = in.get("name").getAsString();
        String serverId = in.get("serverId").getAsString();
        Instant expires = challenges.remove(serverId);
        if (expires == null || expires.isBefore(Instant.now())) throw new Refused(401, "challenge expired");
        Mojang.Profile profile = mojang.hasJoined(name, serverId);
        if (profile == null) throw new Refused(401, "Mojang couldn't confirm this login");

        db.upsertPlayer(profile.uuid(), profile.name());
        // The admin is always a VIP (the one who gives VIP never has to give it to themselves).
        if (profile.uuid().equals(admin) && !db.isVip(admin)) db.setVip(admin, profile.name(), true, admin);
        byte[] token = new byte[32];
        random.nextBytes(token);
        db.saveSession(hash(token), profile.uuid(), Instant.now().plus(SESSION));

        JsonObject o = new JsonObject();
        o.addProperty("token", HexFormat.of().formatHex(token));
        o.addProperty("uuid", profile.uuid().toString());
        o.addProperty("name", profile.name());
        o.addProperty("vip", db.isVip(profile.uuid()));
        o.addProperty("admin", profile.uuid().equals(admin));
        return o;
    }

    private UUID auth(HttpExchange ex) throws Exception {
        String header = ex.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) throw new Refused(401, "sign in first");
        byte[] token;
        try {
            token = HexFormat.of().parseHex(header.substring(7).strip());
        } catch (IllegalArgumentException e) {
            throw new Refused(401, "bad token");
        }
        UUID owner = db.sessionOwner(hash(token));
        if (owner == null) throw new Refused(401, "session expired");
        return owner;
    }

    // ---- Stats and boards ------------------------------------------------------------------------

    private JsonElement stats(UUID me, JsonObject in) throws Exception {
        Db.Stats s = new Db.Stats(count(in, "doubled"), count(in, "deleted"), coins(in, "gained"), coins(in, "lost"),
                signedCoins(in, "net"), coins(in, "bestDouble"), coins(in, "bestDelete"), count(in, "dyes"));
        db.saveStats(me, s);
        return ok();
    }

    private JsonElement stopSharing(UUID me) throws Exception {
        db.stopSharing(me);
        return ok();
    }

    private JsonElement nametag(UUID me, JsonObject in) throws Exception {
        String board = in.get("board").getAsString();
        if (!board.equals("none") && !Db.BOARDS.containsKey(board)) throw new Refused(400, "unknown board");
        db.setNametagBoard(me, board);
        return ok();
    }

    private JsonElement leaderboard(String board, String query) throws Exception {
        if (!Db.BOARDS.containsKey(board)) throw new Refused(404, "unknown board");
        int limit = 50;
        if (query != null && query.startsWith("limit=")) limit = Math.clamp(Integer.parseInt(query.substring(6)), 1, 100);
        JsonArray out = new JsonArray();
        for (Db.Entry e : db.leaderboard(board, limit)) {
            JsonObject o = new JsonObject();
            o.addProperty("rank", e.rank());
            o.addProperty("uuid", e.uuid().toString());
            o.addProperty("name", e.name());
            o.addProperty("value", e.value());
            out.add(o);
        }
        return out;
    }

    private JsonElement tags(JsonObject in) throws Exception {
        List<UUID> uuids = new ArrayList<>();
        for (JsonElement e : in.getAsJsonArray("uuids")) {
            if (uuids.size() == 200) break;
            uuids.add(UUID.fromString(e.getAsString()));
        }
        JsonArray out = new JsonArray();
        if (uuids.isEmpty()) return out;
        for (Db.Tag t : db.tags(uuids)) {
            JsonObject o = new JsonObject();
            o.addProperty("uuid", t.uuid().toString());
            o.addProperty("name", t.name());
            o.addProperty("board", t.board());
            o.addProperty("value", t.value());
            o.addProperty("rank", t.rank());
            if (t.vip()) {
                o.addProperty("vip", true);
                if (t.style() != null) o.add("style", JsonParser.parseString(t.style()));
            }
            out.add(o);
        }
        return out;
    }

    // ---- VIP -------------------------------------------------------------------------------------

    private JsonElement vipStyle(UUID me, JsonObject in) throws Exception {
        if (!db.isVip(me)) throw new Refused(403, "VIP only");
        db.setVipStyle(me, VipStyle.clean(in));
        return ok();
    }

    /** Only the admin account (Eldritt, by UUID, proven through Mojang at login) can grant or take VIP. */
    private JsonElement grantVip(UUID me, JsonObject in) throws Exception {
        if (!me.equals(admin)) throw new Refused(403, "only the Archfein admin can give VIP");
        String name = in.get("name").getAsString();
        boolean vip = in.get("vip").getAsBoolean();
        Mojang.Profile target = mojang.byName(name);
        if (target == null) throw new Refused(404, "no Minecraft account called " + name);
        db.setVip(target.uuid(), target.name(), vip, me);
        Main.LOG.info((vip ? "VIP given to " : "VIP taken from ") + target.name());
        JsonObject o = new JsonObject();
        o.addProperty("name", target.name());
        o.addProperty("vip", vip);
        return o;
    }

    private JsonElement vips(UUID me) throws Exception {
        if (!me.equals(admin)) throw new Refused(403, "admin only");
        JsonArray out = new JsonArray();
        for (String n : db.vipNames()) out.add(n);
        return out;
    }

    /** Every VIP's name and style: public anyway (shown over their heads), and few. */
    private JsonElement vipStyles() throws Exception {
        JsonArray out = new JsonArray();
        for (Db.VipStyleRow row : db.vipStyles()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", row.name());
            o.add("style", JsonParser.parseString(row.style()));
            out.add(o);
        }
        return out;
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    /** 30 requests per 10 seconds per address. */
    private boolean allowed(HttpExchange ex) {
        String ip = ex.getRemoteAddress().getAddress().getHostAddress();
        long now = System.currentTimeMillis();
        long[] b = buckets.computeIfAbsent(ip, k -> new long[]{now, 0});
        synchronized (b) {
            if (now - b[0] > 10_000) {
                b[0] = now;
                b[1] = 0;
            }
            return ++b[1] <= 30;
        }
    }

    private static JsonObject body(HttpExchange ex) throws IOException, Refused {
        try (InputStream in = ex.getRequestBody()) {
            byte[] bytes = in.readNBytes(MAX_BODY + 1);
            if (bytes.length > MAX_BODY) throw new Refused(413, "too big");
            return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static long count(JsonObject in, String key) {
        long v = in.has(key) ? in.get(key).getAsLong() : 0;
        if (v < 0 || v > 1_000_000_000L) throw new IllegalArgumentException(key + " out of range");
        return v;
    }

    private static double coins(JsonObject in, String key) {
        double v = in.has(key) ? in.get(key).getAsDouble() : 0;
        if (!(v >= 0 && v <= MAX_COINS)) throw new IllegalArgumentException(key + " out of range");
        return v;
    }

    private static double signedCoins(JsonObject in, String key) {
        double v = in.has(key) ? in.get(key).getAsDouble() : 0;
        if (!(Math.abs(v) <= MAX_COINS)) throw new IllegalArgumentException(key + " out of range");
        return v;
    }

    static byte[] hash(byte[] token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonObject ok() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        return o;
    }

    private static JsonObject error(String message) {
        JsonObject o = new JsonObject();
        o.addProperty("error", message);
        return o;
    }

    private static void send(HttpExchange ex, int status, JsonElement body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
