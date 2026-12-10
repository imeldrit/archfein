package com.eldrit.archfein.core;

/**
 * One drop the helmet doubled or deleted, as read from chat.
 *
 * @param type      doubled or deleted
 * @param item      the item's name as Hypixel wrote it, without "a"/"an" and amount
 * @param amount    how many of the item (1 unless the message said otherwise)
 * @param dye       true when it came from a "WOW! ... found a ... Dye!" announcement
 * @param odds      for dyes, the "1/12,345 (0.0081%)" part when Hypixel sent it, else null
 * @param magicFind for dyes, the "+123" Magic Find part when Hypixel sent it, else null
 */
public record HelmetDrop(DropType type, String item, int amount, boolean dye, String odds, String magicFind) {
    public HelmetDrop {
        if (amount < 1) amount = 1;
    }
}
