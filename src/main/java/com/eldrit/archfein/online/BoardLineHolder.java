package com.eldrit.archfein.online;

import net.minecraft.network.chat.Component;

/** The leaderboard line carried on a player's render state for one frame (added by a mixin). */
public interface BoardLineHolder {
    Component archfein$boardLine();

    void archfein$setBoardLine(Component line);
}
