package com.eldrit.archfein.util;

import com.eldrit.archfein.Archfein;

import java.lang.reflect.Method;
import java.nio.file.Path;

/**
 * Opens a folder in the system file manager. Minecraft moved this between versions ({@code Util.getPlatform().openPath}
 * in 26.2, {@code Blaze3D.openPath} in 26.3), so it is looked up once at run time and the same jar works on both.
 */
public final class Folders {
    private Folders() {}

    public static void open(Path folder) {
        try {
            Class<?> blaze = Class.forName("com.mojang.blaze3d.Blaze3D");
            blaze.getMethod("openPath", Path.class).invoke(null, folder);
            return;
        } catch (ReflectiveOperationException ignored) {
            // Not 26.3: fall through to the older place.
        }
        try {
            Class<?> util = Class.forName("net.minecraft.util.Util");
            Method platform = util.getMethod("getPlatform");
            Object os = platform.invoke(null);
            // The declared enum type, not os.getClass(): a constant with a body is a hidden subclass.
            Method open = platform.getReturnType().getMethod("openPath", Path.class);
            open.invoke(os, folder);
        } catch (ReflectiveOperationException e) {
            Archfein.LOG.warn("Couldn't open {}: {}", folder, e.toString());
        }
    }
}
