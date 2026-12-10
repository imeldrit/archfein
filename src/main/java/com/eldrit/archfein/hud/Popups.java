package com.eldrit.archfein.hud;

import com.eldrit.archfein.achievements.Achievements;
import com.eldrit.archfein.achievements.Achievements.Achievement;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.gui.Anim;
import com.eldrit.archfein.gui.Draw;
import com.eldrit.archfein.gui.Icons;
import com.eldrit.archfein.gui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

/**
 * Slide-in cards at the top right for unlocked achievements and rare drops. One shows at a time; the rest queue.
 */
public final class Popups {
    private static final long SHOW_MS = 4_500;
    private static final long SLIDE_MS = 350;
    private static final int WIDTH = 176;
    private static final int HEIGHT = 34;

    private record Popup(String kicker, String title, String detail, Supplier<ItemStack> icon, int accent, boolean sound,
                         boolean big) {
    }

    private static final Deque<Popup> QUEUE = new ArrayDeque<>();
    private static Popup showing;
    private static long shownAt;
    private static long lastFrame;

    private Popups() {
    }

    public static void achievement(Achievement a) {
        if (!Config.get().popups) return;
        QUEUE.add(new Popup("ACHIEVEMENT UNLOCKED · " + a.tier().name(), a.title(),
                Achievements.describe(a, Config.get().rareThreshold), () -> Icons.vanilla(a.icon()), a.tier().color, true,
                true));
    }

    public static void rareDrop(DropRecord drop) {
        rareDrop(drop, true);
    }

    /** {@code sound}: false when the coin or one of your own sounds already played for this drop. */
    public static void rareDrop(DropRecord drop, boolean sound) {
        boolean doubled = drop.type == DropType.DOUBLED;
        if (!Config.get().popups) {
            if (sound) playDropSound(doubled);
            return;
        }
        String value = drop.priced ? (doubled ? "+" : "-") + Fmt.coins(drop.coins) + " coins" : "No price found";
        QUEUE.add(new Popup(doubled ? "JACKPOT! · DOUBLED" : "WOMP WOMP! · DELETED", drop.item, value,
                () -> Icons.forItem(drop.item), doubled ? Theme.GOLD : Theme.RED_BRIGHT, sound, false));
    }

    /** A short sound for an ordinary drop: bright for doubled, low for deleted. */
    public static void playDropSound(boolean doubled) {
        if (!Config.get().sounds) return;
        Minecraft mc = Minecraft.getInstance();
        if (doubled) mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.6f, 0.6f));
        else mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ANVIL_LAND, 0.6f, 0.25f));
    }

    /** Draws the current popup; called from the HUD every frame. */
    public static void extract(GuiGraphicsExtractor g, Minecraft mc) {
        long now = System.currentTimeMillis();
        // Nothing pops up over a coin flip: achievements and drops wait until the roll is over, and a card
        // that was already showing picks up where it left off.
        if (CoinFlip.busy()) {
            if (showing != null) shownAt += now - lastFrame;
            lastFrame = now;
            return;
        }
        lastFrame = now;
        if (showing != null && now - shownAt > SHOW_MS) showing = null;
        if (showing == null) {
            showing = QUEUE.poll();
            if (showing == null) return;
            shownAt = now;
            if (showing.sound && Config.get().sounds) {
                mc.getSoundManager().play(showing.big
                        ? SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 0.6f)
                        : SimpleSoundInstance.forUI(showing.accent == Theme.GOLD
                        ? SoundEvents.EXPERIENCE_ORB_PICKUP : SoundEvents.ANVIL_LAND, 1f, 0.5f));
            }
        }

        long age = now - shownAt;
        float in = Anim.easeOutBack(age / (float) SLIDE_MS);
        float out = Anim.easeOutCubic((age - (SHOW_MS - SLIDE_MS)) / (float) SLIDE_MS);
        float slide = age < SHOW_MS - SLIDE_MS ? 1f - in : out;
        int x = g.guiWidth() - WIDTH - 6 + Math.round(slide * (WIDTH + 12));
        int y = 6;
        draw(g, mc.font, showing, x, y, age);
    }

    private static void draw(GuiGraphicsExtractor g, Font font, Popup p, int x, int y, long age) {
        float saved = Draw.alpha;
        Draw.alpha = 1f;
        Draw.shadow(g, x, y, WIDTH, HEIGHT, 5);
        // A pulse of the accent colour for the first moment.
        float pulse = Math.max(0f, 1f - age / 900f);
        if (pulse > 0) Draw.glow(g, x, y, WIDTH, HEIGHT, 5, Draw.withAlpha(p.accent, pulse), 5);
        Draw.roundRect(g, x, y, WIDTH, HEIGHT, 5, Theme.WINDOW_TOP, Theme.WINDOW_BOTTOM);
        Draw.outline(g, x, y, WIDTH, HEIGHT, 5, Draw.withAlpha(p.accent, 0.85f));
        Draw.rect(g, x + 1, y + 5, 2, HEIGHT - 10, p.accent);

        Draw.roundRect(g, x + 7, y + 7, 20, 20, 4, Theme.CARD_TOP, Theme.CARD_BOTTOM);
        Draw.outline(g, x + 7, y + 7, 20, 20, 4, Theme.CARD_BORDER);
        g.item(p.icon.get(), x + 9, y + 9);

        int textX = x + 33;
        int width = WIDTH - 33 - 6;
        Draw.scaled(g, font, Draw.fit(font, p.kicker, (int) (width / 0.75f)), textX, y + 5, 0.75f, p.accent, false);
        Draw.text(g, font, Draw.fit(font, p.title, width), textX, y + 13, Theme.TEXT);
        Draw.scaled(g, font, Draw.fit(font, p.detail, (int) (width / 0.75f)), textX, y + 24, 0.75f, Theme.TEXT_DIM,
                false);
        Draw.alpha = saved;
    }
}
