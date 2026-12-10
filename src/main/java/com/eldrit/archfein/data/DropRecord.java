package com.eldrit.archfein.data;

import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.HelmetDrop;

/** A drop the helmet doubled or deleted, with what it was worth then. Stored as JSON. */
public final class DropRecord {
    public long at;
    public DropType type;
    public String item;
    /** SkyCofl's item tag, or null when the name wasn't found. */
    public String tag;
    public int amount = 1;
    /** Coins gained (doubled) or lost (deleted): one copy's price times the amount. */
    public double coins;
    /** False while no price was found for it. */
    public boolean priced;
    public boolean dye;
    public String odds;
    public String magicFind;

    public static DropRecord of(HelmetDrop drop, long at, String tag, double unitPrice, boolean priced) {
        DropRecord record = new DropRecord();
        record.at = at;
        record.type = drop.type();
        record.item = drop.item();
        record.tag = tag;
        record.amount = drop.amount();
        record.coins = unitPrice * drop.amount();
        record.priced = priced;
        record.dye = drop.dye();
        record.odds = drop.odds();
        record.magicFind = drop.magicFind();
        return record;
    }
}
