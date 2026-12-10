package com.eldrit.archfein.online;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class NametagsTest {
    static final VipNames.Style STYLE = new VipNames.Style("ARCH", new int[]{0xFFAA00}, "none",
            new int[]{0xFF0000, 0x0000FF}, "none", 1, false);

    private static Component style(Component c, Nametags.RankAt rankAt, String... names) {
        return Nametags.styleAll(c, List.of(names), n -> STYLE, rankAt);
    }

    @Test
    void findsWholeWordsOnly() {
        assertEquals(6, Nametags.findWord("[397] Eldritt ♲", "eldritt"));
        assertEquals(-1, Nametags.findWord("[397] Eldritt2", "eldritt"));
        assertEquals(-1, Nametags.findWord("xeldritt", "eldritt"));
    }

    @Test
    void keepsWhatIsAroundTheName() {
        Component out = style(Component.literal("[397] eldritt ♲"), Nametags.RankAt.FIRST, "eldritt");
        assertEquals("[397] [ARCH] eldritt ♲", out.getString());
    }

    @Test
    void everyOccurrenceIsStyledButOnlyTheFirstGetsTheRank() {
        Component out = style(Component.literal("eldritt: hi eldritt, Eldritt!"), Nametags.RankAt.FIRST, "eldritt");
        assertEquals("[ARCH] eldritt: hi eldritt, Eldritt!", out.getString());
        assertEquals("[ARCH] ".length() + 3 * "eldritt".length(), insertions(out, "eldritt"));
    }

    @Test
    void severalVipsInOneLine() {
        Component out = style(Component.literal("Party > alice, bob"), Nametags.RankAt.NEVER, "alice", "bob");
        assertEquals("Party > alice, bob", out.getString());
        assertEquals(5, insertions(out, "alice"));
        assertEquals(3, insertions(out, "bob"));
    }

    @Test
    void minecraftsDisplayNameIsStyledThoughItCarriesTheNameAsInsertion() {
        // Player.getDisplayName(): team prefix + name + suffix, all with the player's name as insertion.
        Style vanilla = Style.EMPTY.withInsertion("eldritt");
        Component display = Component.empty().withStyle(vanilla)
                .append(Component.literal("[397] "))
                .append(Component.literal("eldritt"))
                .append(Component.literal(" \u2672"));
        Component out = style(display, Nametags.RankAt.FIRST, "eldritt");
        assertEquals("[397] [ARCH] eldritt \u2672", out.getString());
    }

    @Test
    void theNameKeepsHypixelsProfileLink() {
        Style link = Style.EMPTY.withClickEvent(new ClickEvent.RunCommand("/viewprofile eldritt"));
        Component message = Component.empty()
                .append(Component.literal("[MVP++] "))
                .append(Component.literal("eldritt").withStyle(link))
                .append(Component.literal(": hi"));
        Component out = style(message, Nametags.RankAt.FIRST, "eldritt");
        assertEquals("[MVP++] [ARCH] eldritt: hi", out.getString());
        List<Style> first = new ArrayList<>();
        out.visit((s, text) -> {
            if (text.equals("e")) first.add(s);
            return Optional.empty();
        }, Style.EMPTY);
        assertNotNull(first.getFirst().getClickEvent());
    }

    @Test
    void aTextWithoutTheNameIsLeftAlone() {
        Component message = Component.literal("eldrittx is here");
        assertSame(message, style(message, Nametags.RankAt.FIRST, "eldritt"));
    }

    /** How many letters carry {@code name} as their insertion (the mark of a styled name). */
    static int insertions(Component c, String name) {
        int[] n = {0};
        c.visit((s, text) -> {
            if (name.equals(s.getInsertion())) n[0] += text.length();
            return Optional.empty();
        }, Style.EMPTY);
        return n[0];
    }
}
