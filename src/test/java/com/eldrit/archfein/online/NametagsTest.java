package com.eldrit.archfein.online;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NametagsTest {
    private static final VipNames.Style STYLE = new VipNames.Style("ARCH", new int[]{0xFFAA00}, "none",
            new int[]{0xFF0000}, "none", 1, false);

    @Test
    void findsTheNameAsAWholeWord() {
        assertEquals(6, Nametags.findWord("[397] eldritt ♲", "Eldritt"));
        assertEquals(-1, Nametags.findWord("[397] eldritt2", "eldritt"));
        assertEquals(-1, Nametags.findWord("xeldritt", "eldritt"));
        assertEquals(14, Nametags.findWord("[397] [MVP++] eldritt: hi", "eldritt"));
    }

    @Test
    void keepsHypixelsLevelAndIconsAroundTheStyledName() {
        Component hypixel = Component.empty()
                .append(Component.literal("[397] ").withStyle(s -> s.withColor(TextColor.fromRgb(0x5555FF))))
                .append(Component.literal("eldritt").withStyle(s -> s.withColor(TextColor.fromRgb(0xFFAA00))))
                .append(Component.literal(" ♲"));
        Component out = Nametags.withStyledName(hypixel, "eldritt", STYLE);
        assertEquals("[397] [ARCH] eldritt ♲", out.getString());
        // The level keeps its own colour.
        assertTrue(out.toString().contains("5555ff") || out.getSiblings().getFirst().getStyle().getColor()
                .getValue() == 0x5555FF);
    }

    @Test
    void aNameInsideOneTextPieceIsSplitOut() {
        Component out = Nametags.withStyledName(Component.literal("[397] eldritt ♲"), "eldritt", STYLE);
        assertEquals("[397] [ARCH] eldritt ♲", out.getString());
    }
}
