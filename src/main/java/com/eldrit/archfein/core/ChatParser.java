package com.eldrit.archfein.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the High Class Archfiend Helmet's chat lines. Feed it every plain-text system line in order; it returns
 * the drops they finish.
 *
 * <p>Two shapes of message:
 * <pre>
 * WOMP WOMP! You Just DELETED a &lt;item&gt;!
 * JACKPOT! You Just DOUBLED a &lt;item&gt;!
 * </pre>
 * (that is what Hypixel sends; the wiki's "Your High Class Archfiend Helmet just ..." wording is accepted too)
 * and the three-line dye announcement, which Hypixel shows for every player in the lobby:
 * <pre>
 * WOW! &lt;player&gt; found a &lt;dye&gt;!
 * An &lt;adjective&gt; 1/&lt;chance&gt; (&lt;percentage&gt;) chance! (+#  Magic Find)
 * Tragically|Miraculously, this item was DELETED|DOUBLED by their High Class Archfiend Helmet!
 * </pre>
 * A dye only counts when {@code <player>} is you (the caller's {@code isMe} test, which checks the name against
 * your UUID). The lines may arrive as one message or several; both work.
 *
 * <p>Only these lines count, never "RARE DROP!" lines: when a boss drops several items the helmet rolls just the
 * most valuable one, and that is the one its line names.
 *
 * <p>Both patterns are anchored at the start of the line, so a player typing the same words in chat (which
 * Hypixel prefixes with their rank and name) never counts.
 */
public final class ChatParser {
    static final Pattern HELMET = Pattern.compile(
            "^(?:WOMP WOMP!|JACKPOT!) (?:Your High Class Archfiend Helmet|You) (?i:just) ((?i:DELETED|DOUBLED)) (.+?)!?$");
    static final Pattern DYE_FOUND = Pattern.compile(
            "^WOW! (?:\\[[^\\]]+\\] )?([A-Za-z0-9_]{1,16}) found (.+?)!$");
    static final Pattern DYE_ODDS = Pattern.compile(
            "^An? [A-Za-z ]+? (1/[\\d,.]+[kKmMbB]?) \\(([^)]*)\\) chance!(?:\\s*\\(\\+([\\d,.]+)\\s+Magic Find\\))?.*$");
    static final Pattern DYE_FATE = Pattern.compile(
            "^(?:Tragically|Miraculously), this item was (DELETED|DOUBLED) by their High Class Archfiend Helmet!?$");

    /** Leading "3x " or trailing " x3" on an item. */
    private static final Pattern AMOUNT_PREFIX = Pattern.compile("^(\\d[\\d,]*)x (.+)$");
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile("^(.+?) x(\\d[\\d,]*)$");
    /** Hypixel's formatting codes, in case a caller passes formatted text. */
    private static final Pattern FORMATTING = Pattern.compile("§.");

    /** How long a dye announcement waits for its "Tragically/Miraculously" line. */
    static final long DYE_WINDOW_MS = 10_000;
    /**
     * The same drop reported twice this close together is one drop (a dye may get both the announcement and the
     * helmet's own line).
     */
    static final long DUPLICATE_WINDOW_MS = 2_500;

    private final Predicate<String> isMe;
    private final LongSupplier clock;

    private PendingDye pending;
    private HelmetDrop lastDrop;
    private long lastDropAt = Long.MIN_VALUE / 2;

    private record PendingDye(String player, String item, long at, String odds, String magicFind) {
    }

    /**
     * @param isMe  true when a player name from a dye announcement is the local player
     * @param clock milliseconds, for the dye window and duplicate check
     */
    public ChatParser(Predicate<String> isMe, LongSupplier clock) {
        this.isMe = isMe;
        this.clock = clock;
    }

    /** Reads one message (which may hold several lines) and returns the drops it completes. */
    public List<HelmetDrop> accept(String message) {
        List<HelmetDrop> drops = new ArrayList<>(1);
        if (message == null || message.isEmpty()) return drops;
        for (String line : message.split("\\R")) {
            HelmetDrop drop = line(clean(line));
            if (drop != null && !isDuplicate(drop)) drops.add(drop);
        }
        return drops;
    }

    private HelmetDrop line(String line) {
        if (line.isEmpty()) return null;
        long now = clock.getAsLong();
        if (pending != null && now - pending.at > DYE_WINDOW_MS) pending = null;

        Matcher m = HELMET.matcher(line);
        if (m.matches()) {
            Item item = item(m.group(2));
            return new HelmetDrop(type(m.group(1)), item.name, item.amount, isDye(item.name), null, null);
        }

        m = DYE_FOUND.matcher(line);
        if (m.matches()) {
            pending = new PendingDye(m.group(1), item(m.group(2)).name, now, null, null);
            return null;
        }

        if (pending != null) {
            m = DYE_ODDS.matcher(line);
            if (m.matches()) {
                pending = new PendingDye(pending.player, pending.item, pending.at,
                        m.group(1) + " (" + m.group(2) + ")", m.group(3));
                return null;
            }
            m = DYE_FATE.matcher(line);
            if (m.matches()) {
                PendingDye dye = pending;
                pending = null;
                if (!isMe.test(dye.player)) return null;
                return new HelmetDrop(type(m.group(1)), dye.item, 1, true, dye.odds, dye.magicFind);
            }
        }
        return null;
    }

    private boolean isDuplicate(HelmetDrop drop) {
        long now = clock.getAsLong();
        boolean same = lastDrop != null && lastDrop.type() == drop.type()
                && ItemNames.normalize(lastDrop.item()).equals(ItemNames.normalize(drop.item()))
                && now - lastDropAt <= DUPLICATE_WINDOW_MS;
        lastDrop = drop;
        lastDropAt = now;
        return same;
    }

    private static DropType type(String word) {
        return word.equalsIgnoreCase("DOUBLED") ? DropType.DOUBLED : DropType.DELETED;
    }

    static boolean isDye(String item) {
        return Dyes.isDye(item);
    }

    private record Item(String name, int amount) {
    }

    /** "a Judgement Core" → Judgement Core ×1; "3x Enchanted Bone" → Enchanted Bone ×3. */
    private static Item item(String raw) {
        String text = raw.trim();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith("a ")) text = text.substring(2);
        else if (lower.startsWith("an ")) text = text.substring(3);
        else if (lower.startsWith("the ")) text = text.substring(4);
        text = text.trim();

        int amount = 1;
        Matcher m = AMOUNT_PREFIX.matcher(text);
        if (m.matches()) {
            amount = parseAmount(m.group(1));
            text = m.group(2);
        } else {
            m = AMOUNT_SUFFIX.matcher(text);
            if (m.matches()) {
                text = m.group(1);
                amount = parseAmount(m.group(2));
            }
        }
        return new Item(text.trim(), amount);
    }

    private static int parseAmount(String digits) {
        try {
            return Math.max(1, Integer.parseInt(digits.replace(",", "")));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static String clean(String line) {
        return FORMATTING.matcher(line).replaceAll("").strip();
    }
}
