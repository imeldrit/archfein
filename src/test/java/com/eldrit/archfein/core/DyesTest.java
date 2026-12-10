package com.eldrit.archfein.core;

import com.eldrit.archfein.achievements.Achievements;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DyesTest {
    @Test
    void purchasableDyesAreNotRare() {
        Dyes.setPurchasable(Dyes.DEFAULT_PURCHASABLE);
        for (String dye : List.of("Chocolate Dye", "Pure Black Dye", "Pure White Dye", "Bingo Blue Dye",
                "Pure Blue Dye", "Pure Yellow Dye")) {
            assertTrue(Dyes.isDye(dye));
            assertFalse(Dyes.isRareDye(dye), dye);
            assertFalse(Achievements.isNamedRare(dye), dye);
        }
        assertTrue(Dyes.isRareDye("Archfiend Dye"));
        assertTrue(Dyes.isRareDye("Celeste Dye"));
        assertFalse(Dyes.isRareDye("Bucket of Dye"));
    }

    @Test
    void listIsEditable() {
        Dyes.setPurchasable(List.of("Celeste Dye"));
        assertFalse(Dyes.isRareDye("Celeste Dye"));
        assertTrue(Dyes.isRareDye("Pure Black Dye"));
        Dyes.setPurchasable(Dyes.DEFAULT_PURCHASABLE);
    }
}
