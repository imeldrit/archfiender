package com.eldrit.archfiender.config;

import com.eldrit.archfiender.Archfiender;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Settings, kept in config/archfiender/settings.json. */
public final class Config {
    public enum PriceMode {
        /** What you'd get selling right away: bazaar insta-sell, or just under lowest BIN. */
        SELL("Sell value"),
        /** What it costs to buy: bazaar insta-buy, or lowest BIN. */
        BUY("Buy price");

        public final String label;

        PriceMode(String label) {
            this.label = label;
        }
    }

    public static final class Hud {
        public boolean enabled = true;
        /** Top-left corner as a fraction of the screen. */
        public double x = 0.008;
        public double y = 0.32;
        public double scale = 1.0;
        /** Session numbers when true, all-time when false. */
        public boolean session = true;
        /** Recent drops listed under the totals (0-6). */
        public int recentLines = 3;
        public boolean luckBar = true;
        /** Hide the panel until the helmet has done something this session. */
        public boolean hideWhenEmpty = false;
    }

    /** Medal.tv auto-clips (see {@link com.eldrit.archfiender.medal.Medal}). */
    public static final class Medal {
        public boolean enabled = true;
        /** The player's own Medal developer public key ("pub_..."). Nothing is sent without one. */
        public String publicKey = "";
        /** Clip every helmet drop, not just rare ones (rare threshold, named rares and dyes). */
        public boolean everyDrop = false;
        public boolean clipDoubled = true;
        public boolean clipDeleted = true;
        /** How much of the past the clip keeps. */
        public int seconds = 30;
        /** How long after the drop the clip is cut, so the moment itself is in it. */
        public int delayMs = 2000;
    }

    public Hud hud = new Hud();
    public Medal medal = new Medal();
    /** Drops worth this much or more count as rare: pop-up, Hall of Fame and achievements. */
    public long rareThreshold = 30_000_000L;
    public PriceMode priceMode = PriceMode.SELL;
    public boolean popups = true;
    public boolean sounds = true;
    /**
     * Each roll is revealed by a coin toss in the middle of the screen; the helmet's chat line waits until the
     * coin lands.
     */
    public boolean coinFlip = true;
    /** After each drop, a short chat line with what it was worth. */
    public boolean chatValue = true;
    /**
     * Optional SkyCofl API key, sent as a Bearer token when set. The price endpoints work without one; it only
     * lives in this local file (set it with /archfiender apikey &lt;key&gt;) and never in the mod itself.
     */
    public String skycoflApiKey = "";
    /** Dyes you can buy; they don't count as rare dye drops (achievements, Hall of Fame, Medal). */
    public java.util.List<String> purchasableDyes = new java.util.ArrayList<>(com.eldrit.archfiender.core.Dyes.DEFAULT_PURCHASABLE);

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Config instance = new Config();

    public static Config get() {
        return instance;
    }

    public static Path folder() {
        return FabricLoader.getInstance().getConfigDir().resolve("archfiender");
    }

    private static Path file() {
        return folder().resolve("settings.json");
    }

    public static void load() {
        Path file = file();
        if (!Files.exists(file)) {
            save();
            return;
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Config loaded = GSON.fromJson(reader, Config.class);
            if (loaded != null) instance = loaded.repair();
        } catch (Exception e) {
            Archfiender.LOG.warn("Couldn't read {}, using defaults", file, e);
        }
    }

    public static void save() {
        try {
            Files.createDirectories(folder());
            Path tmp = file().resolveSibling("settings.json.tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(instance, writer);
            }
            Files.move(tmp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Archfiender.LOG.warn("Couldn't save settings", e);
        }
    }

    private Config repair() {
        if (hud == null) hud = new Hud();
        if (priceMode == null) priceMode = PriceMode.SELL;
        if (skycoflApiKey == null) skycoflApiKey = "";
        if (purchasableDyes == null) purchasableDyes = new java.util.ArrayList<>(com.eldrit.archfiender.core.Dyes.DEFAULT_PURCHASABLE);
        com.eldrit.archfiender.core.Dyes.setPurchasable(purchasableDyes);
        if (medal == null) medal = new Medal();
        if (medal.publicKey == null) medal.publicKey = "";
        medal.seconds = Math.clamp(medal.seconds, 10, 120);
        medal.delayMs = Math.clamp(medal.delayMs, 0, 10_000);
        if (rareThreshold < 0) rareThreshold = 30_000_000L;
        hud.scale = Math.clamp(hud.scale, 0.5, 2.5);
        hud.recentLines = Math.clamp(hud.recentLines, 0, 6);
        return this;
    }
}
