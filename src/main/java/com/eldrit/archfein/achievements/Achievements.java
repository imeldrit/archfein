package com.eldrit.archfein.achievements;

import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Dyes;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.core.ItemNames;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.data.FindLedger;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.data.PlayerData;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** Every achievement and what unlocks it. Checked after each drop is recorded. */
public final class Achievements {
    public enum Tier {
        COMMON(0xFFB8B8B8), RARE(0xFF5599FF), EPIC(0xFFB05CFF), LEGENDARY(0xFFFFAA00), MYTHIC(0xFFFF4D6D),
        /** Above everything else, like Hypixel's own top rarity. Reserved for dyes, the rarest drops of all. */
        DIVINE(0xFF55FFFF);

        public final int color;

        Tier(int color) {
            this.color = color;
        }
    }

    /** A rare drop you found yourself (helmet or not), with its value when found. */
    public record FoundDrop(String item, int amount, double coins, boolean dye, String odds, long at) {
    }

    /**
     * What the check looks at: the player's data with the event already added, and the event: either a helmet roll
     * ({@code drop}, and the roll before it) or a drop you found ({@code found}).
     */
    public record Context(PlayerData data, DropRecord drop, DropRecord previous, long rareThreshold, FoundDrop found) {
        public Context(PlayerData data, DropRecord drop, DropRecord previous, long rareThreshold) {
            this(data, drop, previous, rareThreshold, null);
        }

        public static Context found(PlayerData data, FoundDrop found, long rareThreshold) {
            return new Context(data, null, null, rareThreshold, found);
        }

        boolean doubled() {
            return drop != null && drop.type == DropType.DOUBLED;
        }

        boolean deleted() {
            return drop != null && drop.type == DropType.DELETED;
        }

        boolean isFind() {
            return found != null;
        }

        long at() {
            return found != null ? found.at : drop.at;
        }
    }

    /**
     * @param icon     a vanilla item id (for the menu and pop-up)
     * @param goal     for counting achievements, the target; 0 otherwise
     * @param progress for counting achievements, how far along the player is
     */
    public record Achievement(String id, String title, String description, String icon, Tier tier,
                              Predicate<Context> unlocks, long goal, ToLongFunction<PlayerData> progress) {
        public boolean counted() {
            return goal > 0;
        }
    }

    /** Named drops that get their own pair of achievements, whatever their price. */
    public record RareItem(String key, String name, String icon, Tier tier, String doubledTitle, String deletedTitle,
                           String foundTitle, Predicate<String> matches) {
    }

    public static final List<RareItem> RARE_ITEMS = List.of(
            named("shattered_locket", "Shattered Locket", "heart_of_the_sea", "Mended Twice", "Truly Shattered", "Memento"),
            named("warden_heart", "Warden Heart", "echo_shard", "Two Hearts", "Heartless", "Heart of the Horror"),
            named("judgement_core", "Judgement Core", "end_crystal", "Final Judgement", "Judged", "Core Values"),
            named("end_stone_idol", "End Stone Idol", "end_stone", "Idol Worship", "False Idol", "Idolised"),
            named("overflux_capacitor", "Overflux Capacitor", "comparator", "Overflowing", "Short Circuit", "Power Surge"),
            named("scythe_blade", "Scythe Blade", "netherite_hoe", "Grim Harvest", "Dull Blade", "Reaper's Edge"),
            named("necrons_handle", "Necron's Handle", "stick", "Get a Grip", "Lost Grip", "Handle With Care"),
            named("giants_sword", "Giant's Sword", "iron_sword", Tier.MYTHIC, "Giant Slayer", "Felled by Giants", "Big Sword Energy"),
            named("dark_claymore", "Dark Claymore", "netherite_sword", Tier.MYTHIC, "Darkness Doubled", "Lights Out", "Into the Dark"),
            named("wither_shield", "Wither Shield", "shield", "Shields Up", "Shields Down", "Impenetrable"),
            named("shadow_warp", "Shadow Warp", "ender_pearl", "Warp Speed", "Warped Away", "Through the Shadows"),
            named("implosion", "Implosion", "tnt", "Chain Reaction", "Imploded", "Big Bang"),
            named("fifth_master_star", "Fifth Master Star", "nether_star", "Seeing Stars", "Falling Star", "Star Power"),
            named("burning_kuudra_core", "Burning Kuudra Core", "magma_cream", "Core Memory", "Burnt Out", "Kuudra's Heart"),
            named("enrager", "Enrager", "blaze_rod", "Enraged", "Calmed Down", "Seeing Red"),
            named("wheel_of_fate", "Wheel of Fate", "clock", Tier.MYTHIC, "Fortune's Favourite", "Fate Sealed", "Spin the Wheel"),
            named("shard_of_the_shredded", "Shard of the Shredded", "prismarine_shard", "Shredded Twice", "Shredded", "Shard Luck"),
            named("red_claw_egg", "Red Claw Egg", "turtle_egg", "Hatched Twice", "Scrambled", "Egg-cellent"),
            named("ever_regenerating_heart", "Ever Regenerating Heart", "heart_of_the_sea", "Regenerated",
                    "Never Regenerating", "Still Beating"),
            new RareItem("dye", "any found Dye", "red_dye", Tier.DIVINE, "Painted Twice", "Colourblind",
                    "Dyed in the Wool", Dyes::isRareDye));

