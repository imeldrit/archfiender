package com.eldrit.archfiender;

import com.eldrit.archfiender.config.Config;
import com.eldrit.archfiender.gui.ArchScreen;
import com.eldrit.archfiender.hud.CoinFlip;
import com.eldrit.archfiender.hud.TrackerHud;
import com.eldrit.archfiender.price.PriceService;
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
public final class Archfiender implements ClientModInitializer {
    public static final String MOD_ID = "archfiender";
    public static final Logger LOG = LoggerFactory.getLogger("Archfiender");

    /** A screen to open on the next tick (commands run while the chat screen is still closing). */
    private static Supplier<Screen> pendingScreen;

    @Override
    public void onInitializeClient() {
        Config.load();
        PriceService.loadNames(false);

        ClientReceiveMessageEvents.ALLOW_GAME.register(Tracker::onGameMessage);
        TrackerHud.register();
        Commands.register();

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            Tracker.tick();
            CoinFlip.update();
            if (pendingScreen != null) {
                Screen screen = pendingScreen.get();
                pendingScreen = null;
                mc.gui.setScreen(screen);
            }
        });
        ClientPlayConnectionEvents.JOIN.register((handler, sender, mc) -> Tracker.data());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> {
            CoinFlip.flush();
            Tracker.saveNow();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            Tracker.saveNow();
            Config.save();
        });
        LOG.info("Archfiender {} ready", version());
        // `gradlew runTour` only: the screenshot tour lives in the dev source set, which the jar doesn't contain.
        if (Boolean.getBoolean("archfiender.tour")) {
            try {
                Class.forName("com.eldrit.archfiender.dev.Tour").getMethod("start").invoke(null);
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
