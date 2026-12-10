package com.eldrit.archfein.gui;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.Tracker;
import com.eldrit.archfein.achievements.Achievements;
import com.eldrit.archfein.achievements.Achievements.Achievement;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.data.PlayerData;
import com.eldrit.archfein.hud.HudEditScreen;
import com.eldrit.archfein.medal.Medal;
import com.eldrit.archfein.price.PriceService;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Archfein menu: Home, Tracker, Achievements and Settings tabs in one red-and-black window. Drawn in
 * immediate mode: every frame lays the page out and records where its buttons are; clicks are matched against
 * the last frame's buttons. Hover glows, the tab indicator, toggles and scrolling all ease toward their targets.
 */
public final class ArchScreen extends Screen {
    public enum Page {
        HOME("Home"), TRACKER("Tracker"), ACHIEVEMENTS("Achievements"), LEADERBOARDS("Leaders"), NAME("Name"), SETTINGS("Settings");

        final String label;

        Page(String label) {
            this.label = label;
        }
    }

    private enum Sort { VALUE, COUNT, NAME }

    private static final int MAX_W = 440;
    private static final int MAX_H = 310;
    private static final int HEADER_H = 58;
    private static final int TABS_H = 18;
    private static final long OPEN_MS = 260;

    private record Hit(int x, int y, int w, int h, Runnable action, boolean content) {
        boolean contains(double mx, double my) {
            return mx >= x && my >= y && mx < x + w && my < y + h;
        }
    }

    private final Screen parent;
    private Page page;
    private final long openedAt = System.currentTimeMillis();
    private final Anim.Clock clock = new Anim.Clock();
    private float dt;

    private List<Hit> hits = new ArrayList<>();
    private List<Hit> nextHits = new ArrayList<>();
    private final Map<String, Float> hover = new HashMap<>();

    private final Map<Page, Float> scroll = new HashMap<>();
    private final Map<Page, Float> scrollTarget = new HashMap<>();
    private int contentHeight;
    /** True while the scrolling page body is being drawn (its buttons only work inside the visible area). */
    private boolean drawingContent;
    private int viewTop;
    private int viewBottom;

    private float tabX = -1;
    private float tabW;
    private long pageChangedAt;

    private boolean trackerSession = true;
    private Sort sort = Sort.VALUE;

    private boolean editingThreshold;
    private boolean editingRank;
    private String rankText = "";
    private boolean editingHex;
    private String hexText = "";
    /** The colour chip being edited: "rank" or "name" and its index; null when the picker is closed. */
    private String pickTarget;
    private int pickIndex;
    private float pickH;
    private float pickS;
    private float pickV;
    /** While dragging in the picker: re-reads the mouse. */
    private Runnable dragger;
    private int svX, svY, svW, svH, hueX, hueY, hueH;
    private static final int HUE_W = 10;
    private String thresholdText = "";
    private long confirmResetUntil;
    private String notice;
    private long noticeAt;

    private int mx;
    private int my;
    // Window rectangle for this frame.
    private int x0;
    private int y0;
    private int w;
    private int h;

    public ArchScreen(Screen parent, Page page) {
        super(Component.literal("Archfein"));
        this.parent = parent;
        this.page = page;
    }

    /** For the dev tour: opens the colour picker on a chip. */
    public ArchScreen editingColour(String target, int index) {
        openPicker(target, index);
        return this;
    }

    // ---- Frame ------------------------------------------------------------------------------------

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        extractBlurredBackground(g);
        float t = Anim.easeOutCubic((System.currentTimeMillis() - openedAt) / (float) OPEN_MS);
        g.fill(0, 0, width, height, Draw.withAlpha(Theme.BACKDROP, t));
        // A faint red bloom behind the window.
        int cx = width / 2;
        int cy = height / 2;
        for (int i = 0; i < 6; i++) {
            int rw = 150 + i * 40;
            int rh = 90 + i * 26;
            g.fill(cx - rw, cy - rh, cx + rw, cy + rh, Draw.withAlpha(0x0CE0243A, t));
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        dt = clock.tick();
        mx = mouseX;
        my = mouseY;
        nextHits = new ArrayList<>();

        float open = Anim.easeOutCubic((System.currentTimeMillis() - openedAt) / (float) OPEN_MS);
        Draw.alpha = open;
        w = Math.min(width - 16, MAX_W);
        h = Math.min(height - 16, MAX_H);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2 + Math.round((1 - open) * 10);

        Draw.shadow(g, x0, y0, w, h, 8);
        Draw.glow(g, x0, y0, w, h, 8, 0x30E0243A, 6);
        Draw.roundRect(g, x0, y0, w, h, 8, Theme.WINDOW_TOP, Theme.WINDOW_BOTTOM);
        Draw.outline(g, x0, y0, w, h, 8, Theme.WINDOW_BORDER);

        header(g);
        tabs(g);
        content(g);
        noticeBar(g);

        Draw.alpha = 1f;
        hits = nextHits;
    }

    // ---- Header and tabs -------------------------------------------------------------------------

    private void header(GuiGraphicsExtractor g) {
        Draw.roundRect(g, x0 + 1, y0 + 1, w - 2, HEADER_H, 7, Theme.HEADER_TOP, Theme.HEADER_BOTTOM);
        // Ember streaks across the header.
        Draw.hGradient(g, x0 + 8, y0 + 1, w - 16, 1, 0x00E0243A, 0xFFE0243A);
        Draw.hGradient(g, x0 + 1, y0 + HEADER_H, w - 2, 1, 0xFF8A0F1C, 0x203A1216);

        // Round icon badge.
        int bx = x0 + 12;
        int by = y0 + 11;
        int pulse = (int) (Math.sin(System.currentTimeMillis() / 600.0) * 20 + 40);
        Draw.glow(g, bx, by, 36, 36, 18, Draw.withAlpha(Theme.RED, pulse / 100f), 5);
        Draw.roundRect(g, bx, by, 36, 36, 18, 0xFF12050A, 0xFF050102);
        Draw.outline(g, bx, by, 36, 36, 18, Theme.RED);
        if (Draw.alpha > 0.55f) {
            g.pose().pushMatrix();
            g.pose().translate(bx + 6, by + 6);
            g.pose().scale(1.5f, 1.5f);
            g.item(Icons.helmet(), 0, 0);
            g.pose().popMatrix();
        }

        int tx = bx + 46;
        Draw.scaled(g, font, "HYPIXEL SKYBLOCK · HIGH CLASS ARCHFIEND HELMET", tx, y0 + 9, 0.7f, Theme.RED_BRIGHT, false);
        g.pose().pushMatrix();
        g.pose().translate(tx, y0 + 17);
        g.pose().scale(2f, 2f);
        Draw.gradientText(g, font, "Archfein", 0, 0, Theme.TEXT, 0xFFFFB3B9, true);
        g.pose().popMatrix();
        Draw.scaled(g, font, "Every drop your helmet doubles or deletes, priced live.", tx, y0 + 36, 0.75f,
                Theme.TEXT_DIM, false);

        int cx = tx;
        cx = chip(g, cx, y0 + 44, "v" + Archfein.version(), true);
        cx = chip(g, cx, y0 + 44, "Minecraft " + Archfein.minecraftVersion(), false);
        PlayerData data = Tracker.data();
        cx = chip(g, cx, y0 + 44, data.achievements.size() + "/" + Achievements.ALL.size() + " achievements", false);
        // Session timer: paused while the helmet is off (when the HUD follows the helmet).
        boolean paused = !com.eldrit.archfein.HelmetWatch.worn() && Config.get().hud.onlyWithHelmet;
        chip(g, cx, y0 + 44, "Session " + Fmt.duration(com.eldrit.archfein.HelmetWatch.sessionMillis())
                + (paused ? " · paused" : ""), false);

        // Close button.
        int closeX = x0 + w - 18;
        int closeY = y0 + 6;
        float ho = hoverAnim("close", closeX, closeY, 12, 12);
        Draw.roundRect(g, closeX, closeY, 12, 12, 3, Draw.lerpColor(0x00000000, Theme.RED_DARK, ho));
        Draw.centered(g, font, "×", closeX + 6, closeY + 2, Draw.lerpColor(Theme.TEXT_DIM, Theme.TEXT, ho));
        hit(closeX, closeY, 12, 12, this::onClose);
    }

    private int chip(GuiGraphicsExtractor g, int x, int y, String text, boolean filled) {
        float s = 0.75f;
        int tw = Math.round(font.width(text) * s);
        int cw = tw + 10;
        if (filled) {
            Draw.roundRect(g, x, y, cw, 10, 5, Theme.RED, Theme.RED_DARK);
            Draw.outline(g, x, y, cw, 10, 5, Theme.RED_BRIGHT);
        } else {
            Draw.roundRect(g, x, y, cw, 10, 5, 0xFF24090D);
            Draw.outline(g, x, y, cw, 10, 5, Theme.CARD_BORDER);
        }
        Draw.scaled(g, font, text, x + 5, y + 2, s, filled ? Theme.TEXT : Theme.TEXT_DIM, false);
        return x + cw + 4;
    }

    private void tabs(GuiGraphicsExtractor g) {
        int y = y0 + HEADER_H + 5;
        int x = x0 + 10;
        float targetX = 0;
        float targetW = 0;
        for (Page p : Page.values()) {
            int tw = font.width(p.label) + 16;
            float ho = hoverAnim("tab." + p, x, y, tw, TABS_H);
            boolean active = p == page;
            if (active) {
                targetX = x;
                targetW = tw;
            }
            if (!active && ho > 0.01f) Draw.roundRect(g, x, y, tw, TABS_H, 5, Draw.withAlpha(0xFF2A0C10, ho));
            Draw.centered(g, font, p.label, x + tw / 2, y + 5,
                    active ? Theme.TEXT : Draw.lerpColor(Theme.TEXT_MUTED, Theme.TEXT_DIM, ho));
            Page target = p;
            hit(x, y, tw, TABS_H, () -> switchTo(target));
            x += tw + 4;
        }
        // The sliding indicator.
        if (tabX < 0) {
            tabX = targetX;
            tabW = targetW;
        }
        tabX = Anim.approach(tabX, targetX, 16f, dt);
        tabW = Anim.approach(tabW, targetW, 16f, dt);
        Draw.roundRect(g, Math.round(tabX) + 4, y + TABS_H - 2, Math.round(tabW) - 8, 2, 1, Theme.RED_BRIGHT);
        Draw.glow(g, Math.round(tabX) + 4, y + TABS_H - 2, Math.round(tabW) - 8, 2, 1, Theme.RED, 2);

        Draw.rect(g, x0 + 10, y + TABS_H + 3, w - 20, 1, Theme.DIVIDER);
    }

    private void switchTo(Page target) {
        if (target == page) return;
        commitThreshold();
        commitRank();
        commitHex();
        pickTarget = null;
        page = target;
        pageChangedAt = System.currentTimeMillis();
        click();
    }

