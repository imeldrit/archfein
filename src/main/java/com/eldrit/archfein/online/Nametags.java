package com.eldrit.archfein.online;

import com.eldrit.archfein.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * VIP names wherever a name is shown: every whole-word occurrence of a VIP's name becomes their styled name (the
 * first one, where it fits, with their rank); everything around it, like Hypixel's level, rank and icons, stays.
 * Also the leaderboard line, which {@code EntityRendererMixin} draws on its own line above a player's name.
 */
public final class Nametags {
    private Nametags() {
    }

    /** Which occurrences get the rank in front: by their order (0 = first) and where they start in the text. */
    @FunctionalInterface
    public interface RankAt {
        boolean test(int ordinal, int start);

        RankAt FIRST = (ordinal, start) -> ordinal == 0;
        RankAt NEVER = (ordinal, start) -> false;
    }

    /** A player's name as it's about to be drawn: styled, and the leaderboard line to draw above it (or null). */
    public record Drawn(Component name, Component line) {
    }

    /**
     * Called as Minecraft draws a player's name, after every other mod has changed it: the entity is looked up by
     * its id so nothing depends on render-state hooks other mods may run after.
     */
    public static Drawn forDrawing(int entityId, Component name) {
        Minecraft mc = Minecraft.getInstance();
        if (name == null || mc.level == null || !(mc.level.getEntity(entityId) instanceof Avatar avatar)) {
            return new Drawn(name, null);
        }
        UUID uuid = avatar.getUUID();
        String profileName = avatar instanceof Player player ? player.getGameProfile().name() : avatar.getScoreboardName();
        boolean me = isMe(uuid);
        Online.Tag tag = Online.tag(uuid);

        VipNames.Style own = me && Online.vip() ? VipNames.Style.fromConfig(Config.get().online)
                : tag != null && tag.vip() ? tag.style() : null;
        Component styled = styleNames(name, own, profileName, RankAt.FIRST);

        // Your own line follows your choice at once; others' come from the server.
        String board = me ? Config.get().online.nametagBoard : tag == null ? "none" : tag.board();
        Component line = null;
        if (tag != null && !"none".equals(board) && tag.rank() > 0 && board.equals(tag.board())) {
            line = VipNames.boardLine(board, tag.rank(), tag.value());
        }
        return new Drawn(styled, line);
    }

    /** A tab-list name, with every VIP name in it styled (Hypixel's entries are made-up, so this goes by name). */
    public static Component tabName(UUID uuid, String profileName, Component original) {
        if (original == null) return null;
        VipNames.Style own = null;
        if (isMe(uuid) && Online.vip()) {
            own = VipNames.Style.fromConfig(Config.get().online);
        } else {
            Online.Tag tag = Online.tag(uuid);
            if (tag != null && tag.vip()) own = tag.style();
        }
        return styleNames(original, own, profileName, RankAt.FIRST);
    }

    /** A scoreboard sidebar line (party lists, for one): VIP names styled, without ranks (lines are short). */
    public static Component sidebarLine(Component original) {
        return original == null ? null : styleNames(original, null, null, RankAt.NEVER);
    }

    /**
     * Every VIP name in {@code original} styled. {@code ownName}, if not null, is the player this text belongs to,
     * styled with {@code own} when given (their style may be known by id before the name list has them).
     */
    static Component styleNames(Component original, VipNames.Style own, String ownName, RankAt rankAt) {
        List<String> names = new ArrayList<>(Online.allVipNames());
        if (own != null && ownName != null) names.add(ownName);
        if (names.isEmpty()) return original;
        Function<String, VipNames.Style> lookup = name -> own != null && name.equalsIgnoreCase(ownName) ? own
                : Online.styleFor(name);
        return styleAll(original, names, lookup, rankAt);
    }

    private static boolean isMe(UUID uuid) {
        var player = Minecraft.getInstance().player;
        return player != null && player.getUUID().equals(uuid);
    }

    /** One name found in the text. */
    private record Match(int start, int end, String name, VipNames.Style style) {
    }

    /**
     * A rank tag of Hypixel's right before a name, like "[MVP++] " (letters and pluses only, so SkyBlock levels
     * like "[400] " never match; colour codes in it, as in Hypixel's team prefixes, are part of it). A VIP's own rank takes its place.
     */
    private static final java.util.regex.Pattern HYPIXEL_RANK = java.util.regex.Pattern.compile(
            "(?:\u00a7.)*\\[(?:\u00a7.)*[A-Z]+(?:\u00a7.|\\+)*\\](?:\u00a7.)* (?:\u00a7.)*$");

