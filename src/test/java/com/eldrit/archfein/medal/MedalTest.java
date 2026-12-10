package com.eldrit.archfein.medal;

import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.data.DropRecord;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MedalTest {
    private static DropRecord drop(DropType type, String item, double coins) {
        DropRecord r = new DropRecord();
        r.type = type;
        r.item = item;
        r.coins = coins;
        r.priced = true;
        return r;
    }

    @Test
    void titles() {
        assertEquals("JACKPOT! Warden Heart #3 (+38.2M)", Medal.title(drop(DropType.DOUBLED, "Warden Heart", 38_220_000), 3));
        assertEquals("WOMP WOMP! Archfiend Dye #1 (-905M)", Medal.title(drop(DropType.DELETED, "Archfiend Dye", 905_000_000), 1));
        DropRecord unpriced = drop(DropType.DOUBLED, "Mystery", 0);
        unpriced.priced = false;
        assertEquals("JACKPOT! Mystery #2", Medal.title(unpriced, 2));
    }

    /** The request body SBO's working integration sends, built with Gson so names with quotes stay valid JSON. */
    @Test
    void body() {
        JsonObject json = JsonParser.parseString(Medal.body("1", "JACKPOT! Necron's \"Handle\" #1", 30, 2000)).getAsJsonObject();
        assertEquals("1", json.get("eventId").getAsString());
        assertEquals("JACKPOT! Necron's \"Handle\" #1", json.get("eventName").getAsString());
        assertEquals("SaveClip", json.getAsJsonArray("triggerActions").get(0).getAsString());
        assertEquals(30, json.getAsJsonObject("clipOptions").get("duration").getAsInt());
        assertEquals(2000, json.getAsJsonObject("clipOptions").get("captureDelayMs").getAsInt());
    }
}
