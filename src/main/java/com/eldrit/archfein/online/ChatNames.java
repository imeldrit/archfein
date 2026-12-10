package com.eldrit.archfein.online;

import com.eldrit.archfein.config.Config;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * VIP names in chat. When a message arrives, every VIP name in it becomes their styled name (the sender's, before
 * the first ": ", with their rank too); each chat line holding one is then wrapped so the letters take the
 * animation's colours every time chat is drawn, the same as over their heads.
 */
public final class ChatNames {
    private ChatNames() {
    }

    /** Fabric's MODIFY_GAME: Hypixel sends every chat line (players, guild, party) as a game message. */
    public static Component modify(Component message, boolean overlay) {
        if (overlay || message == null || !Config.get().online.enabled) return message;
        List<String> names = Online.allVipNames();
        if (names.isEmpty()) return message;
        String text = message.getString();
        int colon = text.indexOf(": ");
        int senderEnd = colon > 0 ? colon : text.length();
        return Nametags.styleAll(message, names, Online::styleFor,
                (ordinal, start) -> ordinal == 0 && start < senderEnd);
    }

    /**
     * A styled name in a chat line: where its rank (or -1) and its name start, in characters, and whose it is.
     * The letters marked with the name may cover more than "[RANK] Name" (other mods, or Hypixel, may mark the text
     * around it the same way), so the name is looked for inside them.
     */
    private record Run(int rankAt, int nameAt, String name, String rank) {
        int start() {
            return rankAt >= 0 ? rankAt : nameAt;
        }

        int end() {
            return nameAt + name.length();
        }
    }

    /** A chat line's text, animated where it holds a VIP name {@link #modify} styled; otherwise as it is. */
    public static FormattedCharSequence wrap(FormattedCharSequence content) {
        if (content == null) return null;
        StringBuilder text = new StringBuilder();
        List<String> marks = new ArrayList<>();
        content.accept((index, style, codePoint) -> {
            text.appendCodePoint(codePoint);
            for (int i = Character.charCount(codePoint); i > 0; i--) marks.add(style.getInsertion());
            return true;
        });
        List<Run> runs = new ArrayList<>();
        int i = 0;
        while (i < marks.size()) {
            String mark = marks.get(i);
            int j = i;
            while (j < marks.size() && java.util.Objects.equals(marks.get(j), mark)) j++;
            VipNames.Style vip = mark == null ? null : Online.styleFor(mark);
            if (vip != null) {
                String piece = text.substring(i, j).toLowerCase(java.util.Locale.ROOT);
                int nameAt = piece.lastIndexOf(mark.toLowerCase(java.util.Locale.ROOT));
                if (nameAt >= 0) {
                    String tag = "[" + vip.rank().toLowerCase(java.util.Locale.ROOT) + "] ";
                    boolean ranked = !vip.rank().isBlank() && nameAt >= tag.length()
                            && piece.startsWith(tag, nameAt - tag.length());
                    runs.add(new Run(ranked ? i + nameAt - tag.length() : -1, i + nameAt, mark, vip.rank()));
                }
            }
            i = j;
        }
        if (runs.isEmpty()) return content;

        return sink -> {
            double seconds = System.currentTimeMillis() / 1000.0;
            int[] at = {0};
            return content.accept((index, style, codePoint) -> {
                int p = at[0];
                at[0] += Character.charCount(codePoint);
                for (Run run : runs) {
                    if (p >= run.start() && p < run.end()) return sink.accept(index, letter(style, run, p, seconds), codePoint);
                }
                return sink.accept(index, style, codePoint);
            });
        };
    }

    /** The style of the letter at {@code p} of a styled "[RANK] Name" or "Name", right now. */
    private static Style letter(Style base, Run run, int p, double seconds) {
        VipNames.Style vip = Online.styleFor(run.name());
        if (vip == null) return base;
        double t = seconds * vip.speed();
        if (p >= run.nameAt()) {
            return VipNames.letter(base, vip.animation(), vip.colours(), p - run.nameAt(), run.name().length(), t,
                    vip.bold(), 0);
        }
        int rankLength = run.rank().length() + 2;
        int offset = p - run.rankAt();
        // The space after the rank, or a rank changed since the line arrived: leave it as it was drawn.
        if (offset >= rankLength || !vip.rank().equals(run.rank())) return base;
        return VipNames.letter(base, vip.rankAnimation(), vip.rankColours(), offset, rankLength, t, true, 7);
    }
}
