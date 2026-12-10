package com.eldrit.archfein.gui;

/** The red-and-black palette (ARGB). */
public final class Theme {
    private Theme() {
    }

    // Surfaces, darkest first.
    public static final int BACKDROP = 0xB0050002;
    public static final int WINDOW_TOP = 0xF5180709;
    public static final int WINDOW_BOTTOM = 0xF50A0405;
    public static final int WINDOW_BORDER = 0xFF3A1216;
    public static final int HEADER_TOP = 0xFF3B0A10;
    public static final int HEADER_BOTTOM = 0xFF160608;
    public static final int CARD_TOP = 0xFF1E0B0E;
    public static final int CARD_BOTTOM = 0xFF140709;
    public static final int CARD_HOVER_TOP = 0xFF2E0F14;
    public static final int CARD_HOVER_BOTTOM = 0xFF1D090C;
    public static final int CARD_BORDER = 0xFF3D161B;
    public static final int CARD_BORDER_HOVER = 0xFFB3202F;
    public static final int FIELD = 0xFF0D0405;
    public static final int DIVIDER = 0xFF2C1013;
    public static final int SHADOW = 0x60000000;

    // Accents.
    public static final int RED = 0xFFE0243A;
    public static final int RED_BRIGHT = 0xFFFF4D5E;
    public static final int RED_DARK = 0xFF8A0F1C;
    public static final int CRIMSON_GLOW = 0x40E0243A;
    public static final int EMBER = 0xFFFF7A45;
    public static final int GOLD = 0xFFFFC34D;

    // Text.
    public static final int TEXT = 0xFFF4ECEC;
    public static final int TEXT_DIM = 0xFFB59EA0;
    public static final int TEXT_MUTED = 0xFF7D6567;

    // Meaning.
    public static final int GAIN = 0xFF5BE38A;
    public static final int LOSS = 0xFFFF4D5E;
    public static final int DOUBLED = 0xFFFFC34D;
    public static final int DELETED = 0xFFFF4D5E;
}
