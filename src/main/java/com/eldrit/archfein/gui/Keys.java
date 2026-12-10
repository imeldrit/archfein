package com.eldrit.archfein.gui;

/**
 * GLFW key codes. Spelled out instead of importing org.lwjgl.glfw.GLFW, which isn't on 26.3's compile classpath;
 * the numbers themselves are GLFW's stable constants.
 */
public final class Keys {
    public static final int R = 82;
    public static final int NUM_1 = 49;
    public static final int NUM_4 = 52;
    public static final int ESCAPE = 256;
    public static final int ENTER = 257;
    public static final int TAB = 258;
    public static final int BACKSPACE = 259;
    public static final int KP_ENTER = 335;

    private Keys() {
    }
}
