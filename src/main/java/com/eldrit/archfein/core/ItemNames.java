package com.eldrit.archfein.core;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** One spelling for an item name, so chat names, SkyCofl names and achievement names compare equal. */
public final class ItemNames {
    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern NOT_WORD = Pattern.compile("[^a-z0-9]+");

    private ItemNames() {
    }

    /** "§6Necron's Handle" and "necrons handle" both become "necrons handle"; stars and symbols are dropped. */
    public static String normalize(String name) {
        if (name == null) return "";
        String text = FORMATTING.matcher(name).replaceAll("");
        text = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        text = text.replace("'", "").replace("’", "");
        return NOT_WORD.matcher(text).replaceAll(" ").strip();
    }
}