    // ---- Content ----------------------------------------------------------------------------------

    private void content(GuiGraphicsExtractor g) {
        viewTop = y0 + HEADER_H + 5 + TABS_H + 6;
        viewBottom = y0 + h - 8;
        int left = x0 + 10;
        int width = w - 20;

        float target = scrollTarget.getOrDefault(page, 0f);
        float current = Anim.approach(scroll.getOrDefault(page, 0f), target, 14f, dt);
        scroll.put(page, current);

        // New pages slide up a little as they fade in.
        float enter = Anim.easeOutCubic((System.currentTimeMillis() - pageChangedAt) / 220f);
        float savedAlpha = Draw.alpha;
        Draw.alpha = savedAlpha * enter;
        int top = viewTop + Math.round((1 - enter) * 8) - Math.round(current);

        g.enableScissor(x0 + 1, viewTop, x0 + w - 1, viewBottom);
        drawingContent = true;
        int end = switch (page) {
            case HOME -> home(g, left, top, width);
            case TRACKER -> tracker(g, left, top, width);
            case ACHIEVEMENTS -> achievements(g, left, top, width);
            case LEADERBOARDS -> leaderboards(g, left, top, width);
            case NAME -> namePage(g, left, top, width);
            case SETTINGS -> settings(g, left, top, width);
        };
        drawingContent = false;
        g.disableScissor();
        Draw.alpha = savedAlpha;

        contentHeight = end - top + 4;
        float max = Math.max(0, contentHeight - (viewBottom - viewTop));
        scrollTarget.put(page, Math.clamp(target, 0, max));

        // Scrollbar.
        if (max > 0) {
            int trackH = viewBottom - viewTop;
            int thumbH = Math.max(16, Math.round(trackH * (trackH / (float) contentHeight)));
            int thumbY = viewTop + Math.round((trackH - thumbH) * (current / max));
            Draw.roundRect(g, x0 + w - 6, thumbY, 3, thumbH, 1, 0x90E0243A);
        }
        // Soft fade at the bottom edge of the scroll area.
        g.fillGradient(x0 + 1, viewBottom - 8, x0 + w - 1, viewBottom, 0x000A0405, Draw.fade(0xF00A0405));
    }

    /** Is the point inside the visible (scrolled) content area? */
    private boolean inView(double y) {
        return y >= viewTop && y < viewBottom;
    }

    // ---- Home -------------------------------------------------------------------------------------

    private int home(GuiGraphicsExtractor g, int x, int y, int width) {
        Ledger session = Tracker.session();
        PlayerData data = Tracker.data();
        int gap = 6;

        // Row 1: Tracker (wide) and Move HUD.
        int wide = (width - gap) * 2 / 3;
        String summary = "Session " + Fmt.signedCoins(session.net()) + " net · " + session.doubled() + " doubled · "
                + session.deleted() + " deleted";
        tile(g, "home.tracker", x, y, wide, 40, Icons.vanilla("gold_ingot"), "Tracker", summary, true,
                () -> switchTo(Page.TRACKER));
        tile(g, "home.hud", x + wide + gap, y, width - wide - gap, 40, Icons.vanilla("item_frame"), "Move HUD",
                "Drag & resize", false, () -> minecraft.gui.setScreen(new HudEditScreen(this)));
        y += 40 + gap;

        // Row 2: three tiles.
        int third = (width - 2 * gap) / 3;
        tile(g, "home.ach", x, y, third, 36, Icons.vanilla("nether_star"), "Achievements",
                data.achievements.size() + " of " + Achievements.ALL.size() + " unlocked", false,
                () -> switchTo(Page.ACHIEVEMENTS));
        tile(g, "home.hall", x + third + gap, y, third, 36, Icons.vanilla("totem_of_undying"), "Hall of Fame",
                data.hallOfFame.size() + " legendary moments", false, () -> {
                    switchTo(Page.ACHIEVEMENTS);
                    scrollTarget.put(Page.ACHIEVEMENTS, 10_000f);
                });
        tile(g, "home.settings", x + 2 * (third + gap), y, width - 2 * (third + gap), 36, Icons.vanilla("comparator"),
                "Settings", "HUD, prices, alerts", false, () -> switchTo(Page.SETTINGS));
        y += 36 + gap;

        // Row 2b: your name (VIP style, previewed live).
        tile(g, "home.name", x, y, width, 32, Icons.vanilla("name_tag"), "Your name",
                com.eldrit.archfein.online.Online.vip() ? "Leaderboard line over your head · your VIP name style"
                        : "Leaderboard line over your head · name styles (VIP)", false, () -> switchTo(Page.NAME));
        y += 32 + gap;

        // Row 3: all-time numbers.
        Ledger total = data.total;
        int quarter = (width - 3 * gap) / 4;
        stat(g, x, y, quarter, "ALL-TIME NET", Fmt.signedCoins(total.net()), netColour(total.net()));
        stat(g, x + (quarter + gap), y, quarter, "LUCK", total.doubled() + total.deleted() == 0 ? "—"
                : Fmt.percent(total.luck()), Theme.GOLD);
        stat(g, x + 2 * (quarter + gap), y, quarter, "BEST STREAK", "▲" + data.bestDoubleStreak + "  ▼"
                + data.bestDeleteStreak, Theme.TEXT);
        stat(g, x + 3 * (quarter + gap), y, width - 3 * (quarter + gap), "ROLLS",
                Fmt.whole(total.doubled() + total.deleted()), Theme.TEXT);
        y += 34 + gap;

        // Row 4: prices and quick actions.
        int half = (width - gap) / 2;
        card(g, x, y, half, 50);
        Draw.text(g, font, "PRICES", x + 8, y + 7, Theme.RED_BRIGHT);
        Draw.scaled(g, font, Draw.fit(font, PriceService.status(), (int) ((half - 16) / 0.75f)), x + 8,
                y + 18, 0.75f, Theme.TEXT_DIM, false);
        int bx = button(g, "home.revalue", x + 8, y + 30, "Re-value", true, this::revalue);
        button(g, "home.refresh", bx + 4, y + 30, "Refresh list", false, () -> {
            PriceService.loadNames(true);
            notice("Downloading the item list…");
        });

        int qx = x + half + gap;
        card(g, qx, y, width - half - gap, 50);
        Draw.text(g, font, "QUICK ACTIONS", qx + 8, y + 7, Theme.RED_BRIGHT);
        Draw.scaled(g, font, "HUD: " + (Config.get().hud.enabled ? "shown" : "hidden") + " · showing "
                + (Config.get().hud.session ? "session" : "all time"), qx + 8, y + 18, 0.75f, Theme.TEXT_DIM, false);
        int ax = button(g, "home.toggleHud", qx + 8, y + 30, Config.get().hud.enabled ? "Hide HUD" : "Show HUD", true,
                () -> {
                    Config.get().hud.enabled = !Config.get().hud.enabled;
                    Config.save();
                });
        button(g, "home.resetSession", ax + 4, y + 30, "New session", false, () -> {
            Tracker.resetSession();
            notice("Started a new session.");
        });
        y += 50 + gap;

        Draw.centered(g, font, "Made by eldrit · /archfein or /af", x + width / 2, y + 4, Theme.TEXT_MUTED);
        return y + 14;
    }

    private void tile(GuiGraphicsExtractor g, String id, int x, int y, int tw, int th, ItemStack icon, String title,
                      String subtitle, boolean featured, Runnable action) {
        float ho = hoverAnim(id, x, y, tw, th);
        if (ho > 0.01f) Draw.glow(g, x, y, tw, th, 6, Draw.withAlpha(Theme.RED, ho * 0.7f), 4);
        int top = featured ? Draw.lerpColor(0xFF3A0D13, 0xFF4E1119, ho) : Draw.lerpColor(Theme.CARD_TOP, Theme.CARD_HOVER_TOP, ho);
        int bottom = featured ? Draw.lerpColor(0xFF1C070A, 0xFF27090E, ho) : Draw.lerpColor(Theme.CARD_BOTTOM, Theme.CARD_HOVER_BOTTOM, ho);
        Draw.roundRect(g, x, y, tw, th, 6, top, bottom);
        Draw.outline(g, x, y, tw, th, 6, Draw.lerpColor(featured ? Theme.RED_DARK : Theme.CARD_BORDER,
                Theme.CARD_BORDER_HOVER, ho));

        int iconBox = 22;
        int iy = y + (th - iconBox) / 2;
        Draw.roundRect(g, x + 8, iy, iconBox, iconBox, 11, 0xFF0E0406);
        Draw.outline(g, x + 8, iy, iconBox, iconBox, 11, Draw.lerpColor(Theme.CARD_BORDER, Theme.RED, ho));
        Draw.item(g, icon, x + 11, iy + 3);

        int tx = x + 8 + iconBox + 7;
        int textW = tw - (tx - x) - (featured ? 22 : 8);
        int lift = Math.round(ho * 1);
        Draw.textShadow(g, font, Draw.fit(font, title, textW), tx, y + th / 2 - 9 - lift,
                featured ? Draw.lerpColor(Theme.TEXT, Theme.RED_BRIGHT, ho * 0.4f) : Theme.TEXT);
        Draw.scaled(g, font, Draw.fit(font, subtitle, (int) (textW / 0.75f)), tx, y + th / 2 + 2 - lift, 0.75f,
                Theme.TEXT_DIM, false);
        if (featured) {
            int ax = x + tw - 16 + Math.round(ho * 3);
            Draw.text(g, font, "→", ax, y + th / 2 - 4, Draw.lerpColor(Theme.RED, Theme.RED_BRIGHT, ho));
        }
        hit(x, y, tw, th, () -> {
            click();
            action.run();
        });
    }

    private void card(GuiGraphicsExtractor g, int x, int y, int cw, int ch) {
        Draw.roundRect(g, x, y, cw, ch, 6, Theme.CARD_TOP, Theme.CARD_BOTTOM);
        Draw.outline(g, x, y, cw, ch, 6, Theme.CARD_BORDER);
    }

    private void stat(GuiGraphicsExtractor g, int x, int y, int sw, String label, String value, int colour) {
        card(g, x, y, sw, 34);
        Draw.scaled(g, font, label, x + 7, y + 6, 0.7f, Theme.TEXT_MUTED, false);
        Draw.scaled(g, font, Draw.fit(font, value, (int) ((sw - 14) / 1.25f)), x + 7, y + 16, 1.25f, colour, true);
    }

