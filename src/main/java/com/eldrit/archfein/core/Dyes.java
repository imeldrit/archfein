package com.eldrit.archfein.core;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which dyes count as rare drops. Dyes you can simply buy (the Pure dyes, Bingo Blue, Chocolate) don't: they get no
 * Divine achievement, Hall of Fame spot or Medal clip of their own. The list is editable in settings.json
 * ({@code purchasableDyes}).
 */
public final class Dyes {
    public static final List<String> DEFAULT_PURCHASABLE = List.of(
            "Pure Black Dye", "Pure White Dye", "Pure Blue Dye", "Pure Yellow Dye", "Bingo Blue Dye", "Chocolate Dye");

    private static volatile Set<String> purchasable = normalized(DEFAULT_PURCHASABLE);

    private Dyes() {
    }

    /** Called when settings load. */
    public static void setPurchasable(List<String> names) {
        purchasable = normalized(names == null ? DEFAULT_PURCHASABLE : names);
    }

    /** "Celeste Dye" yes; "Bucket of Dye" (an item, not a dye) no. */
    public static boolean isDye(String item) {
        String name = ItemNames.normalize(item);
        return name.endsWith(" dye") && !name.endsWith(" of dye");
    }

    /** A dye that can only be found, not bought. */
    public static boolean isRareDye(String item) {
        return isDye(item) && !purchasable.contains(ItemNames.normalize(item));
    }

    private static Set<String> normalized(List<String> names) {
        return names.stream().map(ItemNames::normalize).collect(Collectors.toUnmodifiableSet());
    }
}
