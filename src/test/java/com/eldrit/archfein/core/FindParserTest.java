package com.eldrit.archfein.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FindParserTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final FindParser parser = new FindParser(name -> name.equals("eldrit"), now::get);

    private FindParser.Find one(String line) {
        List<FindParser.Find> finds = parser.accept(line);
        assertEquals(1, finds.size(), line);
        return finds.get(0);
    }

    @Test
    void rareDrop() {
        FindParser.Find f = one("RARE DROP! Enchanted Book (+250 ✯ Magic Find)");
        assertEquals("Enchanted Book", f.item());
        assertEquals("250", f.magicFind());
    }

    @Test
    void slayerDropInBrackets() {
        FindParser.Find f = one("§d§lCRAZY RARE DROP! §7(§fOverflux Capacitor§7) §b(+273% ✯ Magic Find)");
        assertEquals("Overflux Capacitor", f.item());
        assertEquals("273", f.magicFind());
        assertEquals("Warden Heart", one("PRAY TO RNGESUS DROP! Warden Heart").item());
        assertEquals("Judgement Core", one("RNGESUS INCARNATE DROP! (Judgement Core)").item());
        assertEquals("Ender Dragon", one("PET DROP! Ender Dragon").item());
    }

    @Test
    void amounts() {
        FindParser.Find f = one("RARE DROP! 3x Enchanted Diamond");
        assertEquals("Enchanted Diamond", f.item());
        assertEquals(3, f.amount());
    }

    @Test
    void ownDyeWithOdds() {
        FindParser.Find f = one("WOW! [MVP+] eldrit found a Celeste Dye!\nAn Amazing 1/100,000 (0.001%) chance! (+300 Magic Find)");
        assertEquals("Celeste Dye", f.item());
        assertTrue(f.dye());
        assertEquals("1/100,000 (0.001%)", f.odds());
    }

    @Test
    void ownDyeOddsInNextMessage() {
        assertTrue(parser.accept("WOW! eldrit found a Celeste Dye!").isEmpty());
        FindParser.Find f = one("An Amazing 1/2,500,000 (0.00004%) chance! (+300 Magic Find)");
        assertEquals("1/2,500,000 (0.00004%)", f.odds());
    }

    @Test
    void ownFindWithoutOddsIsFlushed() {
        assertTrue(parser.accept("WOW! eldrit found a Divan's Alloy!").isEmpty());
        assertNull(parser.flush());
        now.addAndGet(FindParser.ODDS_WINDOW_MS);
        assertEquals("Divan's Alloy", parser.flush().item());
    }

    @Test
    void rewardThatIsYours() {
        assertEquals("Necron's Handle", one("RARE REWARD! You found a Necron's Handle!").item());
        assertEquals("Necron's Handle", one("RARE REWARD! [MVP+] eldrit found Necron's Handle in their Bedrock Chest!").item());
    }

    /** Anything another player typed, in any channel, or another player's own find, never counts. */
    @ParameterizedTest
    @ValueSource(strings = {
            "[MVP+] Faker: RARE DROP! Warden Heart (+300% ✯ Magic Find)",
            "Faker: CRAZY RARE DROP! (Overflux Capacitor)",
            "Guild > [MVP+] Faker [STAFF]: RARE DROP! Warden Heart",
            "Guild > [VIP] Bridge: Faker: PRAY TO RNGESUS DROP! Judgement Core",
            "Officer > [MVP+] Faker: RARE DROP! Warden Heart",
            "Party > [MVP++] Faker: PET DROP! Ender Dragon",
            "Co-op > [VIP] Faker: RARE DROP! Shattered Locket",
            "From [MVP+] Faker: RARE DROP! Warden Heart",
            "To [MVP+] Faker: RARE DROP! Warden Heart",
            "[NPC] Faker: RARE DROP! Warden Heart",
            "[220] ♲ [MVP+] Faker: RARE DROP! Warden Heart",
            "WOW! [MVP+] Faker found a Celeste Dye!",
            "RARE REWARD! [MVP+] Faker found Necron's Handle in their Bedrock Chest!",
            "rare drop! Warden Heart",
    })
    void othersNeverCount(String line) {
        assertTrue(parser.accept(line).isEmpty(), line);
        now.addAndGet(FindParser.ODDS_WINDOW_MS);
        assertNull(parser.flush(), line);
    }

    @Test
    void otherPlayersDyeDoesNotLeakIntoYourNextLine() {
        assertTrue(parser.accept("WOW! Faker found a Celeste Dye!").isEmpty());
        assertTrue(parser.accept("An Amazing 1/100,000 (0.001%) chance! (+300 Magic Find)").isEmpty());
        assertFalse(parser.accept("RARE DROP! Warden Heart").isEmpty());
    }
}
