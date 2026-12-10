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

    /** One styled name in a chat line: where it starts (in characters), how long it is, and whose it is. */
    private record Run(int start, int length, String name) {
        boolean contains(int position) {
            return position >= start && position < start + length;
        }
    }

    /** A chat line's text, animated where it holds a VIP name {@link #modify} styled; otherwise as it is. */
    public static FormattedCharSequence wrap(FormattedCharSequence content) {
        if (content == null) return null;
        List<Run> runs = new ArrayList<>();
        int[] position = {0};
        String[] current = {null};
        int[] start = {0};
        content.accept((index, style, codePoint) -> {
            String insertion = style.getInsertion();
            String name = insertion != null && Online.styleFor(insertion) != null ? insertion : null;
            int p = position[0]++;
            if (name == null || !name.equals(current[0])) {
                if (current[0] != null) runs.add(new Run(start[0], p - start[0], current[0]));
                current[0] = name;
                start[0] = p;
            }
            return true;
        });
        if (current[0] != null) runs.add(new Run(start[0], position[0] - start[0], current[0]));
        if (runs.isEmpty()) return content;

        return sink -> {
            double seconds = System.currentTimeMillis() / 1000.0;
            int[] at = {0};
            return content.accept((index, style, codePoint) -> {
                int p = at[0]++;
                for (Run run : runs) {
                    if (run.contains(p)) return sink.accept(index, letter(style, run, p - run.start(), seconds), codePoint);
                }
                return sink.accept(index, style, codePoint);
            });
        };
    }

    /** The style of one letter of "[RANK] Name" or just "Name", right now. */
    private static Style letter(Style base, Run run, int offset, double seconds) {
        VipNames.Style vip = Online.styleFor(run.name());
        if (vip == null) return base;
        int nameLength = run.name().length();
        int rankLength = vip.rank().isBlank() ? 0 : vip.rank().length() + 2;
        int nameStart;
        if (run.length() == nameLength) nameStart = 0;                             // just the name
        else if (rankLength > 0 && run.length() == rankLength + 1 + nameLength) nameStart = rankLength + 1;
        else return base;                    // the style changed since the line arrived: leave it as it was drawn
        double t = seconds * vip.speed();
        if (offset < nameStart - 1) {
            return VipNames.letter(base, vip.rankAnimation(), vip.rankColours(), offset, rankLength, t, true, 7);
        }
        if (offset < nameStart) return base;                                       // the space after the rank
        return VipNames.letter(base, vip.animation(), vip.colours(), offset - nameStart, nameLength, t, vip.bold(), 0);
    }
}
