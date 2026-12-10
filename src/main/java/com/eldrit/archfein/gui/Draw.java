package com.eldrit.archfein.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/**
 * Shapes built from plain fills: rounded rectangles (one strip per corner row), vertical and horizontal gradients,
 * outlines, glows. Everything takes a global {@link #alpha} so whole screens can fade in.
 */
public final class Draw {
    /** Multiplies every colour's alpha; set by screens while they fade. */
    public static float alpha = 1f;

    private Draw() {
    }

    public static int fade(int argb) {
        if (alpha >= 0.999f) return argb;
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.clamp(alpha, 0f, 1f));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int withAlpha(int argb, float factor) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.clamp(factor, 0f, 1f));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int lerpColor(int from, int to, float t) {
        t = Math.clamp(t, 0f, 1f);
        int a = lerp((from >>> 24) & 0xFF, (to >>> 24) & 0xFF, t);
        int r = lerp((from >> 16) & 0xFF, (to >> 16) & 0xFF, t);
        int g = lerp((from >> 8) & 0xFF, (to >> 8) & 0xFF, t);
        int b = lerp(from & 0xFF, to & 0xFF, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int lerp(int a, int b, float t) {
        return Math.round(a + (b - a) * t);
    }

    /** How far in from the edge row {@code row} of a corner of radius {@code r} starts. */
    private static int inset(int r, int row) {
        double dy = r - row - 0.5;
        return (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
    }

    public static void rect(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        g.fill(x, y, x + w, y + h, fade(color));
    }

    public static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        roundRect(g, x, y, w, h, r, color, color);
    }

    /** A rounded rectangle with a top-to-bottom gradient. */
    public static void roundRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int top, int bottom) {
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            g.fillGradient(x, y, x + w, y + h, fade(top), fade(bottom));
            return;
        }
        for (int row = 0; row < r; row++) {
            int in = inset(r, row);
            int cTop = lerpColor(top, bottom, (row + 0.5f) / h);
            int cBottom = lerpColor(top, bottom, (h - row - 0.5f) / h);
            g.fill(x + in, y + row, x + w - in, y + row + 1, fade(cTop));
            g.fill(x + in, y + h - row - 1, x + w - in, y + h - row, fade(cBottom));
        }
        g.fillGradient(x, y + r, x + w, y + h - r, fade(lerpColor(top, bottom, r / (float) h)),
                fade(lerpColor(top, bottom, (h - r) / (float) h)));
    }

    /** A one-pixel rounded outline. */
    public static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color) {
        if (w <= 0 || h <= 0) return;
        r = Math.min(r, Math.min(w, h) / 2);
        int c = fade(color);
        int in0 = r > 0 ? inset(r, 0) : 0;
        g.fill(x + in0, y, x + w - in0, y + 1, c);
        g.fill(x + in0, y + h - 1, x + w - in0, y + h, c);
        g.fill(x, y + r, x + 1, y + h - r, c);
        g.fill(x + w - 1, y + r, x + w, y + h - r, c);
        for (int row = 0; row < r; row++) {
            int in = inset(r, row);
            int next = row + 1 < r ? inset(r, row + 1) : 0;
            // Each corner row covers the pixels between its own inset and the next row's, so the arc is unbroken.
            // Top-left, top-right, bottom-left, bottom-right.
            g.fill(x + next, y + row, x + in + 1, y + row + 1, c);
            g.fill(x + w - in - 1, y + row, x + w - next, y + row + 1, c);
            g.fill(x + next, y + h - row - 1, x + in + 1, y + h - row, c);
            g.fill(x + w - in - 1, y + h - row - 1, x + w - next, y + h - row, c);
        }
    }

    /** Soft glow: a few widening, fading rounded rectangles behind a shape. */
    public static void glow(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int color, int size) {
        for (int i = size; i >= 1; i--) {
            float f = 1f - i / (float) (size + 1);
            roundRect(g, x - i, y - i, w + 2 * i, h + 2 * i, r + i, withAlpha(color, f * f * 0.6f));
        }
    }

    public static void shadow(GuiGraphicsExtractor g, int x, int y, int w, int h, int r) {
        glow(g, x, y + 2, w, h, r, Theme.SHADOW, 4);
    }

    /** Left-to-right gradient in vertical strips. */
    public static void hGradient(GuiGraphicsExtractor g, int x, int y, int w, int h, int left, int right) {
        if (w <= 0 || h <= 0) return;
        int strips = Math.min(w, 48);
        for (int i = 0; i < strips; i++) {
            int x0 = x + w * i / strips;
            int x1 = x + w * (i + 1) / strips;
            g.fill(x0, y, x1, y + h, fade(lerpColor(left, right, (i + 0.5f) / strips)));
        }
    }

    public static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        if (((fade(color) >>> 24) & 0xFF) < 8) return;
        g.text(font, text, x, y, fade(color), false);
    }

    public static void textShadow(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        if (((fade(color) >>> 24) & 0xFF) < 8) return;
        g.text(font, text, x, y, fade(color), true);
    }

    public static void centered(GuiGraphicsExtractor g, Font font, String text, int cx, int y, int color) {
        text(g, font, text, cx - font.width(text) / 2, y, color);
    }

    public static void right(GuiGraphicsExtractor g, Font font, String text, int rightX, int y, int color) {
        text(g, font, text, rightX - font.width(text), y, color);
    }

    /** Text drawn at a scale, its top-left corner at (x, y). */
    public static void scaled(GuiGraphicsExtractor g, Font font, String text, float x, float y, float scale, int color,
                              boolean shadow) {
        if (((fade(color) >>> 24) & 0xFF) < 8) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, fade(color), shadow);
        g.pose().popMatrix();
    }

    /** Each letter shaded from one colour to another. */
    public static void gradientText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int from, int to,
                                    boolean shadow) {
        int n = Math.max(1, text.length() - 1);
        int at = x;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            int c = fade(lerpColor(from, to, i / (float) n));
            if (((c >>> 24) & 0xFF) >= 8) g.text(font, ch, at, y, c, shadow);
            at += font.width(ch);
        }
    }

    /** An item icon, only once the screen is mostly visible (items can't fade). */
    public static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        if (alpha > 0.55f) g.item(stack, x, y);
    }

    /** Cuts text to fit, with an ellipsis. */
    public static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }
}
