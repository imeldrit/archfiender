package com.eldrit.archfiender;

import com.eldrit.archfiender.achievements.Achievements;
import com.eldrit.archfiender.achievements.Achievements.Achievement;
import com.eldrit.archfiender.config.Config;
import com.eldrit.archfiender.core.ChatParser;
import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.core.Fmt;
import com.eldrit.archfiender.core.HelmetDrop;
import com.eldrit.archfiender.core.ItemNames;
import com.eldrit.archfiender.data.DataStore;
import com.eldrit.archfiender.data.DropRecord;
import com.eldrit.archfiender.data.Ledger;
import com.eldrit.archfiender.data.PlayerData;
import com.eldrit.archfiender.hud.CoinFlip;
import com.eldrit.archfiender.hud.Popups;
import com.eldrit.archfiender.medal.Medal;
import com.eldrit.archfiender.price.PriceService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Turns the helmet's chat lines into tracked drops: reads chat, prices each drop on SkyCofl, adds it to the
 * all-time and session ledgers of the account playing (by UUID), unlocks achievements and tells the player.
 */
public final class Tracker {
    private static final long PRICE_WAIT_SECONDS = 8;
    private static final long SAVE_EVERY_MS = 5_000;

    private static final ChatParser PARSER = new ChatParser(Tracker::isMe, System::currentTimeMillis);

    private static UUID owner;
    private static PlayerData data = new PlayerData();
    private static final Ledger SESSION = new Ledger();
    private static boolean dirty;
    private static long lastSave;
    /** Drops seen but still waiting for a price; shown as "pricing..." on the HUD. */
    private static int pricing;

    private Tracker() {
    }

    // ---- Who's playing ---------------------------------------------------------------------------

