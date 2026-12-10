package com.eldrit.archfein.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/** Mojang's public APIs: proving who a player is, and looking up a name's UUID. */
class Mojang {
    record Profile(UUID uuid, String name) {
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    /**
     * Did this player's game really join our {@code serverId} just now? This is the same check Minecraft servers
     * use: only the owner of the account (with its access token) can make Mojang say yes.
     */
    Profile hasJoined(String name, String serverId) throws Exception {
        String url = "https://sessionserver.mojang.com/session/minecraft/hasJoined?username="
                + URLEncoder.encode(name, StandardCharsets.UTF_8) + "&serverId="
                + URLEncoder.encode(serverId, StandardCharsets.UTF_8);
        return profile(url);
    }

    /** The account currently called {@code name}, or null. */
    Profile byName(String name) throws Exception {
        return profile("https://api.mojang.com/users/profiles/minecraft/" + URLEncoder.encode(name, StandardCharsets.UTF_8));
    }

    Profile profile(String url) throws Exception {
        HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                .header("User-Agent", "Archfein-Server").GET().build(), HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200 || res.body().isBlank()) return null;
        JsonObject o = JsonParser.parseString(res.body()).getAsJsonObject();
        return new Profile(dashed(o.get("id").getAsString()), o.get("name").getAsString());
    }

    static UUID dashed(String id) {
        if (id.contains("-")) return UUID.fromString(id);
        return UUID.fromString(id.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
    }
}
