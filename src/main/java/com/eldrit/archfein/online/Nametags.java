package com.eldrit.archfein.online;

import com.eldrit.archfein.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * A mod user's name: a VIP's styled name in place of the plain one (everything around it, like Hypixel's level and
 * icons, stays), and the leaderboard line, which {@code AvatarRendererMixin} draws on its own line above.
 */
public final class Nametags {
    private Nametags() {
    }

    /** Called after Minecraft has filled in a player's render state for this frame. */
    public static void apply(UUID uuid, String profileName, AvatarRenderState state) {
        BoardLineHolder holder = (BoardLineHolder) state;
        holder.archfein$setBoardLine(null);
        if (state.nameTag == null) return;                 // name hidden (sneaking, too far, team rules)
        boolean me = isMe(uuid);
        Online.Tag tag = Online.tag(uuid);

        VipNames.Style style = me && Online.vip() ? VipNames.Style.fromConfig(Config.get().online)
                : tag != null && tag.vip() ? tag.style() : null;
        if (style != null) state.nameTag = withStyledName(state.nameTag, profileName, style);

        // Your own line follows your choice at once; others' come from the server.
        String board = me ? Config.get().online.nametagBoard : tag == null ? "none" : tag.board();
        if (tag != null && !"none".equals(board) && tag.rank() > 0 && board.equals(tag.board())) {
            holder.archfein$setBoardLine(VipNames.boardLine(board, tag.rank(), tag.value()));
        }
    }

    /** The tab-list name: a VIP's styled name in place of the plain one, otherwise unchanged. */
    public static Component tabName(UUID uuid, String profileName, Component original) {
        if (original == null) return null;
        VipNames.Style style = null;
        String name = profileName;
        if (isMe(uuid) && Online.vip()) {
            style = VipNames.Style.fromConfig(Config.get().online);
        } else {
            Online.Tag tag = Online.tag(uuid);
            if (tag != null && tag.vip()) style = tag.style();
        }
        if (style == null) {
            // Hypixel's tab list uses made-up entries whose text holds the real name: find a VIP's name in it.
            Online.Tag tag = Online.vipNamed(original.getString());
            if (tag == null) return original;
            style = tag.style();
            name = tag.name();
        }
        return style == null ? original : withStyledName(original, name, style);
    }

    private static boolean isMe(UUID uuid) {
        var player = Minecraft.getInstance().player;
        return player != null && player.getUUID().equals(uuid);
    }

    /**
     * {@code original} with the first whole-word {@code name} in it replaced by the styled name (rank and animated
     * colours); everything else keeps its own text and colours. If the name isn't in it, the styled name alone.
     */
    static Component withStyledName(Component original, String name, VipNames.Style style) {
        List<Style> styles = new ArrayList<>();
        List<String> texts = new ArrayList<>();
        original.visit((s, text) -> {
            styles.add(s);
            texts.add(text);
            return Optional.empty();
        }, Style.EMPTY);
        String full = String.join("", texts);
        int at = findWord(full, name);
        Component styled = VipNames.styled(name, style, System.currentTimeMillis());
        if (at < 0) return styled;

        int end = at + name.length();
        MutableComponent out = Component.empty();
        int pos = 0;
        boolean placed = false;
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            int from = pos;
            int to = pos + text.length();
            if (to <= at || from >= end) {
                out.append(Component.literal(text).withStyle(styles.get(i)));
            } else {
                if (from < at) out.append(Component.literal(text.substring(0, at - from)).withStyle(styles.get(i)));
                if (!placed) {
                    out.append(styled);
                    placed = true;
                }
                if (to > end) out.append(Component.literal(text.substring(end - from)).withStyle(styles.get(i)));
            }
            pos = to;
        }
        return out;
    }

    /** Where {@code name} appears in {@code text} as a whole word (any case), or -1. */
    static int findWord(String text, String name) {
        if (name == null || name.isEmpty()) return -1;
        String lower = text.toLowerCase(Locale.ROOT);
        String needle = name.toLowerCase(Locale.ROOT);
        for (int at = lower.indexOf(needle); at >= 0; at = lower.indexOf(needle, at + 1)) {
            boolean startOk = at == 0 || !isNameChar(lower.charAt(at - 1));
            int end = at + needle.length();
            boolean endOk = end == lower.length() || !isNameChar(lower.charAt(end));
            if (startOk && endOk) return at;
        }
        return -1;
    }

    private static boolean isNameChar(char c) {
        return c == '_' || Character.isLetterOrDigit(c);
    }
}
