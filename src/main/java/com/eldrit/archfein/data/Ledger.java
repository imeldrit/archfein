package com.eldrit.archfein.data;

import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.ItemNames;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Counts and coins for a stretch of play: the whole history, or just this session. Coins are valued at the
 * price when the drop happened (or the latest price after a re-value).
 */
public final class Ledger {
    /** How many recent drops a ledger remembers. */
    public static final int RECENT_LIMIT = 300;

    public long startedAt = System.currentTimeMillis();
    /** Per item, keyed by {@link ItemNames#normalize}. */
    public Map<String, ItemTally> items = new LinkedHashMap<>();
    /** Newest last. */
    public List<DropRecord> recent = new ArrayList<>();

    public static final class ItemTally {
        public String name;
        public String tag;
        public long doubled;
        public long deleted;
        /** Drops (rolls) rather than items: a doubled stack of 64 is one roll. */
        public long doubledRolls;
        public long deletedRolls;
        public double coinsGained;
        public double coinsLost;

        public double net() {
            return coinsGained - coinsLost;
        }

        public long total() {
            return doubled + deleted;
        }
    }

    public void add(DropRecord drop) {
        ItemTally tally = items.computeIfAbsent(ItemNames.normalize(drop.item), k -> new ItemTally());
        tally.name = drop.item;
        if (drop.tag != null) tally.tag = drop.tag;
        if (drop.type == DropType.DOUBLED) {
            tally.doubled += drop.amount;
            tally.doubledRolls++;
            tally.coinsGained += drop.coins;
        } else {
            tally.deleted += drop.amount;
            tally.deletedRolls++;
            tally.coinsLost += drop.coins;
        }
        recent.add(drop);
        if (recent.size() > RECENT_LIMIT) recent.subList(0, recent.size() - RECENT_LIMIT).clear();
    }

    /** Drops doubled (each stack counts once). */
    public long doubled() {
        return items.values().stream().mapToLong(t -> t.doubledRolls).sum();
    }

    /** Drops deleted (each stack counts once). */
    public long deleted() {
        return items.values().stream().mapToLong(t -> t.deletedRolls).sum();
    }

    public double gained() {
        return items.values().stream().mapToDouble(t -> t.coinsGained).sum();
    }

    public double lost() {
        return items.values().stream().mapToDouble(t -> t.coinsLost).sum();
    }

    public double net() {
        return gained() - lost();
    }

    /** Share of drops that were doubled, 0..1 (0.5 when there are none yet). */
    public double luck() {
        long doubled = doubled();
        long all = doubled + deleted();
        return all == 0 ? 0.5 : doubled / (double) all;
    }

    /** Items, biggest swing in coins first. */
    public List<ItemTally> byValue() {
        List<ItemTally> list = new ArrayList<>(items.values());
        list.sort(Comparator.comparingDouble((ItemTally t) -> t.coinsGained + t.coinsLost).reversed());
        return list;
    }

    public void clear() {
        startedAt = System.currentTimeMillis();
        items.clear();
        recent.clear();
    }
}
