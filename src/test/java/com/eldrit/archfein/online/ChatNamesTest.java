package com.eldrit.archfein.online;

import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatNamesTest {
    private static List<Integer> colours(FormattedCharSequence line) {
        List<Integer> colours = new ArrayList<>();
        ChatNames.wrap(line).accept((index, style, codePoint) -> {
            colours.add(style.getColor() == null ? -1 : style.getColor().getValue());
            return true;
        });
        return colours;
    }

    @Test
    void chatLinesColourTheNameByItsStyle() {
        Online.putChatVip("eldritt", NametagsTest.STYLE);
        Style marked = Style.EMPTY.withInsertion("eldritt").withColor(TextColor.fromRgb(0x123456));
        List<Integer> colours = colours(FormattedCharSequence.composite(List.of(
                FormattedCharSequence.forward("[397] ", Style.EMPTY.withColor(TextColor.fromRgb(0x5555FF))),
                FormattedCharSequence.forward("[ARCH] eldritt", marked),
                FormattedCharSequence.forward(": hi", Style.EMPTY))));
        assertEquals(0x5555FF, colours.get(0));                      // Hypixel's level untouched
        assertEquals(0xFFAA00, colours.get(6));                      // "[" of the rank
        assertEquals(0xFF0000, colours.get(6 + 7));                  // first letter of the name: first colour
        assertEquals(0x0000FF, colours.get(6 + 7 + 6));              // last letter: last colour
        assertEquals(-1, colours.get(colours.size() - 1));           // the message itself untouched
    }

    @Test
    void aMarkCoveringMoreThanTheNameStillAnimatesJustTheName() {
        Online.putChatVip("eldritt", NametagsTest.STYLE);
        Style marked = Style.EMPTY.withInsertion("eldritt").withColor(TextColor.fromRgb(0x123456));
        List<Integer> colours = colours(FormattedCharSequence.composite(List.of(
                FormattedCharSequence.forward("[MVP++] [ARCH] eldritt \u2672", marked),
                FormattedCharSequence.forward(": hi", Style.EMPTY))));
        assertEquals(0x123456, colours.get(0));                      // Hypixel's rank untouched
        assertEquals(0xFFAA00, colours.get(8));                      // "[" of the custom rank
        assertEquals(0xFF0000, colours.get(15));                     // first letter of the name
        assertEquals(0x0000FF, colours.get(21));                     // last letter of the name
        assertEquals(0x123456, colours.get(23));                     // the icon after it untouched
    }

    @Test
    void aMentionWithoutTheRankIsColouredToo() {
        Online.putChatVip("eldritt", NametagsTest.STYLE);
        Style marked = Style.EMPTY.withInsertion("eldritt");
        List<Integer> colours = colours(FormattedCharSequence.composite(List.of(
                FormattedCharSequence.forward("hi ", Style.EMPTY),
                FormattedCharSequence.forward("eldritt", marked))));
        assertEquals(-1, colours.get(0));
        assertEquals(0xFF0000, colours.get(3));
        assertEquals(0x0000FF, colours.get(9));
    }
}
