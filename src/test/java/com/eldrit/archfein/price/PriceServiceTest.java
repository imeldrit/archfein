package com.eldrit.archfein.price;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PriceServiceTest {
    /** The shape of https://sky.coflnet.com/api/items, with its real duplicates and "null" names. */
    private static final String ITEMS = """
            [{"name":"Divan's Alloy","tag":"DIVAN_ALLOY","flags":"AUCTION, GLOWING, MUSEUM"},
             {"name":"Shattered Locket","tag":"SHATTERED_PENDANT","flags":"AUCTION"},
             {"name":"End Stone Idol","tag":"ENDSTONE_IDOL","flags":"BAZAAR, GLOWING"},
             {"name":"Ice Spray Wand","tag":"STARRED_ICE_SPRAY_WAND","flags":"AUCTION, GLOWING"},
             {"name":"Ice Spray Wand","tag":"ICE_SPRAY_WAND","flags":"AUCTION, GLOWING"},
             {"name":"Cyan Dye","tag":"INK_SACK:6","flags":"AUCTION"},
             {"name":"Cyan Dye","tag":"DYE_CYAN","flags":"AUCTION"},
             {"name":"null","tag":"LOG_2:2","flags":"AUCTION"},
             {"name":null,"tag":"X","flags":"AUCTION"}]""";

    @Test
    void namesToTags() {
        Map<String, String> tags = PriceService.parseNames(ITEMS);
        assertEquals("DIVAN_ALLOY", tags.get("divans alloy"));
        assertEquals("SHATTERED_PENDANT", tags.get("shattered locket"));
        assertEquals("ENDSTONE_IDOL", tags.get("end stone idol"));
        assertEquals("ICE_SPRAY_WAND", tags.get("ice spray wand"));
        assertEquals("DYE_CYAN", tags.get("cyan dye"));
        assertFalse(tags.containsKey("null"));
    }
}
