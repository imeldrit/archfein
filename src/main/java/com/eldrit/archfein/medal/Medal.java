package com.eldrit.archfein.medal;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.achievements.Achievements;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.data.DropRecord;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Auto-clips with Medal.tv, the way Skyblock Overhaul does: when the helmet doubles or deletes a drop worth
 * clipping, the mod asks the Medal app running on this PC (its local API on port 12665) to save the last
 * seconds as a clip, titled with the item and how many times that has happened, e.g.
 * {@code JACKPOT! Warden Heart #3 (+38.2M)}.
 *
 * <p>Medal only accepts requests that carry a developer public key ("pub_..."), which Medal hands out through
 * a form on its developer pages. Each player pastes their own with {@code /archfein medal key <key>}; it is
 * stored only in their local settings file.
 */
public final class Medal {
    private static final URI INVOKE = URI.create("http://localhost:12665/api/v1/event/invoke");
    private static final String PREFIX = "§4§l⚔ §cArchfein §8» §7";

    /** Medal groups clips by event id; one per kind of moment. */
    private static final String EVENT_DOUBLED = "1";
    private static final String EVENT_DELETED = "2";
    private static final String EVENT_DYE_DOUBLED = "3";
    private static final String EVENT_DYE_DELETED = "4";

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    private Medal() {
    }

    /** Should this drop be clipped, given the settings? */
    public static boolean wants(DropRecord drop) {
        Config.Medal medal = Config.get().medal;
        if (!medal.enabled || medal.publicKey.isBlank()) return false;
        if (drop.type == DropType.DOUBLED && !medal.clipDoubled) return false;
        if (drop.type == DropType.DELETED && !medal.clipDeleted) return false;
        if (medal.everyDrop) return true;
        return drop.coins >= Config.get().rareThreshold || Achievements.isNamedRare(drop.item);
    }

    /**
     * The clip's title: what happened, the item and which time this is (counted per item and outcome, all
     * time), plus the coins. "JACKPOT! Warden Heart #3 (+38.2M)".
     */
    public static String title(DropRecord drop, long number) {
        boolean doubled = drop.type == DropType.DOUBLED;
        String value = drop.priced ? " (" + (doubled ? "+" : "-") + Fmt.coins(drop.coins) + ")" : "";
        String amount = drop.amount > 1 ? " x" + drop.amount : "";
        return (doubled ? "JACKPOT! " : "WOMP WOMP! ") + drop.item + amount + " #" + number + value;
    }

    /** Clips a drop if the settings want it. {@code number} is this item's count for this outcome, this one included. */
    public static void clip(DropRecord drop, long number) {
        if (!wants(drop)) return;
        String event = drop.dye
                ? (drop.type == DropType.DOUBLED ? EVENT_DYE_DOUBLED : EVENT_DYE_DELETED)
                : (drop.type == DropType.DOUBLED ? EVENT_DOUBLED : EVENT_DELETED);
        send(event, title(drop, number), false);
    }

    /** /archfein medal test: always sends (if a key is set) and reports the outcome either way. */
    public static void test(DropType type) {
        Config.Medal medal = Config.get().medal;
        if (medal.publicKey.isBlank()) {
            say("§cNo Medal key yet. Get one from Medal (developer auto-clipping form), then /af medal key <key>.");
            return;
        }
        DropRecord sample = new DropRecord();
        sample.type = type;
        sample.item = "Test Clip";
        send(type == DropType.DOUBLED ? EVENT_DOUBLED : EVENT_DELETED, title(sample, 1) + " [test]", true);
    }

    static String body(String eventId, String eventName, int seconds, int delayMs) {
        JsonObject body = new JsonObject();
        body.addProperty("eventId", eventId);
        body.addProperty("eventName", eventName);
        JsonArray actions = new JsonArray();
        actions.add("SaveClip");
        body.add("triggerActions", actions);
        JsonObject options = new JsonObject();
        options.addProperty("duration", seconds);
        options.addProperty("captureDelayMs", delayMs);
        body.add("clipOptions", options);
        return body.toString();
    }

    private static void send(String eventId, String eventName, boolean reportSuccess) {
        Config.Medal medal = Config.get().medal;
        HttpRequest request = HttpRequest.newBuilder(INVOKE)
                .timeout(Duration.ofSeconds(3))
                .header("Content-Type", "application/json; charset=utf-8")
                .header("publicKey", medal.publicKey.strip())
                .POST(HttpRequest.BodyPublishers.ofString(body(eventId, eventName, medal.seconds, medal.delayMs),
                        StandardCharsets.UTF_8))
                .build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, error) -> {
            if (error != null) {
                Archfein.LOG.warn("Medal clip failed for {}", eventName, error);
                onGameThread(Medal::say, "§cCouldn't clip: is Medal running?");
                return;
            }
            if (response.statusCode() == 200) {
                if (reportSuccess || Config.get().chatValue) onGameThread(Medal::say, "§aClipping §f" + eventName);
                return;
            }
            String reason = reason(response.body());
            Archfein.LOG.warn("Medal refused clip {}: HTTP {} {}", eventName, response.statusCode(), reason);
            onGameThread(Medal::say, "§cMedal refused the clip: " + reason);
        });
    }

    /** Medal's own words for a refusal ("Invalid publicKey."), or the status code. */
    private static String reason(String body) {
        try {
            JsonObject json = JsonParser.parseString(body).getAsJsonObject();
            if (json.has("message")) return json.get("message").getAsString();
        } catch (RuntimeException ignored) {
            // not JSON
        }
        return "unexpected answer";
    }

    private static void onGameThread(Consumer<String> action, String text) {
        Minecraft.getInstance().execute(() -> action.accept(text));
    }

    private static void say(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendSystemMessage(Component.literal(PREFIX + text));
    }
}
