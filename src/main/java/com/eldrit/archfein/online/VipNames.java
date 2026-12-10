package com.eldrit.archfein.online;

import com.eldrit.archfein.core.Fmt;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds the names other mod users see: a VIP's custom rank and animated name colours, and the leaderboard line
 * shown over a player's head. Rebuilt every frame, so animations move smoothly.
 */
public final class VipNames {
    /** Every animation, in the order the menu offers them ("gradient" is the old name for "none"). */
    public static final List<String> ANIMATIONS = List.of("none", "wave", "bounce", "cycle", "rainbow", "pulse", "shine",
            "sparkle", "flicker", "glitch", "gradient");

    /**
     * A VIP style as the server sends it (already checked there): the rank tag and the name each have their own
     * colours (one is a solid colour, more make a gradient) and their own animation.
     */
    public record Style(String rank, int[] rankColours, String rankAnimation, int[] colours, String animation,
                        double speed, boolean bold) {
        static Style from(JsonObject o) {
            int[] rankColours = colours(o, "rankColors");
            if (rankColours.length == 0) {
                rankColours = new int[]{o.has("rankColor") ? rgb(o.get("rankColor").getAsString()) : 0xFFAA00};
            }
            int[] colours = colours(o, "nameColors");
            if (colours.length == 0) colours = new int[]{0xFF5555};
            return new Style(o.has("rank") ? o.get("rank").getAsString() : "", rankColours,
                    o.has("rankAnimation") ? o.get("rankAnimation").getAsString() : "none", colours,
                    o.has("animation") ? o.get("animation").getAsString() : "none",
                    o.has("speed") ? o.get("speed").getAsDouble() : 1.0,
                    o.has("bold") && o.get("bold").getAsBoolean());
        }

        /** Your own style, straight from your settings (what the Name page edits). */
        public static Style fromConfig(com.eldrit.archfein.config.Config.Online o) {
            return new Style(o.vipRank == null ? "" : o.vipRank, hexes(o.vipRankColors), o.vipRankAnimation, hexes(o.vipColors),
                    o.vipAnimation, o.vipSpeed, o.vipBold);
        }

        private static int[] hexes(List<String> list) {
            int[] out = list == null ? new int[0] : list.stream().mapToInt(VipNames::rgb).toArray();
            return out.length == 0 ? new int[]{0xFF3B4E} : out;
        }

        private static int[] colours(JsonObject o, String key) {
            List<Integer> list = new ArrayList<>();
            if (o.has(key) && o.get(key).isJsonArray()) {
                for (JsonElement e : o.getAsJsonArray(key)) list.add(rgb(e.getAsString()));
            }
            return list.stream().mapToInt(Integer::intValue).toArray();
        }
    }

    /** What each animation looks like, for the menu. */
    public static String animationLabel(String animation, boolean longForm) {
        String[] l = switch (animation) {
            case "wave" -> new String[]{"Wave", "The colours flow along the letters."};
            case "bounce" -> new String[]{"Bounce", "The gradient slides back and forth."};
            case "cycle" -> new String[]{"Colour cycle", "All letters fade through your colours together."};
            case "rainbow" -> new String[]{"Rainbow", "Every colour, flowing (ignores your colours)."};
            case "pulse" -> new String[]{"Pulse", "Your gradient glows brighter and dimmer."};
            case "shine" -> new String[]{"Shine", "A white glint sweeps across."};
            case "sparkle" -> new String[]{"Sparkle", "Random letters twinkle white."};
            case "flicker" -> new String[]{"Flicker", "Letters flicker between your colours, like fire."};
            case "glitch" -> new String[]{"Glitch", "Your gradient, with letters scrambling now and then."};
            default -> new String[]{"Still", "Your colours as a still gradient."};
        };
        return longForm ? l[1] : l[0];
    }

    private VipNames() {
    }

