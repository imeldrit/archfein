package com.eldrit.archfein.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the drops you find yourself, helmet or not: the lines Hypixel sends when something rare drops for you.
 * <pre>
 * RARE DROP! Enchanted Book (+250 ✯ Magic Find)
 * CRAZY RARE DROP! (Overflux Capacitor) (+273% ✯ Magic Find)
 * PRAY TO RNGESUS DROP! Judgement Core
 * PET DROP! Ender Dragon
 * WOW! &lt;you&gt; found a Celeste Dye!
 * An Amazing 1/100,000 (0.001%) chance! (+300 Magic Find)
 * </pre>
 * Any all-caps headline ending in "DROP!" or "REWARD!" counts, so new rarity words still work. A "found" line only
 * counts when the player in it is you ({@code isMe}); dye odds on the next line are kept with the dye.
 *
 * <p>Anchored at the start of the line like the helmet parser, so a player typing it in chat never counts.
 */
public final class FindParser {
    /** One drop you found. {@code odds} is only known for announced finds such as dyes. */
    public record Find(String item, int amount, boolean dye, String odds, String magicFind) {
    }

    static final Pattern HEADLINE = Pattern.compile("^((?:[A-Z]+ ){0,4}(?:DROP|REWARD))! (.+)$");
    static final Pattern WOW = Pattern.compile("^WOW! (?:\\[[^\\]]+\\] )?([A-Za-z0-9_]{1,16}) found (.+?)!$");
    /** Somebody else's reward announced to the party: "<player> found X ..." inside a REWARD! line. */
    private static final Pattern SOMEONE_FOUND = Pattern.compile(
            "^(?:\\[[^\\]]+\\] )?([A-Za-z0-9_]{1,16}) (?:found|obtained|received) (.+?)(?: in .*| from .*)?!?$");
    private static final Pattern MAGIC_FIND = Pattern.compile(
            "\\s*\\(\\+([\\d,.]+)%?\\s*(?:✯\\s*)?Magic Find\\)\\s*!?$");
    private static final Pattern AMOUNT_PREFIX = Pattern.compile("^(\\d[\\d,]*)x (.+)$");
    private static final Pattern AMOUNT_SUFFIX = Pattern.compile("^(.+?) x(\\d[\\d,]*)$");
    private static final Pattern FORMATTING = Pattern.compile("§.");

    /** How long a found dye waits for its odds line before it's counted without them. */
    static final long ODDS_WINDOW_MS = 1_500;

    private final Predicate<String> isMe;
    private final LongSupplier clock;
    private Find pending;
    private long pendingAt;

    public FindParser(Predicate<String> isMe, LongSupplier clock) {
        this.isMe = isMe;
        this.clock = clock;
    }

    /** Reads one message (which may hold several lines) and returns the finds it completes. */
    public List<Find> accept(String message) {
        List<Find> finds = new ArrayList<>(1);
        if (message == null || message.isEmpty()) return finds;
        for (String raw : message.split("\\R")) line(FORMATTING.matcher(raw).replaceAll("").strip(), finds);
        return finds;
    }

    /** A found item still waiting for its odds line, once the wait is over. Call every tick. */
    public Find flush() {
        if (pending == null || clock.getAsLong() - pendingAt < ODDS_WINDOW_MS) return null;
        Find done = pending;
        pending = null;
        return done;
    }

    private void line(String line, List<Find> out) {
        if (line.isEmpty()) return;
        if (pending != null) {
            Matcher odds = ChatParser.DYE_ODDS.matcher(line);
            Find waiting = pending;
            pending = null;
            if (odds.matches()) {
                out.add(new Find(waiting.item, waiting.amount, waiting.dye, odds.group(1) + " (" + odds.group(2) + ")",
                        odds.group(3)));
                return;
            }
            out.add(waiting);
        }

        Matcher m = WOW.matcher(line);
        if (m.matches()) {
            if (!isMe.test(m.group(1)) && !m.group(1).equals("You")) return;
            Item item = item(m.group(2));
            pending = new Find(item.name, item.amount, Dyes.isDye(item.name), null, null);
            pendingAt = clock.getAsLong();
            return;
        }

        m = HEADLINE.matcher(line);
        if (!m.matches()) return;
        String body = m.group(2).strip();
        String magicFind = null;
        Matcher mf = MAGIC_FIND.matcher(body);
        if (mf.find()) {
            magicFind = mf.group(1);
            body = body.substring(0, mf.start()).strip();
        }
        Matcher someone = SOMEONE_FOUND.matcher(body);
        if (someone.matches()) {
            if (!someone.group(1).equals("You") && !isMe.test(someone.group(1))) return;
            body = someone.group(2);
        }
        if (body.startsWith("(") && body.endsWith(")")) body = body.substring(1, body.length() - 1).strip();
        if (body.endsWith("!")) body = body.substring(0, body.length() - 1).strip();
        Item item = item(body);
        if (item.name.isEmpty()) return;
        out.add(new Find(item.name, item.amount, Dyes.isDye(item.name), null, magicFind));
    }

    private record Item(String name, int amount) {
    }

    private static Item item(String raw) {
        String text = raw.strip();
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.startsWith("a ")) text = text.substring(2);
        else if (lower.startsWith("an ")) text = text.substring(3);
        else if (lower.startsWith("the ")) text = text.substring(4);
        text = text.strip();
        int amount = 1;
        Matcher m = AMOUNT_PREFIX.matcher(text);
        if (m.matches()) {
            amount = parse(m.group(1));
            text = m.group(2);
        } else {
            m = AMOUNT_SUFFIX.matcher(text);
            if (m.matches()) {
                text = m.group(1);
                amount = parse(m.group(2));
            }
        }
        return new Item(text.strip(), amount);
    }

    private static int parse(String digits) {
        try {
            return Math.max(1, Integer.parseInt(digits.replace(",", "")));
        } catch (NumberFormatException e) {
            return 1;
        }
    }
}