    /**
     * {@code original} with each whole-word occurrence of one of {@code names} replaced by that VIP's styled name.
     * The styled letters keep the click and hover of the plain name (Hypixel's profile link) and carry the name as
     * their insertion, so {@link ChatNames} knows which letters to animate. (Minecraft gives a player's whole
     * display name that insertion too, so it can't tell a name already styled: style each text once, fresh.) Returns {@code original} itself when nothing matched.
     */
    public static Component styleAll(Component original, List<String> names, Function<String, VipNames.Style> lookup,
                                     RankAt rankAt) {
        List<Style> styles = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        original.visit((s, text) -> {
            styles.add(s);
            texts.add(text);
            return Optional.empty();
        }, Style.EMPTY);
        String full = String.join("", texts);
        String lower = full.toLowerCase(Locale.ROOT);

        List<Match> matches = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String name : names) {
            if (name == null || name.isEmpty() || seen.contains(name.toLowerCase(Locale.ROOT))) continue;
            seen.add(name.toLowerCase(Locale.ROOT));
            String needle = name.toLowerCase(Locale.ROOT);
            VipNames.Style style = null;
            for (int at = lower.indexOf(needle); at >= 0; at = lower.indexOf(needle, at + 1)) {
                if (!isWord(lower, at, needle.length())) continue;
                if (style == null) style = lookup.apply(name);
                if (style == null) break;
                matches.add(new Match(at, at + needle.length(), name, style));
            }
        }
        if (matches.isEmpty()) return original;
        matches.sort(Comparator.comparingInt(Match::start));
        List<Match> kept = new ArrayList<>();
        for (Match m : matches) if (kept.isEmpty() || m.start() >= kept.getLast().end()) kept.add(m);

        // Which names get the rank, and where each replaced piece starts (earlier, when the rank replaces Hypixel's).
        boolean[] ranked = new boolean[kept.size()];
        int[] from = new int[kept.size()];
        for (int k = 0; k < kept.size(); k++) {
            Match m = kept.get(k);
            ranked[k] = rankAt.test(k, m.start());
            from[k] = m.start();
            if (ranked[k] && !m.style().rank().isBlank()) {
                int floor = k == 0 ? 0 : kept.get(k - 1).end();
                java.util.regex.Matcher hypixel = HYPIXEL_RANK.matcher(full.substring(Math.max(floor, m.start() - 32), m.start()));
                if (hypixel.find()) from[k] = Math.max(floor, m.start() - 32) + hypixel.start();
            }
        }

        long now = System.currentTimeMillis();
        MutableComponent out = Component.empty();
        int pos = 0;
        int next = 0;
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            Style style = styles.get(i);
            int start = pos;
            int to = pos + text.length();
            int cursor = start;
            while (cursor < to) {
                Match m = next < kept.size() ? kept.get(next) : null;
                if (m == null || from[next] >= to) {
                    out.append(Component.literal(text.substring(cursor - start)).withStyle(style));
                    break;
                }
                if (cursor < from[next]) {
                    out.append(Component.literal(text.substring(cursor - start, from[next] - start)).withStyle(style));
                    cursor = from[next];
                    continue;
                }
                if (cursor == from[next]) {
                    Style at = styleAt(styles, texts, m.start());
                    out.append(VipNames.styled(full.substring(m.start(), m.end()), m.style(), now, ranked[next])
                            .withStyle(s -> s.withClickEvent(at.getClickEvent()).withHoverEvent(at.getHoverEvent())
                                    .withInsertion(m.name())));
                }
                cursor = Math.min(m.end(), to);
                if (cursor >= m.end()) next++;
            }
            pos = to;
        }
        return out;
    }

    private static Style styleAt(List<Style> styles, List<String> texts, int at) {
        int pos = 0;
        for (int i = 0; i < texts.size(); i++) {
            pos += texts.get(i).length();
            if (at < pos) return styles.get(i);
        }
        return Style.EMPTY;
    }

    /** Where {@code name} appears in {@code text} as a whole word (any case), or -1. */
    static int findWord(String text, String name) {
        if (name == null || name.isEmpty()) return -1;
        String lower = text.toLowerCase(Locale.ROOT);
        String needle = name.toLowerCase(Locale.ROOT);
        for (int at = lower.indexOf(needle); at >= 0; at = lower.indexOf(needle, at + 1)) {
            if (isWord(lower, at, needle.length())) return at;
        }
        return -1;
    }

    /**
     * Whether the name at {@code at} stands alone. A colour code right before it counts as a gap: Hypixel's team
     * prefixes are old-style text ending in one, like "§8[§9400§8] §6" before the name.
     */
    private static boolean isWord(String text, int at, int length) {
        boolean afterCode = at >= 2 && text.charAt(at - 2) == '\u00a7';
        boolean startOk = at == 0 || afterCode || !isNameChar(text.charAt(at - 1));
        int end = at + length;
        return startOk && (end == text.length() || !isNameChar(text.charAt(end)));
    }

    private static boolean isNameChar(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }
}