    private static RareItem named(String key, String name, String icon, String doubled, String deleted,
                                  String found) {
        return named(key, name, icon, Tier.LEGENDARY, doubled, deleted, found);
    }

    private static RareItem named(String key, String name, String icon, Tier tier, String doubled, String deleted,
                                  String found) {
        String wanted = ItemNames.normalize(name);
        return new RareItem(key, name, icon, tier, doubled, deleted, found,
                item -> ItemNames.normalize(item).equals(wanted));
    }

    /** "1/100,000 (0.001%)" → 100000; "1/2.5m" → 2500000; 0 when there are no odds. */
    public static long oddsDenominator(String odds) {
        if (odds == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("1/([\\d,.]+)([kKmMbB]?)").matcher(odds);
        if (!m.find()) return 0;
        try {
            double n = Double.parseDouble(m.group(1).replace(",", ""));
            switch (m.group(2).toLowerCase(java.util.Locale.ROOT)) {
                case "k" -> n *= 1e3;
                case "m" -> n *= 1e6;
                case "b" -> n *= 1e9;
                default -> {
                }
            }
            return Math.round(n);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** How many different named rare items (not dyes) this player has ever had doubled. */
    static long distinctRaresDoubled(PlayerData d) {
        long n = 0;
        for (RareItem rare : RARE_ITEMS) {
            if (rare.key.equals("dye")) continue;
            for (Ledger.ItemTally t : d.total.items.values()) {
                if (t.doubledRolls > 0 && rare.matches.test(t.name)) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    /** Different found dyes this player has rolled, doubled or deleted. */
    static long distinctDyes(PlayerData d) {
        return d.total.items.values().stream()
                .filter(t -> Dyes.isRareDye(t.name) && t.doubledRolls + t.deletedRolls > 0).count();
    }

    static long dyesDoubled(PlayerData d) {
        return d.total.items.values().stream().filter(t -> Dyes.isRareDye(t.name)).mapToLong(t -> t.doubledRolls)
                .sum();
    }

    /** Achievements that care about one item: is this drop a named rare one? */
    public static boolean isNamedRare(String item) {
        for (RareItem rare : RARE_ITEMS) if (rare.matches.test(item)) return true;
        return false;
    }

    public static final List<Achievement> ALL = build();

    private static final long MEGA = 500_000_000L;

    private static List<Achievement> build() {
        List<Achievement> list = new ArrayList<>();
        list.add(simple("first_double", "Jackpot!", "Have your first drop doubled.", "gold_ingot", Tier.COMMON,
                Context::doubled));
        list.add(simple("first_delete", "Womp Womp", "Lose your first drop to the helmet.", "barrier", Tier.COMMON,
                Context::deleted));

        list.add(count("double_100", "Twice as Nice", "Have 100 drops doubled.", "gold_block", Tier.RARE,
                100, d -> d.total.doubled()));
        list.add(count("delete_100", "The Archfiend's Tithe", "Lose 100 drops.", "lava_bucket", Tier.RARE,
                100, d -> d.total.deleted()));
        list.add(count("double_1000", "Duplication Glitch", "Have 1,000 drops doubled.", "emerald_block", Tier.EPIC,
                1000, d -> d.total.doubled()));
        list.add(count("delete_1000", "Soul Contract", "Lose 1,000 drops.", "wither_skeleton_skull", Tier.EPIC,
                1000, d -> d.total.deleted()));

        list.add(count("streak_double_5", "Hot Streak", "5 doubles in a row.", "blaze_powder", Tier.RARE,
                5, d -> d.bestDoubleStreak));
        list.add(count("streak_delete_5", "Cursed", "5 deletions in a row.", "fermented_spider_eye", Tier.RARE,
                5, d -> d.bestDeleteStreak));
        list.add(count("streak_double_10", "Rigged", "10 doubles in a row.", "nether_star", Tier.LEGENDARY,
                10, d -> d.bestDoubleStreak));
        list.add(count("streak_delete_10", "Hexed", "10 deletions in a row.", "crying_obsidian", Tier.LEGENDARY,
                10, d -> d.bestDeleteStreak));

        list.add(new Achievement("rare_double", "High Roller", "Have a drop worth your rare threshold doubled.",
                "diamond", Tier.EPIC, c -> c.doubled() && c.drop.coins >= c.rareThreshold, 0, d -> 0));
        list.add(new Achievement("rare_delete", "Heartbreaker", "Lose a drop worth your rare threshold.",
                "redstone", Tier.EPIC, c -> c.deleted() && c.drop.coins >= c.rareThreshold, 0, d -> 0));
        list.add(simple("mega_double", "Generational Wealth", "Have a drop worth 500M+ doubled.", "totem_of_undying",
                Tier.MYTHIC, c -> c.doubled() && c.drop.coins >= MEGA));
        list.add(simple("mega_delete", "Generational Trauma", "Lose a drop worth 500M+.", "wither_rose",
                Tier.MYTHIC, c -> c.deleted() && c.drop.coins >= MEGA));

        for (RareItem rare : RARE_ITEMS) {
            list.add(simple("double_" + rare.key, rare.doubledTitle, "Have " + article(rare.name) + " doubled.",
                    rare.icon, rare.tier, c -> c.doubled() && rare.matches.test(c.drop.item)));
            list.add(simple("delete_" + rare.key, rare.deletedTitle, "Lose " + article(rare.name) + " to the helmet.",
                    rare.icon, rare.tier, c -> c.deleted() && rare.matches.test(c.drop.item)));
        }

        list.add(count("profit_100m", "In the Black", "Reach +100M net from the helmet.", "emerald", Tier.EPIC,
                100_000_000L, d -> Math.max(0, Math.round(d.total.net()))));
        list.add(count("profit_1b", "The Archfiend's Favourite", "Reach +1B net from the helmet.", "beacon",
                Tier.MYTHIC, 1_000_000_000L, d -> Math.max(0, Math.round(d.total.net()))));
        list.add(count("loss_100m", "In the Red", "Sink to -100M net from the helmet.", "red_dye", Tier.EPIC,
                100_000_000L, d -> Math.max(0, Math.round(-d.total.net()))));
        list.add(count("loss_1b", "Bankrupt by Design", "Sink to -1B net from the helmet.", "skeleton_skull",
                Tier.MYTHIC, 1_000_000_000L, d -> Math.max(0, Math.round(-d.total.net()))));

        // The most expensive drops.
        list.add(simple("double_100m", "Nine Figures", "Have a drop worth 100M+ doubled.", "diamond_block", Tier.EPIC,
                c -> c.doubled() && c.drop.coins >= 100_000_000L));
        list.add(simple("delete_100m", "Nine Figures, Zero Left", "Lose a drop worth 100M+.", "coal_block", Tier.EPIC,
                c -> c.deleted() && c.drop.coins >= 100_000_000L));
        list.add(simple("double_1b", "Billionaire's Coin Toss", "Have a drop worth 1B+ doubled.", "enchanted_golden_apple",
                Tier.MYTHIC, c -> c.doubled() && c.drop.coins >= 1_000_000_000L));
        list.add(simple("delete_1b", "The Billion Coin Mistake", "Lose a drop worth 1B+.", "dragon_egg", Tier.MYTHIC,
                c -> c.deleted() && c.drop.coins >= 1_000_000_000L));
        list.add(count("rare_collector", "Archfiend's Collection", "Have 5 different named rare drops doubled.",
                "ender_chest", Tier.MYTHIC, 5, Achievements::distinctRaresDoubled));

        // Dyes: the rarest of all.
        list.add(count("dye_double_3", "Dye Hard", "Have 3 found dyes doubled.", "magenta_dye", Tier.DIVINE, 3,
                Achievements::dyesDoubled));
        list.add(count("dye_collector", "Palette of the Damned", "Roll 5 different found dyes.", "lime_dye",
                Tier.DIVINE, 5, Achievements::distinctDyes));
        list.add(simple("dye_million", "Against All Odds", "Roll a dye with 1 in a million odds or worse.",
                "light_blue_dye", Tier.DIVINE, c -> c.drop != null && c.drop.dye && oddsDenominator(c.drop.odds) >= 1_000_000L));

        // Lifetime totals (gross, not net).
        list.add(count("gained_1b", "Doubled Down", "Gain 1B coins in doubled drops, all time.", "gold_block",
                Tier.LEGENDARY, 1_000_000_000L, d -> Math.round(d.total.gained())));
        list.add(count("gained_10b", "The House Loses", "Gain 10B coins in doubled drops, all time.", "beacon",
                Tier.MYTHIC, 10_000_000_000L, d -> Math.round(d.total.gained())));
        list.add(count("lost_1b", "Paid in Full", "Lose 1B coins to the helmet, all time.", "anvil", Tier.LEGENDARY,
                1_000_000_000L, d -> Math.round(d.total.lost())));
        list.add(count("lost_10b", "The House Always Wins", "Lose 10B coins to the helmet, all time.",
                "wither_skeleton_skull", Tier.MYTHIC, 10_000_000_000L, d -> Math.round(d.total.lost())));
        list.add(count("rolls_10000", "Addicted", "Roll the helmet 10,000 times.", "experience_bottle", Tier.MYTHIC,
                10_000, d -> d.total.doubled() + d.total.deleted()));

        foundAchievements(list);

        list.add(simple("redemption", "Redemption", "Have an item doubled right after losing one of it.",
                "golden_apple", Tier.RARE, c -> c.doubled() && sameItemAsBefore(c, DropType.DELETED)));
        list.add(simple("karma", "Instant Karma", "Lose an item right after it was doubled.", "poisonous_potato",
                Tier.RARE, c -> c.deleted() && sameItemAsBefore(c, DropType.DOUBLED)));
        list.add(simple("balanced", "Perfectly Balanced", "Exactly as many doubles as deletions, after 100+ drops.",
                "clock", Tier.EPIC, c -> {
                    Ledger t = c.data.total;
                    return t.doubled() + t.deleted() >= 100 && t.doubled() == t.deleted();
                }));
        return List.copyOf(list);
    }

    /**
     * Achievements for drops you find yourself. None of them needs the helmet: every RARE DROP / RNGesus / pet drop
     * and every dye you find counts, whatever you're wearing.
     */
    private static void foundAchievements(List<Achievement> list) {
        list.add(simple("found_10m", "Lucky Find", "Find a drop worth 10M+ yourself.", "gold_nugget", Tier.RARE,
                c -> c.isFind() && c.found.coins >= 10_000_000L));
        list.add(simple("found_rare", "Rare Find", "Find a drop worth your rare threshold yourself.", "diamond",
                Tier.EPIC, c -> c.isFind() && c.found.coins >= c.rareThreshold));
        list.add(simple("found_100m", "Nine-Figure Find", "Find a drop worth 100M+ yourself.", "diamond_block",
                Tier.LEGENDARY, c -> c.isFind() && c.found.coins >= 100_000_000L));
        list.add(simple("found_1b", "Billion-Coin Drop", "Find a drop worth 1B+ yourself.", "enchanted_golden_apple",
                Tier.MYTHIC, c -> c.isFind() && c.found.coins >= 1_000_000_000L));

        list.add(count("found_drops_100", "Magic Finder", "Find 100 rare drops.", "rabbit_foot", Tier.RARE, 100,
                d -> d.found.drops));
        list.add(count("found_drops_1000", "RNGesus's Chosen", "Find 1,000 rare drops.", "nether_star", Tier.EPIC,
                1000, d -> d.found.drops));
        list.add(count("found_value_1b", "Treasure Hunter", "Find 1B coins worth of rare drops, all time.",
                "gold_block", Tier.LEGENDARY, 1_000_000_000L, d -> Math.round(d.found.value)));
        list.add(count("found_value_10b", "Dragon's Hoard", "Find 10B coins worth of rare drops, all time.",
                "dragon_head", Tier.MYTHIC, 10_000_000_000L, d -> Math.round(d.found.value)));

        for (RareItem rare : RARE_ITEMS) {
            list.add(simple("found_" + rare.key, rare.foundTitle, "Find " + article(rare.name) + " yourself.",
                    rare.icon, rare.tier, c -> c.isFind() && rare.matches.test(c.found.item)));
        }
        list.add(count("found_collector", "Hoarder", "Find 5 different named rare drops yourself.", "chest",
                Tier.MYTHIC, 5, Achievements::distinctRaresFound));
        list.add(count("found_dyes_3", "Living Colour", "Find 3 dyes yourself.", "pink_dye", Tier.DIVINE, 3,
                d -> d.found.items.values().stream().filter(t -> Dyes.isRareDye(t.name)).mapToLong(t -> t.count)
                        .sum()));
        list.add(simple("found_dye_million", "One in a Million", "Find a dye with 1 in a million odds or worse.",
                "cyan_dye", Tier.DIVINE,
                c -> c.isFind() && c.found.dye && oddsDenominator(c.found.odds) >= 1_000_000L));
    }

    /** Different named rare items (not dyes) this player has found. */
    static long distinctRaresFound(PlayerData d) {
        long n = 0;
        for (RareItem rare : RARE_ITEMS) {
            if (rare.key.equals("dye")) continue;
            for (FindLedger.Tally t : d.found.items.values()) {
                if (rare.matches.test(t.name)) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    private static boolean sameItemAsBefore(Context c, DropType previousType) {
        return c.previous != null && c.previous.type == previousType
                && ItemNames.normalize(c.previous.item).equals(ItemNames.normalize(c.drop.item));
    }

    private static String article(String name) {
        if (name.startsWith("any ")) return name;
        return (Set.of('A', 'E', 'I', 'O', 'U').contains(name.charAt(0)) ? "an " : "a ") + name;
    }

    private static Achievement simple(String id, String title, String description, String icon, Tier tier,
                                      Predicate<Context> unlocks) {
        return new Achievement(id, title, description, icon, tier, unlocks, 0, d -> 0);
    }

    private static Achievement count(String id, String title, String description, String icon, Tier tier, long goal,
                                     ToLongFunction<PlayerData> progress) {
        return new Achievement(id, title, description, icon, tier, c -> progress.applyAsLong(c.data) >= goal, goal,
                progress);
    }

    /** Unlocks (records in {@code data}) and returns every achievement this drop earns that wasn't held yet. */
    public static List<Achievement> check(Context context) {
        List<Achievement> unlocked = new ArrayList<>();
        for (Achievement a : ALL) {
            if (context.data.achievements.containsKey(a.id)) continue;
            if (a.unlocks.test(context)) {
                context.data.achievements.put(a.id, context.at());
                unlocked.add(a);
            }
        }
        return unlocked;
    }

    /** Description with the threshold filled in, for the two threshold achievements. */
    public static String describe(Achievement a, long rareThreshold) {
        return a.description.replace("your rare threshold", Fmt.coins(rareThreshold) + "+");
    }

    public static Achievement byId(String id) {
        for (Achievement a : ALL) if (a.id.equals(id)) return a;
        return null;
    }
}
