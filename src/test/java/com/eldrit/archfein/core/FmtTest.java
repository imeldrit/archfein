package com.eldrit.archfein.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FmtTest {
    @Test
    void coins() {
        assertEquals("0", Fmt.coins(0));
        assertEquals("999", Fmt.coins(999));
        assertEquals("1.23k", Fmt.coins(1_234));
        assertEquals("30M", Fmt.coins(30_000_000));
        assertEquals("1.6B", Fmt.coins(1_600_000_000));
        assertEquals("38.2M", Fmt.coins(38_220_000));
        assertEquals("250k", Fmt.coins(250_000));
        assertEquals("-17.3M", Fmt.coins(-17_334_806.4));
    }

    @Test
    void signed() {
        assertEquals("+1.5M", Fmt.signedCoins(1_500_000));
        assertEquals("-30M", Fmt.signedCoins(-30_000_000));
        assertEquals("0", Fmt.signedCoins(0.2));
    }

    @Test
    void parse() {
        assertEquals(30_000_000, Fmt.parseCoins("30m"));
        assertEquals(1_500_000_000, Fmt.parseCoins("1.5B"));
        assertEquals(500_000, Fmt.parseCoins("500k"));
        assertEquals(30_000_000, Fmt.parseCoins("30,000,000"));
        assertEquals(-1, Fmt.parseCoins("lots"));
        assertEquals(-1, Fmt.parseCoins(""));
    }

    @Test
    void names() {
        assertEquals("necrons handle", ItemNames.normalize("§6Necron's Handle"));
        assertEquals("golden dragon", ItemNames.normalize("⭐ Golden Dragon"));
        assertEquals(ItemNames.normalize("End Stone Idol"), ItemNames.normalize("end stone idol"));
    }
}
