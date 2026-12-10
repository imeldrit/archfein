package com.eldrit.archfein.achievements;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DyeTierTest {
    /** Dyes are the rarest drops, so their achievements sit alone at the top tier. */
    @Test
    void dyesAreDivineAndAlone() {
        assertEquals(Achievements.Tier.DIVINE, Achievements.byId("double_dye").tier());
        assertEquals(Achievements.Tier.DIVINE, Achievements.byId("delete_dye").tier());
        Achievements.ALL.stream().filter(a -> a.tier() == Achievements.Tier.DIVINE)
                .forEach(a -> org.junit.jupiter.api.Assertions.assertTrue(a.id().contains("dye"), a.id()));
    }

    @Test
    void oddsParse() {
        assertEquals(100_000, Achievements.oddsDenominator("1/100,000 (0.001%)"));
        assertEquals(2_500_000, Achievements.oddsDenominator("1/2.5m (0.00004%)"));
        assertEquals(0, Achievements.oddsDenominator(null));
    }
}