    static int rgb(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return 0xFFFFFF;
        }
    }

    /** "[RANK] Name", each letter coloured by its part's colours and animation at {@code millis}. */
    public static MutableComponent styled(String name, Style s, long millis) {
        return styled(name, s, millis, true);
    }

    /** As above; without {@code withRank}, just the coloured name. */
    public static MutableComponent styled(String name, Style s, long millis, boolean withRank) {
        MutableComponent out = Component.empty();
        double t = millis / 1000.0 * s.speed();
        if (withRank && !s.rank().isBlank()) {
            String tag = "[" + s.rank() + "]";
            letters(out, tag, s.rankColours(), s.rankAnimation(), t, true, 7);
            out.append(Component.literal(" "));
        }
        letters(out, name, s.colours(), s.animation(), t, s.bold(), 0);
        return out;
    }

    private static void letters(MutableComponent out, String text, int[] colours, String animation, double t,
                                boolean bold, int seed) {
        int n = text.length();
        for (int i = 0; i < n; i++) {
            net.minecraft.network.chat.Style style = letter(net.minecraft.network.chat.Style.EMPTY, animation, colours, i, n, t,
                    bold, seed);
            out.append(Component.literal(String.valueOf(text.charAt(i))).withStyle(style));
        }
    }

    /**
     * Letter {@code i} of {@code n} at time {@code t}: {@code base} with the animation's colour (and, for glitch, now
     * and then scrambled). {@code seed} only varies the glitch between the rank and the name.
     */
    public static net.minecraft.network.chat.Style letter(net.minecraft.network.chat.Style base, String animation,
                                                          int[] colours, int i, int n, double t, boolean bold, int seed) {
        net.minecraft.network.chat.Style style = base.withColor(TextColor.fromRgb(colourAt(animation, colours, i, n, t)))
                .withBold(bold);
        if (animation.equals("glitch") && noise(i + seed, (long) (t * 9)) < 0.055) style = style.withObfuscated(true);
        return style;
    }

    /** The colour of letter {@code i} of {@code n} at time {@code t} (seconds, already scaled by speed). */
    public static int colourAt(String animation, int[] colours, int i, int n, double t) {
        double u = n <= 1 ? 0 : i / (double) (n - 1);
        return switch (animation) {
            case "wave" -> cyclic(colours, u * 0.8 - t * 0.45);
            case "bounce" -> gradient(colours, u * 0.55 + 0.45 * (0.5 + 0.5 * Math.sin(t * 1.8)));
            case "cycle" -> cyclic(colours, t * 0.4);
            case "rainbow" -> hsv((float) (((i * 0.07 + t * 0.35) % 1.0 + 1) % 1.0), 0.7f, 1f);
            case "pulse" -> mix(gradient(colours, u), 0xFFFFFF, (float) (0.25 + 0.25 * Math.sin(t * 4)));
            case "shine" -> {
                double pos = ((t * 0.7) % 1.6 - 0.3) * n;
                float k = (float) Math.max(0, 1 - Math.abs(i - pos) / 1.6);
                yield mix(gradient(colours, u), 0xFFFFFF, k * 0.85f);
            }
            case "sparkle" -> {
                double f = t * 5;
                long frame = (long) Math.floor(f);
                float k = noise(i, frame) < 0.14 ? (float) (1 - (f - frame)) : 0f;
                yield mix(gradient(colours, u), 0xFFFFFF, k * 0.9f);
            }
            case "flicker" -> {
                double f = t * 10;
                long frame = (long) Math.floor(f);
                double a = noise(i, frame);
                double b = noise(i, frame + 1);
                double v = a + (b - a) * (f - frame);
                yield mix(gradient(colours, v), 0x000000, (float) (0.25 * noise(i + 31, frame)));
            }
            default -> gradient(colours, u);
        };
    }

    /** A steady pseudo-random number in [0, 1) for a letter and a frame. */
    private static double noise(long i, long frame) {
        long h = (frame * 0x9E3779B97F4A7C15L) ^ (i * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (h >>> 11) / (double) (1L << 53);
    }

    /** The line over a player's head, e.g. "⚔ #3 Net +1.23B". */
    public static Component boardLine(String board, int rank, double value) {
        String label = label(board);
        String shown = switch (board) {
            case "net" -> Fmt.signedCoins(value);
            case "gained", "lost", "best_double", "best_delete" -> Fmt.coins(value);
            default -> Fmt.whole((long) value);
        };
        int valueColour = switch (board) {
            case "net" -> value >= 0 ? 0x5BE38A : 0xFF4D5E;
            case "gained", "doubled", "best_double" -> 0xFFC34D;
            case "lost", "deleted", "best_delete" -> 0xFF4D5E;
            default -> 0x55FFFF;
        };
        int rankColour = rank == 1 ? 0xFFD700 : rank == 2 ? 0xD8D8E0 : rank == 3 ? 0xE08A4A : 0xE0243A;
        return Component.empty()
                .append(Component.literal("⚔ ").withStyle(s -> s.withColor(TextColor.fromRgb(0xE0243A))))
                .append(Component.literal("#" + (rank > 0 ? Integer.toString(rank) : "?") + " ").withStyle(s -> s.withColor(TextColor.fromRgb(rankColour)).withBold(rank <= 3)))
                .append(Component.literal(label + " ").withStyle(s -> s.withColor(TextColor.fromRgb(0xB59EA0))))
                .append(Component.literal(shown).withStyle(s -> s.withColor(TextColor.fromRgb(valueColour))));
    }

    public static String label(String board) {
        return switch (board) {
            case "net" -> "Net";
            case "gained" -> "Gained";
            case "lost" -> "Lost";
            case "doubled" -> "Doubled";
            case "deleted" -> "Deleted";
            case "rolls" -> "Rolls";
            case "best_double" -> "Best double";
            case "best_delete" -> "Worst loss";
            case "dyes" -> "Dyes";
            default -> board.toLowerCase(Locale.ROOT);
        };
    }

    private static int gradient(int[] colours, double u) {
        if (colours.length == 1) return colours[0];
        double x = Math.clamp(u, 0, 1) * (colours.length - 1);
        int i = Math.min(colours.length - 2, (int) x);
        return mix(colours[i], colours[i + 1], (float) (x - i));
    }

    /** A gradient that wraps around, so a moving wave has no seam. */
    private static int cyclic(int[] colours, double u) {
        if (colours.length == 1) return colours[0];
        double x = ((u % 1) + 1) % 1 * colours.length;
        int i = (int) x % colours.length;
        return mix(colours[i], colours[(i + 1) % colours.length], (float) (x - Math.floor(x)));
    }

    private static int mix(int a, int b, float k) {
        k = Math.clamp(k, 0f, 1f);
        int r = Math.round(((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = Math.round(((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = Math.round((a & 255) * (1 - k) + (b & 255) * k);
        return (r << 16) | (g << 8) | bl;
    }

    private static int hsv(float h, float s, float v) {
        return java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
    }
}
