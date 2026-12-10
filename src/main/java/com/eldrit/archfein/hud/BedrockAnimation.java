package com.eldrit.archfein.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A Blockbench (Bedrock format) animation: per bone, rotation / position / scale keyframes, sampled at any time
 * with Blockbench's own linear, step and Catmull-Rom interpolation. Only plain numbers are read (no Molang).
 */
public final class BedrockAnimation {
    public final float length;
    private final Map<String, Channel> channels;

    private BedrockAnimation(float length, Map<String, Channel> channels) {
        this.length = length;
        this.channels = channels;
    }

    /** The value of {@code bone}'s {@code channel} at {@code seconds}, or {@code fallback} if it isn't animated. */
    public Vector3f sample(String bone, String channel, float seconds, Vector3f fallback) {
        Channel c = channels.get(bone + "/" + channel);
        return c == null ? new Vector3f(fallback) : c.sample(seconds);
    }

    public static BedrockAnimation read(InputStream in) throws IOException {
        try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            JsonObject animations = root.getAsJsonObject("animations");
            if (animations == null || animations.isEmpty()) throw new IOException("no animations in the file");
            JsonObject animation = animations.entrySet().iterator().next().getValue().getAsJsonObject();
            float length = animation.has("animation_length") ? animation.get("animation_length").getAsFloat() : 0;
            Map<String, Channel> channels = new HashMap<>();
            JsonObject bones = animation.getAsJsonObject("bones");
            if (bones != null) {
                for (var bone : bones.entrySet()) {
                    for (var channel : bone.getValue().getAsJsonObject().entrySet()) {
                        Channel parsed = Channel.parse(channel.getValue());
                        if (parsed != null) channels.put(bone.getKey() + "/" + channel.getKey(), parsed);
                    }
                }
            }
            return new BedrockAnimation(length, channels);
        } catch (IllegalStateException | UnsupportedOperationException | NumberFormatException e) {
            throw new IOException("not a Blockbench animation: " + e.getMessage(), e);
        }
    }

    private record Key(float time, Vector3f pre, Vector3f post, String mode) {
    }

    private record Channel(List<Key> keys) {
        static Channel parse(JsonElement json) {
            List<Key> keys = new ArrayList<>();
            if (json.isJsonArray() || json.isJsonPrimitive()) {
                Vector3f v = vector(json);
                keys.add(new Key(0, v, v, "linear"));
            } else {
                for (var entry : json.getAsJsonObject().entrySet()) {
                    float time = Float.parseFloat(entry.getKey());
                    JsonElement value = entry.getValue();
                    if (value.isJsonObject()) {
                        JsonObject o = value.getAsJsonObject();
                        Vector3f post = vector(o.has("post") ? o.get("post") : o.get("pre"));
                        Vector3f pre = o.has("pre") ? vector(o.get("pre")) : post;
                        String mode = o.has("lerp_mode") ? o.get("lerp_mode").getAsString() : "linear";
                        keys.add(new Key(time, pre, post, mode));
                    } else {
                        Vector3f v = vector(value);
                        keys.add(new Key(time, v, v, "linear"));
                    }
                }
            }
            keys.sort((a, b) -> Float.compare(a.time, b.time));
            return keys.isEmpty() ? null : new Channel(keys);
        }

        static Vector3f vector(JsonElement json) {
            if (json.isJsonPrimitive()) {
                float f = json.getAsFloat();
                return new Vector3f(f, f, f);
            }
            JsonArray a = json.getAsJsonArray();
            return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
        }

        Vector3f sample(float t) {
            if (t <= keys.getFirst().time) return new Vector3f(keys.getFirst().pre);
            if (t >= keys.getLast().time) return new Vector3f(keys.getLast().post);
            int i = 0;
            while (keys.get(i + 1).time < t) i++;
            Key a = keys.get(i);
            Key b = keys.get(i + 1);
            float u = (t - a.time) / (b.time - a.time);
            if (a.mode.equals("step")) return new Vector3f(a.post);
            if (a.mode.equals("catmullrom") || b.mode.equals("catmullrom")) {
                Vector3f before = i > 0 ? keys.get(i - 1).post : a.post;
                Vector3f after = i + 2 < keys.size() ? keys.get(i + 2).pre : b.pre;
                return new Vector3f(
                        catmullRom(before.x, a.post.x, b.pre.x, after.x, u),
                        catmullRom(before.y, a.post.y, b.pre.y, after.y, u),
                        catmullRom(before.z, a.post.z, b.pre.z, after.z, u));
            }
            return new Vector3f(a.post).lerp(b.pre, u);
        }

        static float catmullRom(float p0, float p1, float p2, float p3, float u) {
            float u2 = u * u;
            float u3 = u2 * u;
            return 0.5f * (2 * p1 + (p2 - p0) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u2 + (3 * p1 - p0 - 3 * p2 + p3) * u3);
        }
    }
}
