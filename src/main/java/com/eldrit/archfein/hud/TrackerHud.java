package com.eldrit.archfein.hud;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.HelmetWatch;
import com.eldrit.archfein.Tracker;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.gui.Anim;
import com.eldrit.archfein.gui.Draw;
import com.eldrit.archfein.gui.Icons;
import com.eldrit.archfein.gui.Theme;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * The on-screen tracker: doubled and deleted counts with their coins, net profit, a luck bar and the latest drops.
 * Placed and sized in {@link HudEditScreen}.
 */
public final class TrackerHud {
    public static final int WIDTH = 158;
    private static final int PAD = 6;
    private static final int ROW = 11;

    private static final Anim.Clock CLOCK = new Anim.Clock();
    /** Shown luck, eased toward the real value so the bar glides. */
    private static float shownLuck = 0.5f;
    /** Shown net, eased so the number counts up and down. */
    private static double shownNet;
    private static long flashUntil;
    private static int lastCount = -1;

    private TrackerHud() {
    }

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(Archfein.MOD_ID, "tracker"), TrackerHud::extract);
    }

    private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        Config.Hud hud = Config.get().hud;
        boolean cinematic = CoinFlip.coversScreen();
        if (hud.enabled && !cinematic && HelmetWatch.showHud() && !(mc.gui.screen() instanceof HudEditScreen)) {
            Ledger ledger = ledger();
            if (!(hud.hideWhenEmpty && ledger.recent.isEmpty())) draw(g, mc, ledger, false);
        }
        CoinFlip.extract(g, mc);
        Popups.extract(g, mc);
    }

    public static Ledger ledger() {
        return Config.get().hud.session ? Tracker.session() : Tracker.data().total;
    }

    // ---- Placement --------------------------------------------------------------------------------

    public static int height(Ledger ledger) {
        Config.Hud hud = Config.get().hud;
        int h = PAD + 18 + 5;          // header
        h += ROW * 2 + 3;              // doubled, deleted
        h += 16;                       // net
        if (hud.luckBar) h += 13;
        int recent = Math.min(hud.recentLines, Math.max(ledger.recent.size(), 1));
        if (hud.recentLines > 0) h += 6 + recent * ROW;
        return h + PAD - 2;
    }

    /** Top-left corner, width and height on screen, kept fully on screen. */
    public static int[] position(int screenWidth, int screenHeight, Ledger ledger) {
        Config.Hud hud = Config.get().hud;
        int w = (int) Math.ceil(WIDTH * hud.scale);
        int h = (int) Math.ceil(height(ledger) * hud.scale);
        int x = (int) Math.round(hud.x * screenWidth);
        int y = (int) Math.round(hud.y * screenHeight);
        return new int[]{Math.clamp(x, 0, Math.max(0, screenWidth - w)), Math.clamp(y, 0, Math.max(0, screenHeight - h)),
                w, h};
    }

    // ---- Drawing ----------------------------------------------------------------------------------

    public static void draw(GuiGraphicsExtractor g, Minecraft mc, Ledger ledger, boolean highlight) {
        int[] at = position(g.guiWidth(), g.guiHeight(), ledger);
        float scale = (float) Config.get().hud.scale;
        g.pose().pushMatrix();
        g.pose().translate(at[0], at[1]);
        g.pose().scale(scale, scale);
        float saved = Draw.alpha;
        Draw.alpha = 1f;
        panel(g, mc.font, ledger, highlight);
        Draw.alpha = saved;
        g.pose().popMatrix();
    }

    private static void panel(GuiGraphicsExtractor g, Font font, Ledger ledger, boolean highlight) {
        Config.Hud hud = Config.get().hud;
        float dt = CLOCK.tick();
        int h = height(ledger);
        long now = System.currentTimeMillis();

        int count = ledger.recent.size();
        if (lastCount >= 0 && count > lastCount) flashUntil = now + 700;
        lastCount = count;
        float flash = Math.max(0, (flashUntil - now) / 700f);

        Draw.shadow(g, 0, 0, WIDTH, h, 5);
        if (highlight) Draw.glow(g, 0, 0, WIDTH, h, 5, Theme.RED, 4);
        else if (flash > 0) Draw.glow(g, 0, 0, WIDTH, h, 5, Draw.withAlpha(lastColour(ledger), flash), 4);
        Draw.roundRect(g, 0, 0, WIDTH, h, 5, Theme.WINDOW_TOP, Theme.WINDOW_BOTTOM);
        Draw.outline(g, 0, 0, WIDTH, h, 5, highlight ? Theme.RED : Theme.WINDOW_BORDER);
        // Red header band fading out to the right.
        Draw.roundRect(g, 1, 1, WIDTH - 2, 26, 4, Theme.HEADER_TOP, Theme.WINDOW_TOP);
        Draw.hGradient(g, 6, 1, WIDTH - 12, 1, Draw.withAlpha(Theme.RED, 0.9f), 0x00E0243A);

        // Header: icon tile, title, mode.
        int y = PAD;
        Draw.roundRect(g, PAD, y, 18, 18, 4, Theme.CARD_TOP, Theme.CARD_BOTTOM);
        Draw.outline(g, PAD, y, 18, 18, 4, Theme.CARD_BORDER);
        g.item(Icons.helmet(), PAD + 1, y + 1);
        int tx = PAD + 23;
        Draw.gradientText(g, font, "Archfiend Tracker", tx, y, Theme.RED_BRIGHT, Theme.EMBER, true);
        String mode = (hud.session ? "Session · " + Fmt.duration(HelmetWatch.sessionMillis()) : "All time");
        if (Tracker.pricing() > 0) mode += " · pricing…";
        Draw.scaled(g, font, mode, tx, y + 10, 0.75f, Theme.TEXT_MUTED, false);
        y += 18 + 5;

        // Doubled / deleted.
        y = statRow(g, font, y, "▲ Doubled", ledger.doubled(), ledger.gained(), Theme.DOUBLED, Theme.GAIN, "+");
        y = statRow(g, font, y, "▼ Deleted", ledger.deleted(), ledger.lost(), Theme.DELETED, Theme.LOSS, "-");
        Draw.rect(g, PAD, y + 1, WIDTH - 2 * PAD, 1, Theme.DIVIDER);
        y += 3;

        // Net, counting toward the real value.
        double net = ledger.net();
        shownNet = Math.abs(net - shownNet) < 1 ? net : shownNet + (net - shownNet) * (1 - Math.exp(-8 * dt));
        Draw.text(g, font, "NET", PAD, y + 4, Theme.TEXT_DIM);
        String netText = Fmt.signedCoins(shownNet);
        int netColour = shownNet > 0.5 ? Theme.GAIN : shownNet < -0.5 ? Theme.LOSS : Theme.TEXT;
        float big = 1.35f;
        Draw.scaled(g, font, netText, WIDTH - PAD - font.width(netText) * big, y + 1, big, netColour, true);
        y += 16;

        // Luck: how much of the bar is doubled.
        if (hud.luckBar) {
            shownLuck = Anim.approach(shownLuck, (float) ledger.luck(), 6f, dt);
            int barW = WIDTH - 2 * PAD;
            int split = Math.round(barW * shownLuck);
            Draw.roundRect(g, PAD, y + 1, barW, 4, 2, Theme.FIELD);
            if (ledger.doubled() + ledger.deleted() > 0) {
                Draw.roundRect(g, PAD, y + 1, split, 4, 2, Theme.GOLD, 0xFFD18A1E);
                Draw.roundRect(g, PAD + split, y + 1, barW - split, 4, 2, Theme.RED, Theme.RED_DARK);
            }
            Draw.scaled(g, font, "Luck " + Fmt.percent(ledger.luck()), PAD, y + 6.5f, 0.7f, Theme.TEXT_MUTED, false);
            String total = Fmt.whole(ledger.doubled() + ledger.deleted()) + " rolls";
            Draw.scaled(g, font, total, WIDTH - PAD - font.width(total) * 0.7f, y + 6.5f, 0.7f, Theme.TEXT_MUTED, false);
            y += 13;
        }

        // Latest drops, newest first, older ones dimmer.
        if (hud.recentLines > 0) {
            y += 3;
            Draw.rect(g, PAD, y, WIDTH - 2 * PAD, 1, Theme.DIVIDER);
            y += 3;
            List<DropRecord> recent = ledger.recent;
            if (recent.isEmpty()) {
                Draw.text(g, font, "Waiting for the helmet…", PAD, y + 1, Theme.TEXT_MUTED);
            }
            for (int i = 0; i < hud.recentLines && i < recent.size(); i++) {
                DropRecord d = recent.get(recent.size() - 1 - i);
                boolean doubled = d.type == DropType.DOUBLED;
                float dim = 1f - i * 0.12f;
                String value = d.priced ? (doubled ? "+" : "-") + Fmt.coins(d.coins) : "?";
                int valueW = font.width(value);
                Draw.text(g, font, doubled ? "▲" : "▼", PAD, y + 1, Draw.withAlpha(doubled ? Theme.DOUBLED : Theme.DELETED, dim));
                String name = d.item + (d.amount > 1 ? " x" + d.amount : "");
                Draw.text(g, font, Draw.fit(font, name, WIDTH - 2 * PAD - 12 - valueW - 4), PAD + 9, y + 1,
                        Draw.withAlpha(Theme.TEXT, dim));
                Draw.right(g, font, value, WIDTH - PAD, y + 1, Draw.withAlpha(doubled ? Theme.GAIN : Theme.LOSS, dim));
                y += ROW;
            }
        }
    }

    private static int statRow(GuiGraphicsExtractor g, Font font, int y, String label, long count, double coins,
                               int labelColour, int coinColour, String sign) {
        Draw.text(g, font, label, PAD, y + 1, labelColour);
        String countText = Fmt.whole(count);
        Draw.text(g, font, countText, PAD + 62, y + 1, Theme.TEXT);
        String coinText = Math.round(coins) == 0 ? "0" : sign + Fmt.coins(coins);
        Draw.right(g, font, coinText, WIDTH - PAD, y + 1, Math.round(coins) == 0 ? Theme.TEXT_MUTED : coinColour);
        return y + ROW;
    }

    private static int lastColour(Ledger ledger) {
        if (ledger.recent.isEmpty()) return Theme.RED;
        return ledger.recent.get(ledger.recent.size() - 1).type == DropType.DOUBLED ? Theme.GOLD : Theme.RED;
    }
}
