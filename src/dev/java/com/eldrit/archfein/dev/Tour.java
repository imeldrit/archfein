package com.eldrit.archfein.dev;

import com.eldrit.archfein.Tracker;
import com.eldrit.archfein.achievements.Achievements;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.gui.ArchScreen;
import com.eldrit.archfein.hud.HudEditScreen;
import com.eldrit.archfein.hud.Popups;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;

import java.util.ArrayList;
import java.util.List;

/**
 * Development only (never in the built jar): `gradlew runTour` fills a session with sample drops, opens every
 * page of the menu and the HUD editor, screenshots each into run/screenshots, and quits.
 */
public final class Tour {
    private static final int SETTLE_TICKS = 25;

    private static final List<Runnable> STEPS = new ArrayList<>();
    private static int step = -1;
    private static int wait = 60;
    private static boolean started;

    private Tour() {
    }

    public static void start() {
        ClientTickEvents.END_CLIENT_TICK.register(Tour::tick);
    }

    private static void tick(Minecraft mc) {
        if (!started) {
            if (!(mc.gui.screen() instanceof TitleScreen)) return;
            started = true;
            sampleData();
            STEPS.add(() -> mc.gui.setScreen(new ArchScreen(null, ArchScreen.Page.HOME)));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> mc.gui.setScreen(new ArchScreen(null, ArchScreen.Page.TRACKER)));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> mc.gui.setScreen(new ArchScreen(null, ArchScreen.Page.ACHIEVEMENTS)));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> {
                var o = com.eldrit.archfein.config.Config.get().online;
                o.vipRank = "ARCH";
                o.vipRankColors = new java.util.ArrayList<>(java.util.List.of("#FFF1A8", "#FFB800", "#FF8A00"));
                o.vipRankAnimation = "shine";
                o.vipColors = new java.util.ArrayList<>(java.util.List.of("#FF2A00", "#FF8A00", "#FFE45C"));
                o.vipAnimation = "flicker";
                NAME_SCREEN[0] = new ArchScreen(null, ArchScreen.Page.NAME).editingColour("name", 1);
                mc.gui.setScreen(NAME_SCREEN[0]);
            });
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> NAME_SCREEN[0].mouseScrolled(0, 0, 0, -9));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> mc.gui.setScreen(new ArchScreen(null, ArchScreen.Page.SETTINGS)));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> {
                mc.gui.setScreen(new HudEditScreen(null));
                Popups.achievement(Achievements.byId("double_judgement_core"));
            });
            STEPS.add(() -> shot(mc));
            // Then into a test world for the player coin-flip scene, frozen at key moments.
            STEPS.add(() -> {
                // A clean screen even if the window loses focus: no pause menu, no tutorial toasts.
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                createWorld(mc);
            });
            STEPS.add(() -> waitForWorld = true);
            // One flip at full speed, timing every frame.
            STEPS.add(() -> {
                com.eldrit.archfein.hud.CoinFlip.logFrames = true;
                com.eldrit.archfein.hud.CoinFlip.preview(com.eldrit.archfein.core.DropType.DOUBLED, "Warden Heart");
            });
            for (int i = 0; i < 4; i++) STEPS.add(() -> { });
            for (com.eldrit.archfein.core.DropType type : com.eldrit.archfein.core.DropType.values()) {
                for (float at : new float[]{120, 420, 800, 1150, 1800, 2450, 2780, 3050, 3600, 4300}) {
                    STEPS.add(() -> {
                        com.eldrit.archfein.hud.CoinFlip.frozenAt = at;
                        com.eldrit.archfein.hud.CoinFlip.flush();
                        com.eldrit.archfein.hud.CoinFlip.preview(type, "Warden Heart");
                        com.eldrit.archfein.Archfein.LOG.info("TOUR SHOT coin {} at {}ms", type, at);
                    });
                    STEPS.add(() -> shot(mc));
                }
            }
            // The minimums: a cheap roll gets no coin, an expensive one does; under the coin minimum it's still tracked.
            STEPS.add(() -> {
                com.eldrit.archfein.hud.CoinFlip.frozenAt = null;
                com.eldrit.archfein.hud.CoinFlip.flush();
                com.eldrit.archfein.config.Config.get().minPrice = 10_000_000;
                com.eldrit.archfein.config.Config.get().flipMinPrice = 0;
                com.eldrit.archfein.Tracker.onGameMessage(net.minecraft.network.chat.Component.literal(
                        "WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Enchanted Rotten Flesh!"), false);
            });
            STEPS.add(() -> { });
            STEPS.add(() -> com.eldrit.archfein.Archfein.LOG.info("TOUR MINPRICE A cheap under tracking minimum: coin showing={} (want false)",
                    com.eldrit.archfein.hud.CoinFlip.showing()));
            STEPS.add(() -> com.eldrit.archfein.Tracker.onGameMessage(net.minecraft.network.chat.Component.literal(
                    "JACKPOT! Your High Class Archfiend Helmet just DOUBLED a Warden Heart!"), false));
            STEPS.add(() -> com.eldrit.archfein.Archfein.LOG.info("TOUR MINPRICE B expensive: coin showing={} (want true)",
                    com.eldrit.archfein.hud.CoinFlip.showing()));
            for (int i = 0; i < 5; i++) STEPS.add(() -> { });
            STEPS.add(() -> {
                com.eldrit.archfein.hud.CoinFlip.flush();
                com.eldrit.archfein.config.Config.get().minPrice = 0;
                com.eldrit.archfein.config.Config.get().flipMinPrice = 10_000_000;
                ROLLS[0] = com.eldrit.archfein.Tracker.data().total.doubled() + com.eldrit.archfein.Tracker.data().total.deleted();
                com.eldrit.archfein.price.PriceService.clearPrices();      // as in a real game: the price has to be fetched
                SEEN[0] = false;
                WATCH[0] = true;
                com.eldrit.archfein.Tracker.onGameMessage(net.minecraft.network.chat.Component.literal(
                        "WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Enchanted Rotten Flesh!"), false);
            });
            for (int i = 0; i < 9; i++) STEPS.add(() -> { });
            STEPS.add(() -> {
                long rolls = com.eldrit.archfein.Tracker.data().total.doubled() + com.eldrit.archfein.Tracker.data().total.deleted();
                com.eldrit.archfein.Archfein.LOG.info("TOUR MINPRICE C cheap under coin minimum: coin ever showing={} (want false)", SEEN[0]);
                com.eldrit.archfein.Archfein.LOG.info("TOUR MINPRICE C tracked: {} more roll(s) (want 1)", rolls - ROLLS[0]);
                ROLLS[0] = rolls;
                SEEN[0] = false;
                com.eldrit.archfein.Tracker.onGameMessage(net.minecraft.network.chat.Component.literal(
                        "WOMP WOMP! Your High Class Archfiend Helmet just DELETED a Mystery Pebble Of Nothing!"), false);
            });
            for (int i = 0; i < 9; i++) STEPS.add(() -> { });
            STEPS.add(() -> {
                long rolls = com.eldrit.archfein.Tracker.data().total.doubled() + com.eldrit.archfein.Tracker.data().total.deleted();
                com.eldrit.archfein.Archfein.LOG.info("TOUR MINPRICE D unpriced item: coin ever showing={} (want false), {} more roll(s) (want 1)",
                        SEEN[0], rolls - ROLLS[0]);
                WATCH[0] = false;
                com.eldrit.archfein.config.Config.get().flipMinPrice = 0;
            });
            // A VIP over their head: a mannequin (drawn like a player), styled, with the leaderboard line above.
            STEPS.add(() -> mc.player.connection.sendCommand(
                    "summon minecraft:mannequin ^ ^ ^3 {CustomName:\"Notch\",CustomNameVisible:1b,immovable:1b}"));
            STEPS.add(() -> {
                com.eldrit.archfein.online.VipNames.Style notch = new com.eldrit.archfein.online.VipNames.Style("ARCH",
                        new int[]{0xFFF1A8, 0xFFB800, 0xFF8A00}, "shine", new int[]{0xFF2A00, 0xFF8A00, 0xFFE45C}, "wave", 1.5, true);
                com.eldrit.archfein.online.Online.putChatVip("Notch", notch);
                int found = 0;
                for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
                    if (e instanceof net.minecraft.world.entity.decoration.Mannequin) {
                        com.eldrit.archfein.online.Online.putTag(e.getUUID(), new com.eldrit.archfein.online.Online.Tag(
                                "Notch", "lost", 1.2e9, 3, true, notch));
                        found++;
                    }
                }
                com.eldrit.archfein.Archfein.LOG.info("TOUR NAMETAG mannequins: {}", found);
            });
            STEPS.add(() -> shot(mc));
            // A VIP name in chat: styled when the line arrives, animated while chat is drawn.
            STEPS.add(() -> {
                com.eldrit.archfein.online.Online.putChatVip("Notch", new com.eldrit.archfein.online.VipNames.Style("ARCH",
                        new int[]{0xFFF1A8, 0xFFB800, 0xFF8A00}, "shine", new int[]{0xFF2A00, 0xFF8A00, 0xFFE45C}, "wave", 1.5, true));
                mc.gui.hud.getChat().clearMessages(false);
                net.minecraft.network.chat.Component line = net.minecraft.network.chat.Component.empty()
                        .append(net.minecraft.network.chat.Component.literal("[397] ").withStyle(net.minecraft.ChatFormatting.BLUE))
                        .append(net.minecraft.network.chat.Component.literal("[MVP++] Notch").withStyle(net.minecraft.ChatFormatting.GOLD))
                        .append(net.minecraft.network.chat.Component.literal(": the coin flip is so clean now").withStyle(net.minecraft.ChatFormatting.WHITE));
                mc.gui.hud.getChat().addServerSystemMessage(com.eldrit.archfein.online.ChatNames.modify(line, false));
                mc.gui.hud.getChat().addServerSystemMessage(com.eldrit.archfein.online.ChatNames.modify(
                        net.minecraft.network.chat.Component.literal("Party > [MVP+] Steve: gg notch, see you tomorrow")
                                .withStyle(net.minecraft.ChatFormatting.BLUE), false));
            });
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> shot(mc));
            STEPS.add(mc::stop);
        }
        if (waitForWorld) {
            if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
            if (++worldTicks < 120) return;
            waitForWorld = false;
        }
        if (WATCH[0]) SEEN[0] |= com.eldrit.archfein.hud.CoinFlip.showing();
        if (--wait > 0) return;
        step++;
        if (step >= STEPS.size()) return;
        STEPS.get(step).run();
        wait = SETTLE_TICKS;
    }

    private static boolean waitForWorld;
    private static int worldTicks;

    /** A flat creative test world (made fresh each run). */
    private static void createWorld(Minecraft mc) {
        String name = "ArchfeinTour" + System.currentTimeMillis();
        mc.createWorldOpenFlows().createFreshLevel(name,
                new net.minecraft.world.level.LevelSettings(name, net.minecraft.world.level.GameType.CREATIVE,
                        net.minecraft.world.level.LevelSettings.DifficultySettings.DEFAULT, true,
                        net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                net.minecraft.world.level.levelgen.WorldOptions.testWorldWithRandomSeed(),
                net.minecraft.world.level.levelgen.presets.WorldPresets::createTestWorldDimensions,
                mc.gui.screen());
    }

    private static final ArchScreen[] NAME_SCREEN = new ArchScreen[1];
    private static final long[] ROLLS = new long[1];
    /** While WATCH is on, SEEN records whether a coin was ever on screen. */
    private static final boolean[] WATCH = new boolean[1];
    private static final boolean[] SEEN = new boolean[1];

    private static void shot(Minecraft mc) {
        Screenshot.grab(mc, false);
    }

    private static void sampleData() {
        Tracker.resetAll();
        long now = System.currentTimeMillis();
        Object[][] drops = {
                {DropType.DELETED, "Revenant Flesh", 4.0, 64},
                {DropType.DOUBLED, "Warden Heart", 38_220_000.0, 1},
                {DropType.DELETED, "Enchanted Rotten Flesh", 1_250.0, 3},
                {DropType.DOUBLED, "Foul Flesh", 22_000.0, 1},
                {DropType.DELETED, "Judgement Core", 812_000_000.0, 1},
                {DropType.DOUBLED, "Scythe Blade", 1_150_000_000.0, 1},
                {DropType.DOUBLED, "End Stone Idol", 17_334_806.0, 1},
                {DropType.DELETED, "Archfiend Dye", 905_000_000.0, 1},
                {DropType.DOUBLED, "Revenant Flesh", 4.0, 64},
        };
        int i = drops.length;
        for (Object[] d : drops) {
            DropRecord r = new DropRecord();
            r.at = now - (i--) * 95_000L;
            r.type = (DropType) d[0];
            r.item = (String) d[1];
            r.amount = (Integer) d[3];
            r.coins = (Double) d[2] * r.amount;
            r.priced = true;
            r.dye = r.item.endsWith(" Dye");
            if (r.dye) r.odds = "1/100,000 (0.001%)";
            Tracker.record(r);
        }
    }
}
