package com.eldrit.archfein.gui;

import com.eldrit.archfein.core.ItemNames;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;

/**
 * Vanilla item icons for achievements and tracked SkyBlock items. Item stacks can only be made once the game has
 * bound item components (not on the title screen), so icons are made lazily and an unready game gets
 * {@link ItemStack#EMPTY} (which draws nothing) instead of a crash.
 */
public final class Icons {
    private static final Map<String, ItemStack> CACHE = new HashMap<>();

    private Icons() {
    }

    /** The helmet badge. */
    public static ItemStack helmet() {
        return vanilla("wither_skeleton_skull");
    }

    /** A vanilla item by id ("nether_star"); a barrier if it doesn't exist. */
    public static ItemStack vanilla(String id) {
        ItemStack cached = CACHE.get(id);
        if (cached != null) return cached;
        try {
            Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", id));
            ItemStack stack = new ItemStack(item == null || item == Items.AIR ? Items.BARRIER : item);
            CACHE.put(id, stack);
            return stack;
        } catch (RuntimeException notReady) {
            return ItemStack.EMPTY;
        }
    }

    /** A SkyBlock item as it looks in game (see SkyblockItems), or a stand-in guessed from its name. */
    public static ItemStack forItem(String name) {
        ItemStack real = com.eldrit.archfein.price.SkyblockItems.stack(name);
        if (real != null && !real.isEmpty()) return real;
        return guess(name);
    }

    /** A vanilla stand-in for a SkyBlock item, guessed from its name. */
    public static ItemStack guess(String name) {
        String n = ItemNames.normalize(name);
        if (n.endsWith(" dye")) return vanilla(dyeColour(n));
        if (n.contains("locket") || n.contains("pendant")) return vanilla("heart_of_the_sea");
        if (n.contains("heart")) return vanilla("echo_shard");
        if (n.contains("core")) return vanilla("end_crystal");
        if (n.contains("idol")) return vanilla("end_stone");
        if (n.contains("capacitor")) return vanilla("comparator");
        if (n.contains("blade") || n.contains("sword")) return vanilla("iron_sword");
        if (n.contains("handle") || n.contains("hilt")) return vanilla("stick");
        if (n.contains("book")) return vanilla("enchanted_book");
        if (n.contains("gem")) return vanilla("amethyst_shard");
        if (n.contains("diamond")) return vanilla("diamond");
        if (n.contains("gold")) return vanilla("gold_ingot");
        if (n.contains("bone")) return vanilla("bone");
        if (n.contains("flesh")) return vanilla("rotten_flesh");
        if (n.contains("pearl")) return vanilla("ender_pearl");
        if (n.contains("eye")) return vanilla("ender_eye");
        if (n.contains("talisman") || n.contains("ring") || n.contains("artifact")) return vanilla("emerald");
        if (n.contains("helmet")) return vanilla("iron_helmet");
        if (n.contains("chestplate")) return vanilla("iron_chestplate");
        if (n.contains("leggings")) return vanilla("iron_leggings");
        if (n.contains("boots")) return vanilla("iron_boots");
        return vanilla("paper");
    }

    private static String dyeColour(String n) {
        String[] colours = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
                "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
        for (String c : colours) if (n.contains(c.replace('_', ' '))) return c + "_dye";
        return "red_dye";
    }
}
