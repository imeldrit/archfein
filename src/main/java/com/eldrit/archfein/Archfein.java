package com.eldrit.archfein;

import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.gui.ArchScreen;
import com.eldrit.archfein.hud.CoinFlip;
import com.eldrit.archfein.hud.TrackerHud;
import com.eldrit.archfein.price.PriceService;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/** Client entry point: wires chat, HUD, commands and saving together. */
public final class Archfein implements ClientModInitializer {
    public static final String MOD_ID = "archfein";
    public static final Logger LOG = LoggerFactory.getLogger("Archfein");

    /** A screen to open on the next tick (commands run while the chat screen is still closing). */
    private static Supplier<Screen> pendingScreen;

    @Override
    public void onInitializeClient() {
        Config.load();
        PriceService.loadNames(false);
        com.eldrit.archfein.price.SkyblockItems.load();

        ClientReceiveMessageEvents.ALLOW_GAME.register(Tracker::onGameMessage);
        ClientReceiveMessageEvents.MODIFY_GAME.register(com.eldrit.archfein.online.ChatNames::modify);
        TrackerHud.register();
        Commands.register();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Tracker.tick();
            HelmetWatch.tick(mc);
            CoinFlip.update();
            com.eldrit.archfein.online.Online.tick(mc);
            if (pendingScreen != null) {
                Screen screen = pendingScreen.get();
                pendingScreen = null;
                mc.gui.setScreen(screen);
            }
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> {
            Tracker.data();
            com.eldrit.archfein.online.Online.onJoin();
            com.eldrit.archfein.hud.CoinFlip.warmUp(mc);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            CoinFlip.flush();
            Tracker.saveNow();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Tracker.saveNow();
            Config.save();
        });
        LOG.info("Archfein {} ready", version());
        // `gradlew runTour` only: the screenshot tour lives in the dev source set, which the jar doesn't contain.
        if (Boolean.getBoolean("archfein.tour")) {
            try {
                Class.forName("com.eldrit.archfein.dev.Tour").getMethod("start").invoke(null);
            } catch (ReflectiveOperationException e) {
                LOG.error("Screenshot tour not available", e);
            }
        }
    }

    public static void open(ArchScreen.Page page) {
        pendingScreen = () -> new ArchScreen(Minecraft.getInstance().gui.screen(), page);
    }

    public static void openLater(Supplier<Screen> screen) {
        pendingScreen = screen;
    }

    public static String version() {
        return FabricLoader.getInstance().getModContainer(MOD_ID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    public static String minecraftVersion() {
        return FabricLoader.getInstance().getModContainer("minecraft")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }
}
