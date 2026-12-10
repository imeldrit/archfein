package com.eldrit.archfein.server;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * A VIP's name style, checked before it's stored: a short rank tag, a few colours and one animation. Anything
 * else is refused, so a style can't carry formatting codes, long text or anything other clients would choke on.
 */
final class VipStyle {
    static final Set<String> ANIMATIONS = Set.of("none", "gradient", "wave", "bounce", "cycle", "rainbow", "pulse", "shine",
            "sparkle", "flicker", "glitch");
    private static final Pattern COLOUR = Pattern.compile("#[0-9a-fA-F]{6}");
    /** Letters, digits, spaces and a few symbols; no § codes. */
    private static final Pattern RANK = Pattern.compile("[\\p{L}\\p{N} +\\-_!?.*♦✦★☆♥⚔☠✧❂✪]{0,16}");

    private VipStyle() {
    }

    /** The cleaned style as JSON, or throws with a reason. */
    static String clean(JsonObject in) {
        JsonObject out = new JsonObject();
        String rank = in.has("rank") ? in.get("rank").getAsString().strip() : "";
        if (!RANK.matcher(rank).matches()) throw new IllegalArgumentException("rank: up to 16 letters, digits or symbols");
        out.addProperty("rank", rank);
        JsonArray rankColours = colours(in, "rankColors");
        if (rankColours.isEmpty()) rankColours.add(colour(in.get("rankColor"), "#FFAA00"));
        out.addProperty("rankColor", rankColours.get(0).getAsString());
        out.add("rankColors", rankColours);
        out.addProperty("rankAnimation", animation(in, "rankAnimation"));

        JsonArray colours = colours(in, "nameColors");
        if (colours.isEmpty()) colours.add("#FF5555");
        out.add("nameColors", colours);

        out.addProperty("animation", animation(in, "animation"));
        double speed = in.has("speed") ? in.get("speed").getAsDouble() : 1.0;
        out.addProperty("speed", Math.clamp(speed, 0.25, 4.0));
        out.addProperty("bold", in.has("bold") && in.get("bold").getAsBoolean());
        return out.toString();
    }

    /** Up to 6 colours from an array (one colour is solid, more make a gradient). */
    private static JsonArray colours(JsonObject in, String key) {
        JsonArray colours = new JsonArray();
        if (in.has(key) && in.get(key).isJsonArray()) {
            for (JsonElement e : in.getAsJsonArray(key)) {
                if (colours.size() == 6) break;
                colours.add(colour(e, null));
            }
        }
        return colours;
    }

    private static String animation(JsonObject in, String key) {
        String animation = in.has(key) ? in.get(key).getAsString() : "none";
        if (!ANIMATIONS.contains(animation)) throw new IllegalArgumentException(key + ": one of " + ANIMATIONS);
        return animation;
    }

    private static String colour(JsonElement e, String fallback) {
        if (e != null && e.isJsonPrimitive() && COLOUR.matcher(e.getAsString()).matches()) return e.getAsString().toUpperCase();
        if (fallback != null) return fallback;
        throw new IllegalArgumentException("colours look like #RRGGBB");
    }
}
