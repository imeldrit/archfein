package com.eldrit.archfein.hud;

import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.gui.Draw;
import com.eldrit.archfein.gui.Keys;
import com.eldrit.archfein.gui.Theme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Placing the HUD: drag it anywhere, scroll over it (or drag its corner) to resize, R to reset, Esc when done.
 */
public final class HudEditScreen extends Screen {
    private static final double SCALE_STEP = 0.05;
    private static final double MIN_SCALE = 0.5;
    private static final double MAX_SCALE = 2.5;
    private static final int HANDLE = 6;

    private final Screen parent;
    private boolean dragging;
    private boolean resizing;
    private double grabX;
    private double grabY;

    public HudEditScreen(Screen parent) {
        super(Component.literal("Move Archfein HUD"));
        this.parent = parent;
    }

    private Ledger ledger() {
        return TrackerHud.ledger();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // A light tint and a grid, no blur: the HUD gets placed against the game as it'll be seen.
        g.fill(0, 0, width, height, 0x50100204);
        for (int x = 0; x < width; x += 20) g.fill(x, 0, x + 1, height, 0x0FFFFFFF);
        for (int y = 0; y < height; y += 20) g.fill(0, y, width, y + 1, 0x0FFFFFFF);
        g.fill(width / 2, 0, width / 2 + 1, height, 0x30E0243A);
        g.fill(0, height / 2, width, height / 2 + 1, 0x30E0243A);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int[] at = TrackerHud.position(width, height, ledger());
        boolean over = contains(at, mouseX, mouseY);
        TrackerHud.draw(g, minecraft, ledger(), over || dragging || resizing);

        // Resize handle in the bottom-right corner.
        boolean overHandle = overHandle(at, mouseX, mouseY);
        int hx = at[0] + at[2] - HANDLE;
        int hy = at[1] + at[3] - HANDLE;
        g.fill(hx, hy, hx + HANDLE, hy + HANDLE, overHandle || resizing ? Theme.RED_BRIGHT : Theme.RED_DARK);

        // Help banner at the bottom (pop-ups use the top right).
        int scale = (int) Math.round(Config.get().hud.scale * 100);
        String help = "Drag to move · Scroll or drag the corner to resize (" + scale + "%)";
        int bw = font.width(help) + 20;
        int by = height - 32;
        Draw.roundRect(g, width / 2 - bw / 2, by, bw, 26, 5, Theme.WINDOW_TOP, Theme.WINDOW_BOTTOM);
        Draw.outline(g, width / 2 - bw / 2, by, bw, 26, 5, Theme.WINDOW_BORDER);
        Draw.centered(g, font, help, width / 2, by + 4, Theme.TEXT);
        Draw.centered(g, font, "R to reset · Esc when done", width / 2, by + 15, Theme.TEXT_DIM);
        // Pop-ups normally ride on the HUD layer, which isn't drawn under a screen.
        Popups.extract(g, minecraft);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() != 0) return false;
        int[] at = TrackerHud.position(width, height, ledger());
        if (overHandle(at, event.x(), event.y())) {
            resizing = true;
            return true;
        }
        if (!contains(at, event.x(), event.y())) return false;
        dragging = true;
        grabX = event.x() - at[0];
        grabY = event.y() - at[1];
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        Config.Hud hud = Config.get().hud;
        if (resizing) {
            int[] at = TrackerHud.position(width, height, ledger());
            double wanted = (event.x() - at[0]) / TrackerHud.WIDTH;
            hud.scale = Math.clamp(Math.round(wanted * 20) / 20.0, MIN_SCALE, MAX_SCALE);
            return true;
        }
        if (!dragging) return false;
        hud.x = Math.clamp((event.x() - grabX) / width, 0.0, 1.0);
        hud.y = Math.clamp((event.y() - grabY) / height, 0.0, 1.0);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!dragging && !resizing) return false;
        dragging = false;
        resizing = false;
        // Keep the stored spot where it was actually drawn (it's held on screen at the edges).
        int[] at = TrackerHud.position(width, height, ledger());
        Config.get().hud.x = at[0] / (double) width;
        Config.get().hud.y = at[1] / (double) height;
        Config.save();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!contains(TrackerHud.position(width, height, ledger()), mouseX, mouseY)) return false;
        Config.Hud hud = Config.get().hud;
        hud.scale = Math.clamp(Math.round((hud.scale + Math.signum(scrollY) * SCALE_STEP) * 20) / 20.0, MIN_SCALE,
                MAX_SCALE);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == Keys.R) {
            Config.Hud defaults = new Config.Hud();
            Config.get().hud.x = defaults.x;
            Config.get().hud.y = defaults.y;
            Config.get().hud.scale = defaults.scale;
            Config.save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        Config.save();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    private static boolean contains(int[] at, double x, double y) {
        return x >= at[0] && y >= at[1] && x < at[0] + at[2] && y < at[1] + at[3];
    }

    private static boolean overHandle(int[] at, double x, double y) {
        int hx = at[0] + at[2] - HANDLE;
        int hy = at[1] + at[3] - HANDLE;
        return x >= hx - 2 && y >= hy - 2 && x < hx + HANDLE + 2 && y < hy + HANDLE + 2;
    }
}