    /** The logged-in account's UUID; data is kept per account. */
    private static UUID currentAccount() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) return mc.player.getUUID();
        return mc.getUser() != null ? mc.getUser().getProfileId() : null;
    }

    /** Makes sure the data in memory belongs to the account that's playing (switching saves the old one). */
    public static PlayerData data() {
        UUID account = currentAccount();
        if (account != null && !account.equals(owner)) {
            if (owner != null && dirty) DataStore.save(owner, data);
            owner = account;
            data = DataStore.load(account);
            Minecraft mc = Minecraft.getInstance();
            if (mc.getUser() != null) data.name = mc.getUser().getName();
            dirty = false;
        }
        return data;
    }

    public static Ledger session() {
        return SESSION;
    }

    public static int pricing() {
        return pricing;
    }

    /**
     * Is this name from a dye announcement the local player? Matched by UUID: the name is looked up in the tab
     * list and its profile id compared with ours (names alone could be stale after a rename).
     */
    static boolean isMe(String name) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || name == null) return false;
        UUID me = player.getUUID();
        ClientPacketListener connection = mc.getConnection();
        if (connection != null) {
            PlayerInfo info = connection.getPlayerInfo(name);
            if (info != null && info.getProfile() != null && info.getProfile().id() != null) {
                return info.getProfile().id().equals(me);
            }
        }
        return name.equalsIgnoreCase(player.getGameProfile().name());
    }

    // ---- Chat → drops ----------------------------------------------------------------------------

    /**
     * Every system chat message comes through here (not the action bar). Returns false to keep a message out of
     * chat for now: with the coin flip on, the line that reveals a roll waits until the coin lands.
     */
    public static boolean onGameMessage(Component message, boolean overlay) {
        if (overlay) return true;
        String text = message.getString();
        // Cheap test first: almost no message is ours.
        if (!text.contains("WOMP WOMP!") && !text.contains("JACKPOT!") && !text.contains("Archfiend Helmet")
                && !text.startsWith("WOW! ") && !text.contains(" chance!")) return true;
        List<HelmetDrop> drops = PARSER.accept(text);
        if (drops.isEmpty()) return true;
        boolean flip = CoinFlip.enabled();
        for (int i = 0; i < drops.size(); i++) {
            // One message can finish more than one roll; it comes back with the last coin.
            Component held = flip && i == drops.size() - 1 ? message : null;
            handle(drops.get(i), flip, held);
        }
        return !flip;
    }

    /** Prices a drop off-thread, then records it on the game thread. */
    public static void handle(HelmetDrop drop) {
        handle(drop, false, null);
    }

    /**
     * Prices a drop off-thread and, with {@code flip}, tosses the coin for it; the drop is recorded on the game
     * thread once both the price is in and the coin has landed.
     */
    private static void handle(HelmetDrop drop, boolean flip, Component held) {
        long at = System.currentTimeMillis();
        pricing++;
        CompletableFuture<PriceService.Quote> price = PriceService.quote(drop.item())
                .completeOnTimeout(new PriceService.Quote(null, 0, false), PRICE_WAIT_SECONDS, TimeUnit.SECONDS);
        CompletableFuture<Void> landed = flip ? CoinFlip.start(drop, held, price) : CompletableFuture.completedFuture(null);
        price.thenCombine(landed, (quote, ignored) -> quote)
                .thenAccept(quote -> Minecraft.getInstance().execute(() -> {
                    pricing = Math.max(0, pricing - 1);
                    String tag = quote.tag() != null ? quote.tag() : PriceService.tagFor(drop.item());
                    record(DropRecord.of(drop, at, tag, quote.price(), quote.found()), flip);
                }));
    }

    /** Adds a priced drop to both ledgers, then streaks, Hall of Fame, achievements and alerts. */
    public static void record(DropRecord drop) {
        record(drop, false);
    }

    /** As {@link #record(DropRecord)}; {@code flipped} means the coin already played its sound. */
    private static void record(DropRecord drop, boolean flipped) {
        PlayerData data = data();
        List<DropRecord> history = data.total.recent;
        DropRecord previous = history.isEmpty() ? null : history.get(history.size() - 1);

        data.total.add(drop);
        SESSION.add(drop);
        if (drop.type == DropType.DOUBLED) {
            data.doubleStreak++;
            data.deleteStreak = 0;
            data.bestDoubleStreak = Math.max(data.bestDoubleStreak, data.doubleStreak);
        } else {
            data.deleteStreak++;
            data.doubleStreak = 0;
            data.bestDeleteStreak = Math.max(data.bestDeleteStreak, data.deleteStreak);
        }

        long threshold = Config.get().rareThreshold;
        boolean rare = drop.coins >= threshold || Achievements.isNamedRare(drop.item);
        if (rare) data.addToHall(drop);

        List<Achievement> unlocked = Achievements.check(new Achievements.Context(data, drop, previous, threshold));
        markDirty();
        tell(drop, rare, flipped);
        for (Achievement a : unlocked) Popups.achievement(a);

        // Medal clip, numbered by how many times this item has now been doubled (or deleted), all time.
        Ledger.ItemTally tally = data.total.items.get(ItemNames.normalize(drop.item));
        long number = tally == null ? 1 : drop.type == DropType.DOUBLED ? tally.doubledRolls : tally.deletedRolls;
        Medal.clip(drop, number);
    }

    private static void tell(DropRecord drop, boolean rare, boolean flipped) {
        Config config = Config.get();
        boolean doubled = drop.type == DropType.DOUBLED;
        if (rare) Popups.rareDrop(drop);
        else if (config.sounds && !flipped) Popups.playDropSound(doubled);

        if (!config.chatValue) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        String amount = drop.amount > 1 ? " §8x" + drop.amount : "";
        String value = drop.priced ? (doubled ? "§a+" : "§c-") + Fmt.coins(drop.coins) : "§7no price";
        String verb = doubled ? "§6doubled" : "§cdeleted";
        String net = Fmt.signedCoins(SESSION.net());
        String netColour = SESSION.net() >= 0 ? "§a" : "§c";
        player.sendSystemMessage(Component.literal("§4§l⚔ §cArchfiender §8» " + value + " §f" + drop.item + amount
                + " §7" + verb + " §8(§7session " + netColour + net + "§8)"));
    }

    // ---- Maintenance -----------------------------------------------------------------------------

    public static void markDirty() {
        dirty = true;
    }

    /** Saves a few seconds after changes, not on every drop. */
    public static void tick() {
        if (dirty && owner != null && System.currentTimeMillis() - lastSave > SAVE_EVERY_MS) saveSoon();
    }

    private static void saveSoon() {
        lastSave = System.currentTimeMillis();
        dirty = false;
        DataStore.save(owner, data);
    }

    public static void saveNow() {
        if (owner != null && dirty) {
            dirty = false;
            DataStore.saveNow(owner, data);
        }
    }

    public static void resetSession() {
        SESSION.clear();
    }

    /** Wipes this account's history, achievements and Hall of Fame. */
    public static void resetAll() {
        data();
        String name = data.name;
        data = new PlayerData();
        data.name = name;
        SESSION.clear();
        markDirty();
        saveSoon();
    }

    /**
     * Re-prices every tracked item at today's SkyCofl price (counts stay; coins become count × price now).
     * The future completes on the game thread with how many items got a price.
     */
    public static CompletableFuture<Integer> revalue() {
        PlayerData data = data();
        PriceService.clearPrices();
        List<Ledger.ItemTally> tallies = new ArrayList<>(data.total.items.values());
        tallies.addAll(SESSION.items.values());
        List<CompletableFuture<Boolean>> jobs = new ArrayList<>();
        for (Ledger.ItemTally tally : tallies) {
            jobs.add(PriceService.quote(tally.name).thenApply(quote -> {
                Minecraft.getInstance().execute(() -> {
                    if (quote.found()) tally.tag = quote.tag();
                    tally.coinsGained = tally.doubled * quote.price();
                    tally.coinsLost = tally.deleted * quote.price();
                });
                return quote.found();
            }));
        }
        CompletableFuture<Integer> done = new CompletableFuture<>();
        CompletableFuture.allOf(jobs.toArray(CompletableFuture[]::new)).whenComplete((ok, error) ->
                Minecraft.getInstance().execute(() -> {
                    markDirty();
                    done.complete((int) jobs.stream().filter(j -> j.getNow(false)).count());
                }));
        return done;
    }

    /** Runs a line of text through the parser without recording anything; for /archfiender test. */
    public static String explain(String line) {
        ChatParser probe = new ChatParser(Tracker::isMe, System::currentTimeMillis);
        List<HelmetDrop> drops = probe.accept(line.replace("\\n", "\n"));
        if (drops.isEmpty()) return "§7Not a helmet message (or a dye that isn't yours).";
        HelmetDrop d = drops.get(0);
        String tag = PriceService.tagFor(d.item());
        return String.format(Locale.ROOT, "§a%s §f%s §7x%d%s §8→ §7tag %s", d.type(), d.item(), d.amount(),
                d.dye() ? " §d(dye)" : "", tag == null ? "§cnot found" : "§f" + tag);
    }
}
