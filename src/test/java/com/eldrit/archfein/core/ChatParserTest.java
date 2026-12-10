package com.eldrit.archfein.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatParserTest {
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final ChatParser parser = new ChatParser(name -> name.equals("eldrit"), now::get);

    @Test
    void deleted() {
        List<HelmetDrop> drops = parser.accept("WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Judgement Core!");
        assertEquals(1, drops.size());
        HelmetDrop d = drops.get(0);
        assertEquals(DropType.DELETED, d.type());
        assertEquals("Judgement Core", d.item());
        assertEquals(1, d.amount());
        assertFalse(d.dye());
    }

    /** The wording Hypixel actually sends (seen in game), not the wiki's. */
    @Test
    void hypixelWording() {
        HelmetDrop d = parser.accept("WOMP WOMP! You Just DELETED a Ever Regenerating Heart!").get(0);
        assertEquals(DropType.DELETED, d.type());
        assertEquals("Ever Regenerating Heart", d.item());
        now.addAndGet(10_000);
        d = parser.accept("§a§lJACKPOT! §r§7You Just §aDOUBLED §7a §5Warden Heart§7!").get(0);
        assertEquals(DropType.DOUBLED, d.type());
        assertEquals("Warden Heart", d.item());
        assertTrue(parser.accept("[MVP+] Faker: WOMP WOMP! You Just DELETED a Warden Heart!").isEmpty());
    }

    @Test
    void doubledWithAn() {
        HelmetDrop d = parser.accept("JACKPOT! Your High Class Archfiend Helmet just DOUBLED an End Stone Idol!").get(0);
        assertEquals(DropType.DOUBLED, d.type());
        assertEquals("End Stone Idol", d.item());
    }

    @Test
    void formattingCodesAreIgnored() {
        HelmetDrop d = parser.accept("§c§lWOMP WOMP! §r§7Your High Class Archfiend Helmet just §cDELETED §7a §6Warden Heart§7!")
                .get(0);
        assertEquals("Warden Heart", d.item());
    }

    @Test
    void amounts() {
        assertEquals(64, parser.accept("JACKPOT! Your High Class Archfiend Helmet just DOUBLED 64x Enchanted Bone!").get(0).amount());
        now.addAndGet(10_000);
        HelmetDrop d = parser.accept("JACKPOT! Your High Class Archfiend Helmet just DOUBLED a Revenant Flesh x3!").get(0);
        assertEquals("Revenant Flesh", d.item());
        assertEquals(3, d.amount());
    }

    @Test
    void playerChatCannotFakeIt() {
        assertTrue(parser.accept("[MVP+] Faker: WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Judgement Core!").isEmpty());
        assertTrue(parser.accept("Guild > Faker: JACKPOT! Your High Class Archfiend Helmet just DOUBLED a Judgement Core!").isEmpty());
    }

    @Test
    void myDyeAsOneMessage() {
        List<HelmetDrop> drops = parser.accept("""
                WOW! [MVP+] eldrit found a Archfiend Dye!
                An Insane 1/100,000 (0.001%) chance! (+412  Magic Find)
                Miraculously, this item was DOUBLED by their High Class Archfiend Helmet!""");
        assertEquals(1, drops.size());
        HelmetDrop d = drops.get(0);
        assertEquals(DropType.DOUBLED, d.type());
        assertEquals("Archfiend Dye", d.item());
        assertTrue(d.dye());
        assertEquals("1/100,000 (0.001%)", d.odds());
        assertEquals("412", d.magicFind());
    }

    @Test
    void myDyeAsSeparateLines() {
        assertTrue(parser.accept("WOW! eldrit found a Archfiend Dye!").isEmpty());
        assertTrue(parser.accept("An Unbelievable 1/50,000 (0.002%) chance! (+300  Magic Find)").isEmpty());
        List<HelmetDrop> drops = parser.accept("Tragically, this item was DELETED by their High Class Archfiend Helmet!");
        assertEquals(1, drops.size());
        assertEquals(DropType.DELETED, drops.get(0).type());
        assertEquals("Archfiend Dye", drops.get(0).item());
    }

    @Test
    void dyeWithoutOddsLine() {
        parser.accept("WOW! eldrit found a Carmine Dye!");
        HelmetDrop d = parser.accept("Miraculously, this item was DOUBLED by their High Class Archfiend Helmet!").get(0);
        assertEquals("Carmine Dye", d.item());
        assertNull(d.odds());
    }

    @Test
    void someoneElsesDyeIsIgnored() {
        assertTrue(parser.accept("""
                WOW! [VIP] SomeoneElse found a Archfiend Dye!
                An Insane 1/100,000 (0.001%) chance! (+412  Magic Find)
                Tragically, this item was DELETED by their High Class Archfiend Helmet!""").isEmpty());
    }

    @Test
    void staleDyeAnnouncementExpires() {
        parser.accept("WOW! eldrit found a Carmine Dye!");
        now.addAndGet(ChatParser.DYE_WINDOW_MS + 1);
        assertTrue(parser.accept("Miraculously, this item was DOUBLED by their High Class Archfiend Helmet!").isEmpty());
    }

    @Test
    void dyeReportedTwiceCountsOnce() {
        List<HelmetDrop> drops = parser.accept("""
                WOW! eldrit found a Carmine Dye!
                Miraculously, this item was DOUBLED by their High Class Archfiend Helmet!
                JACKPOT! Your High Class Archfiend Helmet just DOUBLED a Carmine Dye!""");
        assertEquals(1, drops.size());
    }

    @Test
    void sameItemLaterCountsAgain() {
        parser.accept("WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Revenant Flesh!");
        now.addAndGet(ChatParser.DUPLICATE_WINDOW_MS + 1);
        assertEquals(1, parser.accept("WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Revenant Flesh!").size());
    }

    @Test
    void unrelatedChat() {
        assertTrue(parser.accept("RARE DROP! Warden Heart (+300 ✯ Magic Find)").isEmpty());
        assertTrue(parser.accept("").isEmpty());
    }

    /** Players can type the helmet's words too, in any channel; only Hypixel's own line counts. */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Guild > [MVP+] Faker [STAFF]: JACKPOT! You Just DOUBLED a Warden Heart!",
            "Guild > [VIP] Bridge: Faker: WOMP WOMP! You Just DELETED a Warden Heart!",
            "Officer > [MVP+] Faker: JACKPOT! You Just DOUBLED a Warden Heart!",
            "Party > [MVP++] Faker: JACKPOT! You Just DOUBLED a Warden Heart!",
            "Co-op > [VIP] Faker: WOMP WOMP! You Just DELETED a Warden Heart!",
            "From [MVP+] Faker: JACKPOT! You Just DOUBLED a Warden Heart!",
            "[220] ♲ [MVP+] Faker: JACKPOT! You Just DOUBLED a Warden Heart!",
    })
    void otherChannelsNeverCount(String line) {
        assertTrue(parser.accept(line).isEmpty(), line);
    }
}
