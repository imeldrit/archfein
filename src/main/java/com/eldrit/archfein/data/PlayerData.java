package com.eldrit.archfein.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything kept for one Minecraft account (by UUID): all-time ledger, achievements and the Hall of Fame. */
public final class PlayerData {
    /** How many Hall of Fame moments are kept. */
    public static final int HALL_LIMIT = 100;

    public String name = "";
    public Ledger total = new Ledger();
    /** Achievement id → when it was unlocked (epoch ms). */
    public Map<String, Long> achievements = new LinkedHashMap<>();
    /** Drops worth the rare threshold or more, and named rare items. Newest last. */
    public List<DropRecord> hallOfFame = new ArrayList<>();
    /** Rare drops you found yourself, with or without the helmet. */
    public FindLedger found = new FindLedger();

    public int doubleStreak;
    public int deleteStreak;
    public int bestDoubleStreak;
    public int bestDeleteStreak;

    public void addToHall(DropRecord drop) {
        hallOfFame.add(drop);
        if (hallOfFame.size() > HALL_LIMIT) {
            // Drop the cheapest moment, not the oldest: the hall is for the big ones.
            DropRecord cheapest = hallOfFame.get(0);
            for (DropRecord r : hallOfFame) if (r.coins < cheapest.coins) cheapest = r;
            hallOfFame.remove(cheapest);
        }
    }

    /** Fills in anything an older or hand-edited file left out. */
    public PlayerData repair() {
        if (name == null) name = "";
        if (total == null) total = new Ledger();
        if (total.items == null) total.items = new LinkedHashMap<>();
        if (total.recent == null) total.recent = new ArrayList<>();
        if (achievements == null) achievements = new LinkedHashMap<>();
        if (hallOfFame == null) hallOfFame = new ArrayList<>();
        found = found == null ? new FindLedger() : found.repair();
        return this;
    }
}
