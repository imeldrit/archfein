package com.eldrit.archfein;

import com.eldrit.archfein.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Locale;

/**
 * Watches the head slot for the High Class Archfiend Helmet. The HUD only shows while it's worn, and the session
 * timer only runs while it's worn.
 */
public final class HelmetWatch {
    private static boolean worn;
    private static long wornSince;
    private static long banked;

    private static ItemStack lastStack;
    private static boolean lastResult;

    private HelmetWatch() {
    }

    /** Called every client tick. */
    public static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean now = player != null && isHelmet(player.getItemBySlot(EquipmentSlot.HEAD));
        if (now == worn) return;
        long time = System.currentTimeMillis();
        if (now) {
            wornSince = time;
        } else {
            banked += time - wornSince;
        }
        worn = now;
    }

    public static boolean worn() {
        return worn;
    }

    /** Whether the tracker HUD should be on screen. */
    public static boolean showHud() {
        return worn || !Config.get().hud.onlyWithHelmet;
    }

    /** How long the helmet has been worn this session (or, with the helmet check off, since the session began). */
    public static long sessionMillis() {
        long time = System.currentTimeMillis();
        if (!Config.get().hud.onlyWithHelmet) return time - Tracker.session().startedAt;
        return banked + (worn ? time - wornSince : 0);
    }

    public static void resetSession() {
        banked = 0;
        wornSince = System.currentTimeMillis();
    }

    /** By SkyBlock item id when the item has one, else by name (reforges and stars around it are fine). */
    static boolean isHelmet(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack == lastStack) return lastResult;
        boolean result = false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            String id = data.copyTag().getStringOr("id", "");
            if (!id.isEmpty()) result = id.toUpperCase(Locale.ROOT).contains("ARCHFIEND_HELMET");
        }
        if (!result) result = stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains("archfiend helmet");
        lastStack = stack;
        lastResult = result;
        return result;
    }
}
