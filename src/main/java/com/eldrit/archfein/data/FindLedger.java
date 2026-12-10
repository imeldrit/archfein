package com.eldrit.archfein.data;

import com.eldrit.archfein.core.ItemNames;

import java.util.LinkedHashMap;
import java.util.Map;

/** Every rare drop you found yourself, helmet or not: how many of each, and what they were worth. */
public final class FindLedger {
    /** One item: how many you found and their value when found. */
    public static final class Tally {
        public String name = "";
        public long count;
        public double coins;
    }

    public long drops;
    public double value;
    /** The most valuable single find. */
    public double best;
    public long dyes;
    /** Normalised name → tally. */
    public Map<String, Tally> items = new LinkedHashMap<>();

    public void add(String item, int amount, double coins, boolean dye) {
        drops++;
        value += coins;
        best = Math.max(best, coins);
        if (dye) dyes++;
        Tally t = items.computeIfAbsent(ItemNames.normalize(item), k -> new Tally());
        t.name = item;
        t.count += Math.max(1, amount);
        t.coins += coins;
    }

    public FindLedger repair() {
        if (items == null) items = new LinkedHashMap<>();
        return this;
    }
}