    private int button(GuiGraphicsExtractor g, String id, int x, int y, String label, boolean primary, Runnable action) {
        int bw = font.width(label) + 14;
        int bh = 14;
        float ho = hoverAnim(id, x, y, bw, bh);
        if (primary) {
            Draw.roundRect(g, x, y, bw, bh, 4, Draw.lerpColor(Theme.RED, Theme.RED_BRIGHT, ho), Theme.RED_DARK);
            Draw.outline(g, x, y, bw, bh, 4, Draw.lerpColor(Theme.RED_BRIGHT, 0xFFFF8A95, ho));
        } else {
            Draw.roundRect(g, x, y, bw, bh, 4, Draw.lerpColor(0xFF24090D, 0xFF3A0F15, ho));
            Draw.outline(g, x, y, bw, bh, 4, Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho));
        }
        Draw.centered(g, font, label, x + bw / 2, y + 3, Theme.TEXT);
        hit(x, y, bw, bh, () -> {
            click();
            action.run();
        });
        return x + bw;
    }

    // ---- Tracker ----------------------------------------------------------------------------------

    private int tracker(GuiGraphicsExtractor g, int x, int y, int width) {
        Ledger ledger = trackerSession ? Tracker.session() : Tracker.data().total;

        // Toggles.
        int cx = segment(g, "tr.session", x, y, "Session", trackerSession, () -> trackerSession = true);
        cx = segment(g, "tr.total", cx + 2, y, "All time", !trackerSession, () -> trackerSession = false);
        int sx = x + width;
        for (Sort s : new Sort[]{Sort.NAME, Sort.COUNT, Sort.VALUE}) {
            String label = switch (s) {
                case VALUE -> "Value";
                case COUNT -> "Count";
                case NAME -> "A–Z";
            };
            int sw = font.width(label) + 12;
            sx -= sw;
            Sort target = s;
            segment(g, "tr.sort." + s, sx, y, label, sort == s, () -> sort = target);
            sx -= 2;
        }
        Draw.right(g, font, "Sort", sx - 4, y + 4, Theme.TEXT_MUTED);
        y += 20;

        // Totals.
        int gap = 6;
        int quarter = (width - 3 * gap) / 4;
        stat(g, x, y, quarter, "▲ DOUBLED · " + Fmt.whole(ledger.doubled()), "+" + Fmt.coins(ledger.gained()), Theme.GAIN);
        stat(g, x + quarter + gap, y, quarter, "▼ DELETED · " + Fmt.whole(ledger.deleted()),
                "-" + Fmt.coins(ledger.lost()), Theme.LOSS);
        stat(g, x + 2 * (quarter + gap), y, quarter, "NET PROFIT", Fmt.signedCoins(ledger.net()), netColour(ledger.net()));
        stat(g, x + 3 * (quarter + gap), y, width - 3 * (quarter + gap), "LUCK",
                ledger.doubled() + ledger.deleted() == 0 ? "—" : Fmt.percent(ledger.luck()), Theme.GOLD);
        y += 34 + 8;

        // Item table.
        List<Ledger.ItemTally> items = new ArrayList<>(ledger.items.values());
        switch (sort) {
            case VALUE -> items.sort(Comparator.comparingDouble((Ledger.ItemTally t) -> t.coinsGained + t.coinsLost).reversed());
            case COUNT -> items.sort(Comparator.comparingLong(Ledger.ItemTally::total).reversed());
            case NAME -> items.sort(Comparator.comparing(t -> t.name.toLowerCase()));
        }
        int colDoubled = x + width - 150;
        int colDeleted = x + width - 100;
        int colNet = x + width - 8;
        Draw.scaled(g, font, "ITEM", x + 8, y, 0.7f, Theme.TEXT_MUTED, false);
        Draw.scaled(g, font, "DOUBLED", colDoubled - 20, y, 0.7f, Theme.TEXT_MUTED, false);
        Draw.scaled(g, font, "DELETED", colDeleted - 18, y, 0.7f, Theme.TEXT_MUTED, false);
        Draw.scaled(g, font, "NET", colNet - 14, y, 0.7f, Theme.TEXT_MUTED, false);
        y += 9;

        if (items.isEmpty()) {
            card(g, x, y, width, 40);
            Draw.centered(g, font, "Nothing yet. Kill something with the helmet on!", x + width / 2, y + 11, Theme.TEXT_DIM);
            Draw.centered(g, font, "Drops show up here the moment Hypixel says JACKPOT! or WOMP WOMP!", x + width / 2,
                    y + 23, Theme.TEXT_MUTED);
            y += 46;
        }
        int row = 0;
        for (Ledger.ItemTally t : items) {
            int rh = 20;
            boolean over = inView(my) && mx >= x && mx < x + width && my >= y && my < y + rh;
            float ho = hoverAnim("tr.row." + t.name, x, y, width, rh, over);
            int bg = row % 2 == 0 ? 0xFF170709 : 0xFF120608;
            Draw.roundRect(g, x, y, width, rh, 4, Draw.lerpColor(bg, 0xFF2A0C11, ho));
            if (ho > 0.01f) Draw.rect(g, x, y + 3, 2, rh - 6, Draw.withAlpha(Theme.RED_BRIGHT, ho));
            Draw.item(g, Icons.forItem(t.name), x + 4, y + 2);
            int nameW = colDoubled - 40 - (x + 24);
            boolean rare = t.coinsGained + t.coinsLost >= Config.get().rareThreshold;
            Draw.text(g, font, Draw.fit(font, t.name, nameW), x + 24, y + 6, rare ? Theme.GOLD : Theme.TEXT);
            Draw.right(g, font, t.doubled == 0 ? "–" : "×" + t.doubled, colDoubled, y + 6,
                    t.doubled == 0 ? Theme.TEXT_MUTED : Theme.DOUBLED);
            Draw.right(g, font, t.deleted == 0 ? "–" : "×" + t.deleted, colDeleted, y + 6,
                    t.deleted == 0 ? Theme.TEXT_MUTED : Theme.DELETED);
            Draw.right(g, font, Fmt.signedCoins(t.net()), colNet, y + 6, netColour(t.net()));
            y += rh + 2;
            row++;
        }

        // Recent drops.
        y += 8;
        Draw.text(g, font, "RECENT DROPS", x, y, Theme.RED_BRIGHT);
        Draw.rect(g, x + font.width("RECENT DROPS") + 6, y + 4, width - font.width("RECENT DROPS") - 6, 1, Theme.DIVIDER);
        y += 13;
        List<DropRecord> recent = ledger.recent;
        if (recent.isEmpty()) {
            Draw.text(g, font, "No drops yet.", x + 4, y, Theme.TEXT_MUTED);
            y += 12;
        }
        long now = System.currentTimeMillis();
        for (int i = recent.size() - 1, shown = 0; i >= 0 && shown < 40; i--, shown++) {
            DropRecord d = recent.get(i);
            boolean doubled = d.type == DropType.DOUBLED;
            Draw.text(g, font, doubled ? "▲" : "▼", x + 4, y, doubled ? Theme.DOUBLED : Theme.DELETED);
            String name = d.item + (d.amount > 1 ? " x" + d.amount : "") + (d.dye && d.odds != null ? "  " + d.odds : "");
            Draw.text(g, font, Draw.fit(font, name, width - 150), x + 16, y, Theme.TEXT);
            Draw.right(g, font, Fmt.ago(now - d.at), x + width - 70, y, Theme.TEXT_MUTED);
            Draw.right(g, font, d.priced ? (doubled ? "+" : "-") + Fmt.coins(d.coins) : "no price", x + width - 6, y,
                    d.priced ? (doubled ? Theme.GAIN : Theme.LOSS) : Theme.TEXT_MUTED);
            y += 11;
        }
        return y;
    }

    private int segment(GuiGraphicsExtractor g, String id, int x, int y, String label, boolean active, Runnable action) {
        int sw = font.width(label) + 12;
        float ho = hoverAnim(id, x, y, sw, 14);
        float on = animate(id + ".on", active ? 1f : 0f, 14f);
        Draw.roundRect(g, x, y, sw, 14, 7, Draw.lerpColor(Draw.lerpColor(0xFF1A080B, 0xFF2A0C11, ho), Theme.RED, on),
                Draw.lerpColor(Draw.lerpColor(0xFF1A080B, 0xFF2A0C11, ho), Theme.RED_DARK, on));
        Draw.outline(g, x, y, sw, 14, 7, Draw.lerpColor(Theme.CARD_BORDER, Theme.RED_BRIGHT, Math.max(on, ho * 0.6f)));
        Draw.centered(g, font, label, x + sw / 2, y + 3, Draw.lerpColor(Theme.TEXT_DIM, Theme.TEXT, Math.max(on, ho)));
        hit(x, y, sw, 14, () -> {
            click();
            action.run();
        });
        return x + sw;
    }

    // ---- Leaderboards -----------------------------------------------------------------------------

    private static final List<String> LB_BOARDS = List.of("net", "gained", "lost", "doubled", "deleted", "rolls",
            "best_double", "best_delete", "dyes");
    private String lbBoard = "net";
    private String lbLoaded;
    private List<com.eldrit.archfein.online.Online.Row> lbRows = List.of();
    private String lbError;
    private boolean lbLoading;

    private void loadBoard(String board) {
        lbBoard = board;
        lbLoaded = board;
        lbLoading = true;
        lbError = null;
        com.eldrit.archfein.online.Online.leaderboard(board).whenComplete((rows, e) ->
                net.minecraft.client.Minecraft.getInstance().execute(() -> {
                    if (!board.equals(lbBoard)) return;
                    lbLoading = false;
                    if (e != null) lbError = com.eldrit.archfein.online.Online.reason(e);
                    else lbRows = rows;
                }));
    }

    private int leaderboards(GuiGraphicsExtractor g, int x, int y, int width) {
        if (!lbBoard.equals(lbLoaded)) loadBoard(lbBoard);
        int cx = x;
        int cy = y;
        for (String board : LB_BOARDS) {
            String label = com.eldrit.archfein.online.VipNames.label(board);
            int sw = font.width(label) + 12;
            if (cx + sw > x + width) {
                cx = x;
                cy += 17;
            }
            cx = segment(g, "lb." + board, cx, cy, label, board.equals(lbBoard), () -> loadBoard(board)) + 3;
        }
        y = cy + 22;

        String me = net.minecraft.client.Minecraft.getInstance().getUser().getName();
        if (lbLoading && lbRows.isEmpty()) {
            Draw.centered(g, font, "Loading…", x + width / 2, y + 10, Theme.TEXT_DIM);
            return y + 30;
        }
        if (lbError != null) {
            card(g, x, y, width, 40);
            Draw.centered(g, font, "Leaderboards unavailable", x + width / 2, y + 11, Theme.RED_BRIGHT);
            Draw.centered(g, font, lbError, x + width / 2, y + 23, Theme.TEXT_MUTED);
            return y + 46;
        }
        if (lbRows.isEmpty()) {
            card(g, x, y, width, 30);
            Draw.centered(g, font, "Nobody on this board yet. Be the first!", x + width / 2, y + 11, Theme.TEXT_DIM);
            return y + 36;
        }
        int row = 0;
        for (var r : lbRows) {
            int rh = 18;
            boolean mine = r.name().equalsIgnoreCase(me);
            boolean over = inView(my) && mx >= x && mx < x + width && my >= y && my < y + rh;
            float ho = hoverAnim("lb.row." + r.uuid(), x, y, width, rh, over);
            int bg = mine ? 0xFF3A0F15 : row % 2 == 0 ? 0xFF170709 : 0xFF120608;
            Draw.roundRect(g, x, y, width, rh, 4, Draw.lerpColor(bg, 0xFF2A0C11, ho));
            if (mine) Draw.outline(g, x, y, width, rh, 4, Theme.RED_BRIGHT);
            int rankColour = r.rank() == 1 ? 0xFFFFD700 : r.rank() == 2 ? 0xFFD8D8E0 : r.rank() == 3 ? 0xFFE08A4A : Theme.TEXT_MUTED;
            Draw.right(g, font, "#" + r.rank(), x + 28, y + 5, rankColour);
            Draw.text(g, font, r.name(), x + 36, y + 5, mine ? Theme.GOLD : Theme.TEXT);
            g.text(font, com.eldrit.archfein.online.VipNames.boardLine(lbBoard, r.rank(), r.value()).getSiblings().getLast(),
                    x + width - 8 - font.width(com.eldrit.archfein.online.VipNames.boardLine(lbBoard, r.rank(), r.value())
                            .getSiblings().getLast()), y + 5, Draw.fade(0xFFFFFFFF), false);
            y += rh + 2;
            row++;
        }
        y += 4;
        Draw.text(g, font, "Stats are reported by each player's mod.", x, y, Theme.TEXT_MUTED);
        return y + 12;
    }

    // ---- Achievements -----------------------------------------------------------------------------

    private int achievements(GuiGraphicsExtractor g, int x, int y, int width) {
        PlayerData data = Tracker.data();
        int unlocked = data.achievements.size();
        int all = Achievements.ALL.size();

        // Overall progress.
        Draw.text(g, font, unlocked + " / " + all + " unlocked", x, y, Theme.TEXT);
        float progress = animate("ach.progress", unlocked / (float) all, 5f);
        int barX = x + 110;
        int barW = width - 110;
        Draw.roundRect(g, barX, y + 2, barW, 5, 2, Theme.FIELD);
        Draw.roundRect(g, barX, y + 2, Math.round(barW * progress), 5, 2, Theme.RED_BRIGHT, Theme.RED_DARK);
        y += 16;

        long threshold = Config.get().rareThreshold;
        int gap = 6;
        int colW = (width - gap) / 2;
        int ch = 34;
        int i = 0;
        // Unlocked first, newest first; then locked ones in list order.
        List<Achievement> ordered = new ArrayList<>(Achievements.ALL);
        ordered.sort(Comparator.comparingLong((Achievement a) -> -data.achievements.getOrDefault(a.id(), 0L)));
        for (Achievement a : ordered) {
            int cx = x + (i % 2) * (colW + gap);
            int cy = y + (i / 2) * (ch + gap);
            Long when = data.achievements.get(a.id());
            boolean have = when != null;
            boolean over = inView(my) && mx >= cx && mx < cx + colW && my >= cy && my < cy + ch;
            float ho = hoverAnim("ach." + a.id(), cx, cy, colW, ch, over);

            if (have) Draw.glow(g, cx, cy, colW, ch, 6, Draw.withAlpha(a.tier().color, 0.15f + ho * 0.35f), 3);
            Draw.roundRect(g, cx, cy, colW, ch, 6, have ? Draw.lerpColor(Theme.CARD_TOP, Theme.CARD_HOVER_TOP, ho) : 0xFF110608,
                    have ? Theme.CARD_BOTTOM : 0xFF0C0405);
            Draw.outline(g, cx, cy, colW, ch, 6, have ? Draw.withAlpha(a.tier().color, 0.6f + ho * 0.4f)
                    : Draw.lerpColor(0xFF2A0F13, Theme.CARD_BORDER, ho));
            Draw.rect(g, cx + 1, cy + 6, 2, ch - 12, have ? a.tier().color : 0xFF2A0F13);

            Draw.roundRect(g, cx + 8, cy + 6, 22, 22, 5, 0xFF0E0406);
            if (have) Draw.item(g, Icons.vanilla(a.icon()), cx + 11, cy + 9);
            else Draw.centered(g, font, "?", cx + 19, cy + 13, Theme.TEXT_MUTED);

            int tx = cx + 36;
            int tw = colW - 36 - 6;
            Draw.text(g, font, Draw.fit(font, a.title(), tw - 40), tx, cy + 6, have ? a.tier().color : Theme.TEXT_DIM);
            Draw.scaled(g, font, a.tier().name(), cx + colW - 6 - font.width(a.tier().name()) * 0.6f, cy + 7, 0.6f,
                    have ? a.tier().color : Theme.TEXT_MUTED, false);
            String desc = Achievements.describe(a, threshold);
            Draw.scaled(g, font, Draw.fit(font, desc, (int) (tw / 0.7f)), tx, cy + 17, 0.7f, Theme.TEXT_DIM, false);
            if (have) {
                Draw.scaled(g, font, "Unlocked " + Fmt.ago(System.currentTimeMillis() - when), tx, cy + 25, 0.65f,
                        Theme.TEXT_MUTED, false);
            } else if (a.counted()) {
                long now = Math.min(a.goal(), a.progress().applyAsLong(data));
                float f = now / (float) a.goal();
                Draw.roundRect(g, tx, cy + 26, tw - 50, 3, 1, Theme.FIELD);
                Draw.roundRect(g, tx, cy + 26, Math.round((tw - 50) * f), 3, 1, Theme.RED, Theme.RED_DARK);
                String text = a.goal() >= 1_000_000 ? Fmt.coins(now) + "/" + Fmt.coins(a.goal())
                        : Fmt.whole(now) + "/" + Fmt.whole(a.goal());
                Draw.scaled(g, font, text, tx + tw - 46, cy + 25, 0.6f, Theme.TEXT_MUTED, false);
            } else {
                Draw.scaled(g, font, "Locked", tx, cy + 25, 0.65f, Theme.TEXT_MUTED, false);
            }
            i++;
        }
        y += ((i + 1) / 2) * (ch + gap) + 6;

        // Hall of Fame.
        Draw.text(g, font, "HALL OF FAME", x, y, Theme.GOLD);
        Draw.rect(g, x + font.width("HALL OF FAME") + 6, y + 4, width - font.width("HALL OF FAME") - 6, 1, Theme.DIVIDER);
        y += 12;
        Draw.scaled(g, font, "Every drop worth " + Fmt.coins(threshold) + "+ (change it in Settings) and every named rare.",
                x, y, 0.7f, Theme.TEXT_MUTED, false);
        y += 10;
        List<DropRecord> hall = new ArrayList<>(data.hallOfFame);
        hall.sort(Comparator.comparingDouble((DropRecord d) -> d.coins).reversed());
        if (hall.isEmpty()) {
            card(g, x, y, width, 26);
            Draw.centered(g, font, "No legendary moments yet.", x + width / 2, y + 9, Theme.TEXT_DIM);
            y += 30;
        }
        long now = System.currentTimeMillis();
        int rank = 1;
        for (DropRecord d : hall) {
            boolean doubled = d.type == DropType.DOUBLED;
            int rh = 22;
            Draw.roundRect(g, x, y, width, rh, 5, doubled ? 0xFF231A08 : 0xFF230A0D, 0xFF120709);
            Draw.outline(g, x, y, width, rh, 5, doubled ? 0x80FFC34D : 0x80FF4D5E);
            Draw.text(g, font, "#" + rank, x + 6, y + 7, rank <= 3 ? Theme.GOLD : Theme.TEXT_MUTED);
            Draw.item(g, Icons.forItem(d.item), x + 26, y + 3);
            Draw.text(g, font, Draw.fit(font, d.item, width - 210), x + 46, y + 7, Theme.TEXT);
            Draw.text(g, font, doubled ? "DOUBLED" : "DELETED", x + width - 160, y + 7, doubled ? Theme.DOUBLED : Theme.DELETED);
            Draw.right(g, font, Fmt.ago(now - d.at), x + width - 64, y + 7, Theme.TEXT_MUTED);
            Draw.right(g, font, d.priced ? (doubled ? "+" : "-") + Fmt.coins(d.coins) : "?", x + width - 6, y + 7,
                    doubled ? Theme.GAIN : Theme.LOSS);
            y += rh + 3;
            rank++;
        }
        return y;
    }

    // ---- Settings ---------------------------------------------------------------------------------

    private int settings(GuiGraphicsExtractor g, int x, int y, int width) {
        Config c = Config.get();
        Config.Hud hud = c.hud;

        y = section(g, x, y, width, "HUD");
        y = toggleRow(g, "set.hud", x, y, width, "Show the HUD", "The tracker panel on your screen.", hud.enabled,
                v -> hud.enabled = v);
        y = choiceRow(g, "set.hudMode", x, y, width, "HUD shows", "This session, or everything ever tracked.",
                hud.session ? "Session" : "All time", () -> hud.session = !hud.session);
        y = stepperRow(g, "set.recent", x, y, width, "Recent drops listed", "Latest drops under the totals.",
                Integer.toString(hud.recentLines), () -> hud.recentLines = Math.max(0, hud.recentLines - 1),
                () -> hud.recentLines = Math.min(6, hud.recentLines + 1));
        y = toggleRow(g, "set.luck", x, y, width, "Luck bar", "Share of drops doubled vs deleted.", hud.luckBar,
                v -> hud.luckBar = v);
        y = toggleRow(g, "set.onlyHelmet", x, y, width, "Only while wearing the helmet",
                "Hides the HUD and pauses the session timer when it's off your head.", hud.onlyWithHelmet,
                v -> hud.onlyWithHelmet = v);
        y = toggleRow(g, "set.hideEmpty", x, y, width, "Hide until the first drop",
                "Keeps the screen clear until the helmet does something.", hud.hideWhenEmpty, v -> hud.hideWhenEmpty = v);
        y = stepperRow(g, "set.scale", x, y, width, "HUD size", "Or scroll over it in Move HUD.",
                Math.round(hud.scale * 100) + "%", () -> hud.scale = Math.max(0.5, Math.round((hud.scale - 0.05) * 20) / 20.0),
                () -> hud.scale = Math.min(2.5, Math.round((hud.scale + 0.05) * 20) / 20.0));
        y = actionRow(g, "set.move", x, y, width, "Position", "Drag it anywhere, resize from the corner.",
                "Move HUD", () -> minecraft.gui.setScreen(new HudEditScreen(this)));

        y = section(g, x, y + 4, width, "PRICES & RARE DROPS");
        y = choiceRow(g, "set.price", x, y, width, "Price source",
                "Sell: bazaar insta-sell / under lowest BIN. Buy: insta-buy / lowest BIN.", c.priceMode.label, () -> {
                    c.priceMode = c.priceMode == Config.PriceMode.SELL ? Config.PriceMode.BUY : Config.PriceMode.SELL;
                    PriceService.clearPrices();
                });
        y = thresholdRow(g, x, y, width);
        y = stepperRow(g, "set.minPrice", x, y, width, "Minimum drop value",
                "Cheaper drops aren't tracked at all. Exact amounts: /af minprice <coins>.",
                c.minPrice <= 0 ? "Off" : Fmt.coins(c.minPrice), () -> c.minPrice = minPriceStep(c.minPrice, -1),
                () -> c.minPrice = minPriceStep(c.minPrice, 1));
        y = actionRow(g, "set.revalue", x, y, width, "Re-value everything",
                "Counts stay; coins become count × today's price.", "Re-value", this::revalue);
        boolean hasKey = !c.skycoflApiKey.isBlank();
        y = actionRow(g, "set.apikey", x, y, width, "Price API key: " + (hasKey ? "set" : "not set"),
                hasKey ? "Sent with price requests. Only stored on this PC." : "Optional. Set it with /af apikey <key>.",
                hasKey ? "Remove" : "How?", () -> {
                    if (hasKey) {
                        c.skycoflApiKey = "";
                        Config.save();
                        notice("Price API key removed.");
                    } else {
                        notice("Type /af apikey <your key> in chat.");
                    }
                });

        y = section(g, x, y + 4, width, "ALERTS");
        y = toggleRow(g, "set.popups", x, y, width, "Pop-ups", "Achievements and rare drops slide in at the top right.",
                c.popups, v -> c.popups = v);
        y = toggleRow(g, "set.coinFlip", x, y, width, "Coin flip reveal",
                "A coin toss shows each roll; the chat line waits until it lands.", c.coinFlip, v -> c.coinFlip = v);
        y = stepperRow(g, "set.flipMinPrice", x, y, width, "Coin flip minimum",
                "Cheaper drops are still tracked, just without a coin. Exact: /af flipmin <coins>.",
                c.flipMinPrice <= 0 ? "Off" : Fmt.coins(c.flipMinPrice), () -> c.flipMinPrice = minPriceStep(c.flipMinPrice, -1),
                () -> c.flipMinPrice = minPriceStep(c.flipMinPrice, 1));
        y = toggleRow(g, "set.coinFlipPlayer", x, y, width, "Cinematic coin flip",
                "Your own player flicks the coin on a black screen. Off: just the coin.", c.coinFlipPlayer,
                v -> c.coinFlipPlayer = v);
        y = toggleRow(g, "set.sounds", x, y, width, "Sounds", "A chime for doubles, a thud for deletions.", c.sounds,
                v -> c.sounds = v);
        var mySounds = com.eldrit.archfein.sound.CustomSounds.present();
        y = actionRow(g, "set.customSounds", x, y, width,
                "Your own sounds: " + (mySounds.isEmpty() ? "none" : mySounds.size() + " added"),
                "Add .ogg or .wav files (doubled, rare_doubled, dye_deleted...) to the sounds folder.", "Open folder",
                () -> {
                    com.eldrit.archfein.util.Folders.open(com.eldrit.archfein.sound.CustomSounds.ensureFolder());
                    notice("Opened the sounds folder.");
                });
        y = actionRow(g, "set.coinPreview", x, y, width, "Preview the coin flip", "Plays a reveal; records nothing.",
                "Flip!", () -> {
                    com.eldrit.archfein.hud.CoinFlip.preview(null, "Warden Heart");
                    onClose();
                });
        y = toggleRow(g, "set.chat", x, y, width, "Chat line per drop", "What each drop was worth, plus the session net.",
                c.chatValue, v -> c.chatValue = v);

        Config.Medal medal = c.medal;
        y = section(g, x, y + 4, width, "MEDAL.TV AUTO-CLIP");
        y = toggleRow(g, "set.medal", x, y, width, "Auto-clip with Medal",
                "Saves a clip titled like \"JACKPOT! Warden Heart #3 (+38.2M)\".", medal.enabled, v -> medal.enabled = v);
        boolean hasMedalKey = !medal.publicKey.isBlank();
        y = actionRow(g, "set.medalKey", x, y, width, "Medal key: " + (hasMedalKey ? "set" : "not set"),
                hasMedalKey ? "Stored only on this PC." : "Medal needs one: get it from Medal's developer form, then /af medal key <key>.",
                hasMedalKey ? "Test clip" : "How?", () -> {
                    if (hasMedalKey) {
                        Medal.test(DropType.DOUBLED);
                        notice("Asked Medal for a test clip.");
                    } else {
                        notice("Type /af medal key <your Medal public key> in chat.");
                    }
                });
        y = choiceRow(g, "set.medalWhich", x, y, width, "Which drops",
                "Rare: worth the threshold, named rares and dyes.", medal.everyDrop ? "Every drop" : "Rare only",
                () -> medal.everyDrop = !medal.everyDrop);
        y = toggleRow(g, "set.medalDoubled", x, y, width, "Clip doubled drops", "JACKPOT! moments.", medal.clipDoubled,
                v -> medal.clipDoubled = v);
        y = toggleRow(g, "set.medalDeleted", x, y, width, "Clip deleted drops", "WOMP WOMP! moments, for the pain.",
                medal.clipDeleted, v -> medal.clipDeleted = v);
        y = stepperRow(g, "set.medalSeconds", x, y, width, "Clip length", "Seconds kept before the drop.",
                medal.seconds + "s", () -> medal.seconds = Math.max(10, medal.seconds - 5),
                () -> medal.seconds = Math.min(120, medal.seconds + 5));

        Config.Online online = c.online;
        y = section(g, x, y + 4, width, "ONLINE");
        y = toggleRow(g, "set.online", x, y, width, "Leaderboards & nametags",
                "Shares your helmet stats on the public boards; signs in through Mojang.", online.enabled, v -> {
                    online.enabled = v;
                    if (v) com.eldrit.archfein.online.Online.signIn();
                    else com.eldrit.archfein.online.Online.stopSharing();
                });
        // No sign-in button: you're signed in from your Mojang login whenever you join a server.
        rowFrame(g, "set.onlineStatus", x, y, width, com.eldrit.archfein.online.Online.status(),
                "Signed in automatically from your Mojang login; your access token only ever goes to Mojang.");
        y += 29;
        y = toggleRow(g, "set.showOthers", x, y, width, "Show other players' lines",
                "Board lines and VIP names over other Archfein users.", online.showOthers, v -> online.showOthers = v);

        y = section(g, x, y + 4, width, "DATA");
        y = actionRow(g, "set.newSession", x, y, width, "New session", "Clears the session numbers only.",
                "Reset session", () -> {
                    Tracker.resetSession();
                    notice("Started a new session.");
                });
        boolean armed = System.currentTimeMillis() < confirmResetUntil;
        y = actionRow(g, "set.resetAll", x, y, width, "Reset everything",
                "All-time totals, achievements and Hall of Fame for this account.",
                armed ? "Click again!" : "Reset all", () -> {
                    if (System.currentTimeMillis() < confirmResetUntil) {
                        Tracker.resetAll();
                        confirmResetUntil = 0;
                        notice("Everything for this account was reset.");
                    } else {
                        confirmResetUntil = System.currentTimeMillis() + 3000;
                    }
                });
        Draw.scaled(g, font, "Saved per account (UUID) in config/archfein/players.", x, y + 2, 0.7f, Theme.TEXT_MUTED, false);
        return y + 12;
    }

    private int section(GuiGraphicsExtractor g, int x, int y, int width, String title) {
        Draw.text(g, font, title, x, y + 2, Theme.RED_BRIGHT);
        Draw.rect(g, x + font.width(title) + 6, y + 6, width - font.width(title) - 6, 1, Theme.DIVIDER);
        return y + 14;
    }

    private int rowFrame(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String description) {
        int rh = 26;
        boolean over = inView(my) && mx >= x && mx < x + width && my >= y && my < y + rh;
        float ho = hoverAnim(id + ".row", x, y, width, rh, over);
        Draw.roundRect(g, x, y, width, rh, 5, Draw.lerpColor(0xFF150608, 0xFF1F0A0D, ho));
        Draw.text(g, font, label, x + 8, y + 5, Theme.TEXT);
        Draw.scaled(g, font, Draw.fit(font, description, (int) ((width - 150) / 0.7f)), x + 8, y + 16, 0.7f,
                Theme.TEXT_MUTED, false);
        return rh;
    }

    private int toggleRow(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String description,
                          boolean value, java.util.function.Consumer<Boolean> set) {
        int rh = rowFrame(g, id, x, y, width, label, description);
        int tw = 24;
        int th = 12;
        int tx = x + width - tw - 8;
        int ty = y + (rh - th) / 2;
        float on = animate(id + ".knob", value ? 1f : 0f, 16f);
        Draw.roundRect(g, tx, ty, tw, th, 6, Draw.lerpColor(0xFF2A0C10, Theme.RED, on), Draw.lerpColor(0xFF1A070A, Theme.RED_DARK, on));
        Draw.outline(g, tx, ty, tw, th, 6, Draw.lerpColor(Theme.CARD_BORDER, Theme.RED_BRIGHT, on));
        int knobX = tx + 2 + Math.round(on * (tw - th));
        Draw.roundRect(g, knobX, ty + 2, th - 4, th - 4, 4, Draw.lerpColor(Theme.TEXT_MUTED, Theme.TEXT, on));
        hit(x, y, width, rh, () -> {
            click();
            set.accept(!value);
            Config.save();
        });
        return y + rh + 3;
    }

    private int choiceRow(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String description,
                          String value, Runnable cycle) {
        int rh = rowFrame(g, id, x, y, width, label, description);
        int bw = Math.max(70, font.width(value) + 22);
        int bx = x + width - bw - 8;
        int by = y + 6;
        float ho = hoverAnim(id + ".btn", bx, by, bw, 14);
        Draw.roundRect(g, bx, by, bw, 14, 4, Draw.lerpColor(0xFF24090D, 0xFF3A0F15, ho));
        Draw.outline(g, bx, by, bw, 14, 4, Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho));
        Draw.text(g, font, "‹", bx + 4, by + 3, Theme.RED_BRIGHT);
        Draw.text(g, font, "›", bx + bw - 8, by + 3, Theme.RED_BRIGHT);
        Draw.centered(g, font, value, bx + bw / 2, by + 3, Theme.TEXT);
        hit(x, y, width, rh, () -> {
            click();
            cycle.run();
            Config.save();
        });
        return y + rh + 3;
    }

    private int stepperRow(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String description,
                           String value, Runnable less, Runnable more) {
        int rh = rowFrame(g, id, x, y, width, label, description);
        int right = x + width - 8;
        int by = y + 6;
        int plusX = right - 14;
        int valueW = 40;
        int minusX = plusX - valueW - 14;
        stepButton(g, id + ".minus", minusX, by, "−", less);
        Draw.roundRect(g, minusX + 14, by, valueW, 14, 3, Theme.FIELD);
        Draw.centered(g, font, value, minusX + 14 + valueW / 2, by + 3, Theme.TEXT);
        stepButton(g, id + ".plus", plusX, by, "+", more);
        return y + rh + 3;
    }

    private void stepButton(GuiGraphicsExtractor g, String id, int x, int y, String label, Runnable action) {
        float ho = hoverAnim(id, x, y, 14, 14);
        Draw.roundRect(g, x, y, 14, 14, 4, Draw.lerpColor(0xFF2A0C10, Theme.RED, ho));
        Draw.outline(g, x, y, 14, 14, 4, Draw.lerpColor(Theme.CARD_BORDER, Theme.RED_BRIGHT, ho));
        Draw.centered(g, font, label, x + 7, y + 3, Theme.TEXT);
        hit(x, y, 14, 14, () -> {
            click();
            action.run();
            Config.save();
        });
    }

    private int actionRow(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String description,
                          String buttonLabel, Runnable action) {
        int rh = rowFrame(g, id, x, y, width, label, description);
        int bw = font.width(buttonLabel) + 14;
        button(g, id + ".btn", x + width - bw - 8, y + 6, buttonLabel, true, action);
        return y + rh + 3;
    }

    private static final long[] MIN_PRICE_STEPS = {0, 10_000, 50_000, 100_000, 250_000, 500_000, 1_000_000, 2_500_000,
            5_000_000, 10_000_000, 25_000_000, 50_000_000, 100_000_000};

    /** The next preset minimum below or above {@code current}. */
    private static long minPriceStep(long current, int direction) {
        if (direction > 0) {
            for (long step : MIN_PRICE_STEPS) if (step > current) return step;
            return MIN_PRICE_STEPS[MIN_PRICE_STEPS.length - 1];
        }
        for (int i = MIN_PRICE_STEPS.length - 1; i >= 0; i--) if (MIN_PRICE_STEPS[i] < current) return MIN_PRICE_STEPS[i];
        return 0;
    }

    private int thresholdRow(GuiGraphicsExtractor g, int x, int y, int width) {
        long threshold = Config.get().rareThreshold;
        int rh = rowFrame(g, "set.threshold", x, y, width, "Rare drop threshold",
                "Drops worth this much count as rare. Type 30m, 1.5b, 500k...");
        int fw = 80;
        int fx = x + width - fw - 8;
        int fy = y + 6;
        float focus = animate("set.threshold.focus", editingThreshold ? 1f : 0f, 14f);
        float ho = hoverAnim("set.threshold.field", fx, fy, fw, 14);
        Draw.roundRect(g, fx, fy, fw, 14, 4, Theme.FIELD);
        Draw.outline(g, fx, fy, fw, 14, 4, Draw.lerpColor(Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho),
                Theme.RED_BRIGHT, focus));
        String shown = editingThreshold ? thresholdText : Fmt.coins(threshold);
        boolean valid = !editingThreshold || Fmt.parseCoins(thresholdText) >= 0;
        Draw.text(g, font, shown, fx + 5, fy + 3, valid ? Theme.TEXT : Theme.LOSS);
        if (editingThreshold && (System.currentTimeMillis() / 500) % 2 == 0) {
            Draw.rect(g, fx + 5 + font.width(shown), fy + 2, 1, 10, Theme.RED_BRIGHT);
        }
        if (!editingThreshold) Draw.right(g, font, "coins", fx - 4, fy + 3, Theme.TEXT_MUTED);
        hit(fx, fy, fw, 14, () -> {
            if (!editingThreshold) {
                editingThreshold = true;
                thresholdText = Fmt.coins(threshold);
            }
        });
        return y + rh + 3;
    }

    private void commitThreshold() {
        if (!editingThreshold) return;
        editingThreshold = false;
        long value = Fmt.parseCoins(thresholdText);
        if (value >= 0) {
            Config.get().rareThreshold = value;
            Config.save();
            notice("Rare threshold set to " + Fmt.coins(value) + " coins.");
        } else {
            notice("\"" + thresholdText + "\" isn't a coin amount; kept " + Fmt.coins(Config.get().rareThreshold) + ".");
        }
    }

    // ---- Name (VIP name style and signing in) ----------------------------------------------------

    private int namePage(GuiGraphicsExtractor g, int x, int y, int width) {
        Config.Online o = Config.get().online;
        boolean signedIn = com.eldrit.archfein.online.Online.signedIn();
        boolean vip = com.eldrit.archfein.online.Online.vip();

        // Live preview, animated exactly as other players will see it. Signing in is automatic (your Mojang
        // login, checked when you join a server), so there is no button for it.
        y = section(g, x, y, width, "YOUR NAME");
        Draw.right(g, font, com.eldrit.archfein.online.Online.status(), x + width, y - 12, Theme.TEXT_MUTED);
        boolean line = !o.nametagBoard.equals("none");
        int ph = line ? 56 : 40;
        card(g, x, y, width, ph);
        int nameY = y + 8;
        if (line) {
            net.minecraft.network.chat.Component board = com.eldrit.archfein.online.VipNames.boardLine(o.nametagBoard,
                    com.eldrit.archfein.online.Online.myRank(), com.eldrit.archfein.online.Online.myValue(o.nametagBoard));
            float bs = 1.5f;
            g.pose().pushMatrix();
            g.pose().translate(x + (width - font.width(board) * bs) / 2f, y + 7);
            g.pose().scale(bs, bs);
            g.text(font, board, 0, 0, Draw.fade(0xFFFFFFFF), true);
            g.pose().popMatrix();
            nameY = y + 23;
        }
        String name = minecraft.getUser() != null ? minecraft.getUser().getName() : "Player";
        net.minecraft.network.chat.Component styled = com.eldrit.archfein.online.VipNames.styled(name, previewStyle(o),
                System.currentTimeMillis());
        float scale = 2f;
        int tw = Math.round(font.width(styled) * scale);
        g.pose().pushMatrix();
        g.pose().translate(x + (width - tw) / 2f, nameY);
        g.pose().scale(scale, scale);
        g.text(font, styled, 0, 0, Draw.fade(0xFFFFFFFF), true);
        g.pose().popMatrix();
        String note = vip ? "You're VIP: save to show it to everyone with Archfein."
                : signedIn ? "Only VIPs can show a styled name. VIP is given by Eldritt; you can still try styles here."
                : "Not connected yet: you're signed in automatically when you join a server.";
        Draw.scaled(g, font, Draw.fit(font, note, (int) ((width - 16) / 0.7f)), x + 8, y + ph - 9, 0.7f,
                vip ? Theme.GOLD : Theme.TEXT_MUTED, false);
        y += ph + 6;

        y = choiceRow(g, "name.nametag", x, y, width, "Over your head",
                "The leaderboard line shown above your name.",
                o.nametagBoard.equals("none") ? "Nothing" : com.eldrit.archfein.online.VipNames.label(o.nametagBoard),
                () -> {
                    List<String> options = new ArrayList<>(LB_BOARDS);
                    options.add("none");
                    int i = options.indexOf(o.nametagBoard);
                    com.eldrit.archfein.online.Online.setNametag(options.get((i + 1) % options.size()));
                });

        y = section(g, x, y + 2, width, "RANK");
        y = rankRow(g, x, y, width, o);
        y = colourEditor(g, "rank", x, y, width, "Rank colours",
                "Click to edit, + to add; 2 or more make a gradient.");
        y = animationRow(g, "name.rankAnim", x, y, width, "Rank animation", o.vipRankAnimation,
                v -> o.vipRankAnimation = v);

        y = section(g, x, y + 4, width, "NAME");
        y = colourEditor(g, "name", x, y, width, "Name colours",
                "Click to edit, + to add; 2 or more make a gradient.");
        y = animationRow(g, "name.anim", x, y, width, "Name animation", o.vipAnimation, v -> o.vipAnimation = v);
        y = stepperRow(g, "name.speed", x, y, width, "Animation speed", "For the rank and the name.",
                String.format(java.util.Locale.ROOT, "%.2gx", o.vipSpeed),
                () -> o.vipSpeed = Math.max(0.25, Math.round((o.vipSpeed - 0.25) * 4) / 4.0),
                () -> o.vipSpeed = Math.min(4, Math.round((o.vipSpeed + 0.25) * 4) / 4.0));
        y = toggleRow(g, "name.bold", x, y, width, "Bold name", "Thicker letters (the rank is always bold).",
                o.vipBold, v -> o.vipBold = v);
        y = actionRow(g, "name.save", x, y, width, "Show it to everyone",
                vip ? "Changes are sent by themselves; others see them within a minute."
                        : "VIP only (given by Eldritt).", "Send now", () -> {
                    if (!signedIn) {
                        notice("Not connected yet: join a server and try again.");
                        return;
                    }
                    com.eldrit.archfein.online.Online.sendVipStyle().whenComplete((ok, e) -> minecraft.execute(() ->
                            notice(e == null ? "Name style saved: everyone with Archfein sees it within a minute."
                                    : com.eldrit.archfein.online.Online.reason(e))));
                });
        if (com.eldrit.archfein.online.Online.admin()) {
            y = section(g, x, y + 4, width, "VIP (ELDRITT ONLY)");
            Draw.scaled(g, font, "/af vip give <player>  ·  /af vip take <player>  ·  /af vip list", x + 8, y + 2, 0.75f,
                    Theme.TEXT_DIM, false);
            y += 14;
        }
        return y;
    }

    private static com.eldrit.archfein.online.VipNames.Style previewStyle(Config.Online o) {
        return new com.eldrit.archfein.online.VipNames.Style(o.vipRank == null ? "" : o.vipRank, ints(o.vipRankColors),
                o.vipRankAnimation, ints(o.vipColors), o.vipAnimation, o.vipSpeed, o.vipBold);
    }

    private static int[] ints(List<String> hexes) {
        int[] out = hexes.stream().mapToInt(ArchScreen::rgb).toArray();
        return out.length == 0 ? new int[]{0xFF3B4E} : out;
    }

    private static int rgb(String hex) {
        try {
            return Integer.parseInt(hex.replace("#", ""), 16) & 0xFFFFFF;
        } catch (RuntimeException e) {
            return 0xFFFFFF;
        }
    }

    /** The rank text, typed in place (up to 8 characters; empty for no rank). */
    private int rankRow(GuiGraphicsExtractor g, int x, int y, int width, Config.Online o) {
        int rh = rowFrame(g, "name.rank", x, y, width, "Rank", "The tag in front of your name. Empty for none.");
        int fw = 80;
        int fx = x + width - fw - 8;
        int fy = y + 6;
        float focus = animate("name.rank.focus", editingRank ? 1f : 0f, 14f);
        float ho = hoverAnim("name.rank.field", fx, fy, fw, 14);
        Draw.roundRect(g, fx, fy, fw, 14, 4, Theme.FIELD);
        Draw.outline(g, fx, fy, fw, 14, 4, Draw.lerpColor(Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho),
                Theme.RED_BRIGHT, focus));
        String shown = editingRank ? rankText : (o.vipRank == null || o.vipRank.isEmpty() ? "none" : o.vipRank);
        Draw.text(g, font, shown, fx + 5, fy + 3, editingRank || !shown.equals("none") ? Theme.TEXT : Theme.TEXT_MUTED);
        if (editingRank && (System.currentTimeMillis() / 500) % 2 == 0) {
            Draw.rect(g, fx + 5 + font.width(shown), fy + 2, 1, 10, Theme.RED_BRIGHT);
        }
        hit(fx, fy, fw, 14, () -> {
            if (!editingRank) {
                editingRank = true;
                rankText = o.vipRank == null ? "" : o.vipRank;
            }
        });
        return y + rh + 3;
    }

    private void commitRank() {
        if (!editingRank) return;
        editingRank = false;
        Config.get().online.vipRank = rankText.strip();
        Config.save();
    }


    // ---- Colour editor ------------------------------------------------------------------------------

    private static final int MAX_COLOURS = 6;
    private static final String[][] PRESETS = {
            {"Fire", "#FF2A00", "#FF8A00", "#FFE45C"},
            {"Ocean", "#00FFC8", "#00C6FF", "#0050FF"},
            {"Sunset", "#FF5F6D", "#FFC371", "#B05CFF"},
            {"Toxic", "#C6FF00", "#2BFF88", "#00B36B"},
            {"Ice", "#FFFFFF", "#A6F0FF", "#55AAFF"},
            {"Royal", "#7B2FF7", "#F107A3"},
            {"Gold", "#FFF1A8", "#FFB800", "#FF8A00"},
            {"Blood", "#FF0033", "#8A0012"},
            {"Candy", "#FF77E9", "#77DDFF", "#FFF27A"},
            {"Void", "#2B0A3D", "#9D4EDD", "#E0AAFF"},
            {"Mint", "#3EECAC", "#EE74E1"},
            {"Rainbow", "#FF3B4E", "#FFB347", "#FFE45C", "#5BE38A", "#5599FF", "#B05CFF"},
    };
    /** Minecraft's own 16 chat colours. */
    private static final String[] MINECRAFT = {"#000000", "#0000AA", "#00AA00", "#00AAAA", "#AA0000", "#AA00AA",
            "#FFAA00", "#AAAAAA", "#555555", "#5555FF", "#55FF55", "#55FFFF", "#FF5555", "#FF55FF", "#FFFF55", "#FFFFFF"};

    private List<String> colours(String target) {
        Config.Online o = Config.get().online;
        return target.equals("rank") ? o.vipRankColors : o.vipColors;
    }

    private void setColours(String target, List<String> colours) {
        Config.Online o = Config.get().online;
        if (target.equals("rank")) o.vipRankColors = colours;
        else o.vipColors = colours;
    }

    /** The row of colour chips (click to edit, + to add), the presets under it and, when open, the picker. */
    private int colourEditor(GuiGraphicsExtractor g, String target, int x, int y, int width, String label,
                             String description) {
        List<String> colours = colours(target);
        int rh = rowFrame(g, "name." + target + ".colours", x, y, width, label, description);
        int chip = 14;
        int gap = 3;
        int n = colours.size();
        int slots = n + (n < MAX_COLOURS ? 1 : 0);
        int cx = x + width - 8 - slots * (chip + gap) + gap;
        int cy = y + (rh - chip) / 2;
        for (int i = 0; i < n; i++) {
            int px = cx + i * (chip + gap);
            boolean selected = target.equals(pickTarget) && i == pickIndex;
            float ho = hoverAnim("name." + target + ".chip" + i, px, cy, chip, chip);
            Draw.roundRect(g, px, cy, chip, chip, 3, 0xFF000000 | rgb(colours.get(i)));
            Draw.outline(g, px - 1, cy - 1, chip + 2, chip + 2, 4,
                    selected ? 0xFFFFFFFF : Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho));
            if (selected) Draw.outline(g, px - 2, cy - 2, chip + 4, chip + 4, 5, Theme.RED_BRIGHT);
            int index = i;
            hit(px, cy, chip, chip, () -> {
                click();
                if (selected) closePicker();
                else openPicker(target, index);
            });
        }
        if (n < MAX_COLOURS) {
            int px = cx + n * (chip + gap);
            float ho = hoverAnim("name." + target + ".add", px, cy, chip, chip);
            Draw.roundRect(g, px, cy, chip, chip, 3, Draw.lerpColor(0xFF24090D, 0xFF3A0F15, ho));
            Draw.outline(g, px, cy, chip, chip, 3, Draw.lerpColor(Theme.CARD_BORDER, Theme.RED_BRIGHT, ho));
            Draw.centered(g, font, "+", px + chip / 2 + 1, cy + 3, Theme.TEXT);
            hit(px, cy, chip, chip, () -> {
                click();
                List<String> list = new ArrayList<>(colours(target));
                list.add(nextColour(list.getLast()));
                setColours(target, list);
                openPicker(target, list.size() - 1);
                Config.save();
            });
        }
        y += rh + 3;
        y = presetRow(g, target, x, y, width);
        if (target.equals(pickTarget)) y = picker(g, target, x, y, width);
        return y;
    }

    /** Ready-made gradients, each drawn as itself. */
    private int presetRow(GuiGraphicsExtractor g, String target, int x, int y, int width) {
        int labelW = 34;
        Draw.scaled(g, font, "Presets", x + 8, y + 3, 0.7f, Theme.TEXT_MUTED, false);
        int perRow = 6;
        int gap = 3;
        int pw = (width - 16 - labelW - (perRow - 1) * gap) / perRow;
        int ph = 12;
        for (int i = 0; i < PRESETS.length; i++) {
            String[] preset = PRESETS[i];
            int px = x + 8 + labelW + (i % perRow) * (pw + gap);
            int py = y + (i / perRow) * (ph + gap);
            int stops = preset.length - 1;
            if (stops == 1) {
                Draw.rect(g, px, py, pw, ph, 0xFF000000 | rgb(preset[1]));
            } else {
                for (int s = 0; s < stops - 1; s++) {
                    int sx0 = px + s * pw / (stops - 1);
                    int sx1 = px + (s + 1) * pw / (stops - 1);
                    Draw.hGradient(g, sx0, py, sx1 - sx0, ph, 0xFF000000 | rgb(preset[s + 1]),
                            0xFF000000 | rgb(preset[s + 2]));
                }
            }
            float ho = hoverAnim("name." + target + ".preset" + i, px, py, pw, ph);
            Draw.outline(g, px - 1, py - 1, pw + 2, ph + 2, 2, Draw.lerpColor(0x60000000, 0xFFFFFFFF, ho));
            Draw.scaled(g, font, preset[0], px + pw / 2f - font.width(preset[0]) * 0.35f, py + 3, 0.7f, 0xFFFFFFFF, true);
            hit(px, py, pw, ph, () -> {
                click();
                setColours(target, new ArrayList<>(List.of(preset).subList(1, preset.length)));
                if (target.equals(pickTarget)) openPicker(target, Math.min(pickIndex, preset.length - 2));
                Config.save();
            });
        }
        int rows = (PRESETS.length + perRow - 1) / perRow;
        return y + rows * (ph + gap) + 4;
    }

    /** Saturation/brightness square, hue bar, hex field and Minecraft's colours for the chosen chip. */
    private int picker(GuiGraphicsExtractor g, String target, int x, int y, int width) {
        List<String> colours = colours(target);
        if (pickIndex >= colours.size()) pickIndex = colours.size() - 1;
        int ph = 74;
        card(g, x, y, width, ph);

        svX = x + 8;
        svY = y + 8;
        svW = 110;
        svH = ph - 16;
        for (int c = 0; c < svW; c++) {
            int top = 0xFF000000 | hsv(pickH, c / (float) (svW - 1), 1f);
            g.fillGradient(svX + c, svY, svX + c + 1, svY + svH, Draw.fade(top), Draw.fade(0xFF000000));
        }
        int kx = svX + Math.round(pickS * (svW - 1));
        int ky = svY + Math.round((1 - pickV) * (svH - 1));
        ring(g, kx, ky);
        hit(svX, svY, svW, svH, () -> {
            dragger = () -> {
                pickS = Math.clamp((mx - svX) / (float) (svW - 1), 0f, 1f);
                pickV = 1f - Math.clamp((my - svY) / (float) (svH - 1), 0f, 1f);
                applyPick();
            };
            dragger.run();
        });

        hueX = svX + svW + 6;
        hueY = svY;
        hueH = svH;
        for (int r = 0; r < hueH; r++) {
            Draw.rect(g, hueX, hueY + r, HUE_W, 1, 0xFF000000 | hsv(r / (float) hueH, 1f, 1f));
        }
        int hy = hueY + Math.round(pickH * (hueH - 1));
        Draw.rect(g, hueX - 2, hy - 1, HUE_W + 4, 3, 0xFF000000);
        Draw.rect(g, hueX - 1, hy, HUE_W + 2, 1, 0xFFFFFFFF);
        hit(hueX - 2, hueY, HUE_W + 4, hueH, () -> {
            dragger = () -> {
                pickH = Math.clamp((my - hueY) / (float) (hueH - 1), 0f, 0.999f);
                applyPick();
            };
            dragger.run();
        });

        int rx = hueX + HUE_W + 10;
        hexField(g, rx, y + 8, colours.get(pickIndex));
        int bx = rx + 64;
        if (colours.size() > 1) {
            bx = button(g, "name.pick.remove", bx, y + 8, "Remove", false, () -> {
                List<String> list = new ArrayList<>(colours(target));
                list.remove(pickIndex);
                setColours(target, list);
                closePicker();
            }) + 4;
        }
        button(g, "name.pick.done", bx, y + 8, "Done", true, this::closePicker);

        Draw.scaled(g, font, "Minecraft colours", rx, y + 28, 0.7f, Theme.TEXT_MUTED, false);
        int sw = 10;
        int sg = 2;
        for (int i = 0; i < MINECRAFT.length; i++) {
            String hex = MINECRAFT[i];
            int px = rx + (i % 8) * (sw + sg);
            int py = y + 36 + (i / 8) * (sw + sg);
            float ho = hoverAnim("name.mc" + i, px, py, sw, sw);
            Draw.rect(g, px, py, sw, sw, 0xFF000000 | rgb(hex));
            Draw.outline(g, px - 1, py - 1, sw + 2, sw + 2, 1, Draw.lerpColor(Theme.CARD_BORDER, 0xFFFFFFFF, ho));
            hit(px, py, sw, sw, () -> {
                click();
                setPick(hex);
                Config.save();
            });
        }
        Draw.scaled(g, font, "Drag in the square and bar, or type / paste a hex.", rx, y + ph - 9, 0.65f,
                Theme.TEXT_MUTED, false);
        return y + ph + 4;
    }

    private void ring(GuiGraphicsExtractor g, int x, int y) {
        Draw.rect(g, x - 3, y - 3, 7, 1, 0xFF000000);
        Draw.rect(g, x - 3, y + 3, 7, 1, 0xFF000000);
        Draw.rect(g, x - 3, y - 3, 1, 7, 0xFF000000);
        Draw.rect(g, x + 3, y - 3, 1, 7, 0xFF000000);
        Draw.rect(g, x - 2, y - 2, 5, 1, 0xFFFFFFFF);
        Draw.rect(g, x - 2, y + 2, 5, 1, 0xFFFFFFFF);
        Draw.rect(g, x - 2, y - 2, 1, 5, 0xFFFFFFFF);
        Draw.rect(g, x + 2, y - 2, 1, 5, 0xFFFFFFFF);
    }

    private void hexField(GuiGraphicsExtractor g, int fx, int fy, String current) {
        int fw = 60;
        float focus = animate("name.hex.focus", editingHex ? 1f : 0f, 14f);
        float ho = hoverAnim("name.hex.field", fx, fy, fw, 14);
        Draw.roundRect(g, fx, fy, fw, 14, 4, Theme.FIELD);
        Draw.outline(g, fx, fy, fw, 14, 4, Draw.lerpColor(Draw.lerpColor(Theme.CARD_BORDER, Theme.CARD_BORDER_HOVER, ho),
                Theme.RED_BRIGHT, focus));
        Draw.rect(g, fx + 3, fy + 3, 8, 8, 0xFF000000 | rgb(current));
        String shown = editingHex ? "#" + hexText : current;
        boolean valid = !editingHex || hexText.matches("[0-9a-fA-F]{6}");
        Draw.text(g, font, shown, fx + 14, fy + 3, valid ? Theme.TEXT : Theme.LOSS);
        if (editingHex && (System.currentTimeMillis() / 500) % 2 == 0) {
            Draw.rect(g, fx + 14 + font.width(shown), fy + 2, 1, 10, Theme.RED_BRIGHT);
        }
        hit(fx, fy, fw, 14, () -> {
            if (!editingHex) {
                editingHex = true;
                hexText = current.substring(1);
            }
        });
    }

    private void commitHex() {
        if (!editingHex) return;
        editingHex = false;
        if (!hexText.matches("[0-9a-fA-F]{6}")) notice("\"#" + hexText + "\" isn't a colour; type 6 hex digits, like FF8A3D.");
        Config.save();
    }

    /** Typed or pasted text into the hex field; a complete code applies at once. */
    private void typeHex(String typed) {
        for (char ch : typed.toCharArray()) {
            if (Character.digit(ch, 16) >= 0 && hexText.length() < 6) hexText += ch;
        }
        if (hexText.length() == 6) setPick("#" + hexText);
    }

    private void openPicker(String target, int index) {
        commitHex();
        pickTarget = target;
        pickIndex = index;
        float[] hsb = java.awt.Color.RGBtoHSB(0, 0, 0, null);
        int c = rgb(colours(target).get(index));
        java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, hsb);
        pickH = hsb[0];
        pickS = hsb[1];
        pickV = hsb[2];
    }

    private void closePicker() {
        commitHex();
        pickTarget = null;
        Config.save();
    }

    /** Sets the chosen chip to {@code hex} and moves the picker to it. */
    private void setPick(String hex) {
        if (pickTarget == null) return;
        List<String> list = new ArrayList<>(colours(pickTarget));
        list.set(pickIndex, hex.toUpperCase(java.util.Locale.ROOT));
        setColours(pickTarget, list);
        openPicker(pickTarget, pickIndex);
    }

    /** Writes the picker's hue/saturation/brightness into the chosen chip. */
    private void applyPick() {
        if (pickTarget == null) return;
        editingHex = false;
        List<String> list = new ArrayList<>(colours(pickTarget));
        list.set(pickIndex, String.format(java.util.Locale.ROOT, "#%06X", hsv(pickH, pickS, pickV)));
        setColours(pickTarget, list);
    }

    /** A new colour for +: the last one, turned a little around the colour wheel. */
    private static String nextColour(String last) {
        int c = rgb(last);
        float[] hsb = java.awt.Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
        if (hsb[1] < 0.15f) return "#FF3B4E";
        return String.format(java.util.Locale.ROOT, "#%06X", hsv((hsb[0] + 0.12f) % 1f, hsb[1], Math.max(0.6f, hsb[2])));
    }

    private static int hsv(float h, float s, float v) {
        return java.awt.Color.HSBtoRGB(h, s, v) & 0xFFFFFF;
    }

    /** The animation picker: click for the next one; its row says what it looks like. */
    private int animationRow(GuiGraphicsExtractor g, String id, int x, int y, int width, String label, String value,
                             java.util.function.Consumer<String> set) {
        List<String> all = com.eldrit.archfein.online.VipNames.ANIMATIONS.stream().filter(a -> !a.equals("gradient")).toList();
        String current = value.equals("gradient") ? "none" : value;
        return choiceRow(g, id, x, y, width, label,
                com.eldrit.archfein.online.VipNames.animationLabel(current, true),
                com.eldrit.archfein.online.VipNames.animationLabel(current, false),
                () -> set.accept(all.get((Math.max(0, all.indexOf(current)) + 1) % all.size())));
    }


    // ---- Notices ----------------------------------------------------------------------------------

    private void notice(String text) {
        notice = text;
        noticeAt = System.currentTimeMillis();
    }

    private void noticeBar(GuiGraphicsExtractor g) {
        if (notice == null) return;
        long age = System.currentTimeMillis() - noticeAt;
        if (age > 3200) {
            notice = null;
            return;
        }
        float a = Math.min(Anim.easeOutCubic(age / 200f), 1f - Anim.easeOutCubic((age - 2800) / 400f));
        int nw = font.width(notice) + 20;
        int nx = x0 + (w - nw) / 2;
        int ny = y0 + h - 24 + Math.round((1 - a) * 6);
        float saved = Draw.alpha;
        Draw.alpha = saved * a;
        Draw.roundRect(g, nx, ny, nw, 16, 5, 0xFF2A0A0F, 0xFF1A0609);
        Draw.outline(g, nx, ny, nw, 16, 5, Theme.RED);
        Draw.centered(g, font, notice, nx + nw / 2, ny + 4, Theme.TEXT);
        Draw.alpha = saved;
    }

    private void revalue() {
        notice("Re-valuing with today's prices…");
        Tracker.revalue().thenAccept(n -> notice("Re-valued: " + n + " items priced."));
    }

    // ---- Helpers ----------------------------------------------------------------------------------

    private static int netColour(double net) {
        return net > 0.5 ? Theme.GAIN : net < -0.5 ? Theme.LOSS : Theme.TEXT;
    }

    private void hit(int x, int y, int hw, int hh, Runnable action) {
        nextHits.add(new Hit(x, y, hw, hh, action, drawingContent));
    }

    /** Hovered when the mouse is on it and, for page content, inside the visible scroll area. */
    private float hoverAnim(String id, int x, int y, int hw, int hh) {
        boolean over = mx >= x && mx < x + hw && my >= y && my < y + hh;
        if (drawingContent && !inView(my)) over = false;
        return hoverAnim(id, x, y, hw, hh, over);
    }

    private float hoverAnim(String id, int x, int y, int hw, int hh, boolean over) {
        return animate(id, over ? 1f : 0f, 18f);
    }

    private float animate(String id, float target, float speed) {
        float value = Anim.approach(hover.getOrDefault(id, target), target, speed, dt);
        hover.put(id, value);
        return value;
    }

    private void click() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    // ---- Input ------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return super.mouseClicked(event, doubleClick);
        double x = event.x();
        double y = event.y();
        boolean wasEditing = editingThreshold;
        boolean wasEditingRank = editingRank;
        boolean wasEditingHex = editingHex;
        mx = (int) x;
        my = (int) y;
        // Later hits are drawn on top; check them first.
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (!hit.contains(x, y)) continue;
            // Page content scrolls under the header; only its visible part takes clicks.
            if (hit.content() && !inView(y)) continue;
            if (wasEditing) commitThreshold();
            if (wasEditingRank) commitRank();
            if (wasEditingHex) commitHex();
            hit.action().run();
            return true;
        }
        if (wasEditing) commitThreshold();
        if (wasEditingRank) commitRank();
        if (wasEditingHex) commitHex();
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragger == null) return super.mouseDragged(event, dx, dy);
        mx = (int) event.x();
        my = (int) event.y();
        dragger.run();
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (dragger == null) return super.mouseReleased(event);
        dragger = null;
        Config.save();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        float target = scrollTarget.getOrDefault(page, 0f) - (float) scrollY * 24f;
        scrollTarget.put(page, Math.max(0, target));
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (editingHex) {
            int key = event.key();
            if (event.isPaste()) {
                typeHex(minecraft.keyboardHandler.getClipboard().strip());
            } else if (key == Keys.BACKSPACE) {
                if (!hexText.isEmpty()) hexText = hexText.substring(0, hexText.length() - 1);
            } else if (key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.TAB) {
                commitHex();
            } else if (key == Keys.ESCAPE) {
                editingHex = false;
            }
            return true;
        }
        if (editingRank) {
            int key = event.key();
            if (key == Keys.BACKSPACE) {
                if (!rankText.isEmpty()) rankText = rankText.substring(0, rankText.length() - 1);
            } else if (key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.TAB) {
                commitRank();
            } else if (key == Keys.ESCAPE) {
                editingRank = false;
            }
            return true;
        }
        if (editingThreshold) {
            int key = event.key();
            if (key == Keys.BACKSPACE) {
                if (!thresholdText.isEmpty()) thresholdText = thresholdText.substring(0, thresholdText.length() - 1);
                return true;
            }
            if (key == Keys.ENTER || key == Keys.KP_ENTER || key == Keys.TAB) {
                commitThreshold();
                return true;
            }
            if (key == Keys.ESCAPE) {
                editingThreshold = false;
                return true;
            }
            return true;
        }
        int key = event.key();
        if (key >= Keys.NUM_1 && key < Keys.NUM_1 + Page.values().length) {
            switchTo(Page.values()[key - Keys.NUM_1]);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (editingHex) {
            typeHex(event.codepointAsString());
            return true;
        }
        if (editingRank) {
            String typed = event.codepointAsString();
            if (typed.matches("[A-Za-z0-9+_!*#-]") && rankText.length() < 8) rankText += typed;
            return true;
        }
        if (!editingThreshold) return super.charTyped(event);
        String typed = event.codepointAsString();
        if (typed.matches("[0-9.,kmbtKMBT]") && thresholdText.length() < 14) thresholdText += typed;
        return true;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        commitThreshold();
        commitRank();
        commitHex();
        Config.save();
        Tracker.markDirty();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }
}
