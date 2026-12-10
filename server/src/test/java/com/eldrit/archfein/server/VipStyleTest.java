package com.eldrit.archfein.server;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class VipStyleTest {
    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void cleansAGoodStyle() {
        JsonObject out = json(VipStyle.clean(json(
                "{\"rank\":\"ARCH ★\",\"rankColor\":\"#ff0000\",\"nameColors\":[\"#aa00ff\",\"#00ffaa\"],\"animation\":\"wave\",\"speed\":9}")));
        assertEquals("ARCH ★", out.get("rank").getAsString());
        assertEquals("#FF0000", out.get("rankColor").getAsString());
        assertEquals(2, out.getAsJsonArray("nameColors").size());
        assertEquals(4.0, out.get("speed").getAsDouble());
    }

    @Test
    void refusesFormattingCodesAndJunk() {
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"rank\":\"§kX\"}")));
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"rank\":\"ABCDEFGHIJKLMNOPQ\"}")));
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"animation\":\"explode\"}")));
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"nameColors\":[\"red\"]}")));
    }

    @Test
    void rankGradientsAndAnimations() {
        JsonObject out = json(VipStyle.clean(json(
                "{\"rankColors\":[\"#ff0000\",\"#00ff00\",\"#0000ff\"],\"rankAnimation\":\"sparkle\",\"animation\":\"flicker\"}")));
        assertEquals(3, out.getAsJsonArray("rankColors").size());
        assertEquals("#FF0000", out.get("rankColor").getAsString());
        assertEquals("sparkle", out.get("rankAnimation").getAsString());
        assertEquals("flicker", out.get("animation").getAsString());
        // An old client sends one rank colour.
        JsonObject old = json(VipStyle.clean(json("{\"rankColor\":\"#123456\"}")));
        assertEquals("#123456", old.getAsJsonArray("rankColors").get(0).getAsString());
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"rankAnimation\":\"explode\"}")));
        assertThrows(IllegalArgumentException.class, () -> VipStyle.clean(json("{\"rankColors\":[\"#12345\"]}")));
    }

    @Test
    void mojangIdsGetDashes() {
        assertEquals("069a79f4-44e9-4726-a5be-fca90e38aaf5",
                Mojang.dashed("069a79f444e94726a5befca90e38aaf5").toString());
    }
}
