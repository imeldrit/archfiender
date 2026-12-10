package com.eldrit.archfiender.achievements;

import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.core.Dyes;
import com.eldrit.archfiender.core.Fmt;
import com.eldrit.archfiender.core.ItemNames;
import com.eldrit.archfiender.data.DropRecord;
import com.eldrit.archfiender.data.Ledger;
import com.eldrit.archfiender.data.PlayerData;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/** Every achievement and what unlocks it. Checked after each drop is recorded. */
public final class Achievements {
    public enum Tier {
        COMMON(0xFFB8B8B8), RARE(0xFF5599FF), EPIC(0xFFB05CFF), LEGENDARY(0xFFFFAA00), MYTHIC(0xFFFF4D6D),
        /** Above everything else, like Hypixel's own top rarity. Reserved for dyes, the rarest drops of all. */
        DIVINE(0xFF55FFFF);

        public final int color;

        Tier(int color) {
            this.color = color;
        }
    }

    /** What the check looks at: the player's data with the drop already added, the drop, and the one before it. */
    public record Context(PlayerData data, DropRecord drop, DropRecord previous, long rareThreshold) {
        boolean doubled() {
            return drop.type == DropType.DOUBLED;
        }

        boolean deleted() {
            return drop.type == DropType.DELETED;
        }
    }

    /**
     * @param icon     a vanilla item id (for the menu and pop-up)
     * @param goal     for counting achievements, the target; 0 otherwise
     * @param progress for counting achievements, how far along the player is
     */
    public record Achievement(String id, String title, String description, String icon, Tier tier,
                              Predicate<Context> unlocks, long goal, ToLongFunction<PlayerData> progress) {
        public boolean counted() {
            return goal > 0;
        }
    }

    /** Named drops that get their own pair of achievements, whatever their price. */
    public record RareItem(String key, String name, String icon, Tier tier, String doubledTitle, String deletedTitle,
                           Predicate<String> matches) {
    }

    public static final List<RareItem> RARE_ITEMS = List.of(
            named("shattered_locket", "Shattered Locket", "heart_of_the_sea", "Mended Twice", "Truly Shattered"),
            named("warden_heart", "Warden Heart", "echo_shard", "Two Hearts", "Heartless"),
            named("judgement_core", "Judgement Core", "end_crystal", "Final Judgement", "Judged"),
            named("end_stone_idol", "End Stone Idol", "end_stone", "Idol Worship", "False Idol"),
            named("overflux_capacitor", "Overflux Capacitor", "comparator", "Overflowing", "Short Circuit"),
            named("scythe_blade", "Scythe Blade", "netherite_hoe", "Grim Harvest", "Dull Blade"),
            named("necrons_handle", "Necron's Handle", "stick", "Get a Grip", "Lost Grip"),
            new RareItem("dye", "any found Dye", "red_dye", Tier.DIVINE, "Painted Twice", "Colourblind",
                    Dyes::isRareDye));

    private static RareItem named(String key, String name, String icon, String doubled, String deleted) {
        String wanted = ItemNames.normalize(name);
        return new RareItem(key, name, icon, Tier.LEGENDARY, doubled, deleted,
                item -> ItemNames.normalize(item).equals(wanted));
    }

    /** Achievements that care about one item: is this drop a named rare one? */
    public static boolean isNamedRare(String item) {
        for (RareItem rare : RARE_ITEMS) if (rare.matches.test(item)) return true;
        return false;
    }

    public static final List<Achievement> ALL = build();

    private static final long MEGA = 500_000_000L;

    private static List<Achievement> build() {
        List<Achievement> list = new ArrayList<>();
        list.add(simple("first_double", "Jackpot!", "Have your first drop doubled.", "gold_ingot", Tier.COMMON,
                Context::doubled));
        list.add(simple("first_delete", "Womp Womp", "Lose your first drop to the helmet.", "barrier", Tier.COMMON,
                Context::deleted));

        list.add(count("double_100", "Twice as Nice", "Have 100 drops doubled.", "gold_block", Tier.RARE,
                100, d -> d.total.doubled()));
        list.add(count("delete_100", "The Archfiend's Tithe", "Lose 100 drops.", "lava_bucket", Tier.RARE,
                100, d -> d.total.deleted()));
        list.add(count("double_1000", "Duplication Glitch", "Have 1,000 drops doubled.", "emerald_block", Tier.EPIC,
                1000, d -> d.total.doubled()));
        list.add(count("delete_1000", "Soul Contract", "Lose 1,000 drops.", "wither_skeleton_skull", Tier.EPIC,
                1000, d -> d.total.deleted()));

        list.add(count("streak_double_5", "Hot Streak", "5 doubles in a row.", "blaze_powder", Tier.RARE,
                5, d -> d.bestDoubleStreak));
        list.add(count("streak_delete_5", "Cursed", "5 deletions in a row.", "fermented_spider_eye", Tier.RARE,
                5, d -> d.bestDeleteStreak));
        list.add(count("streak_double_10", "Rigged", "10 doubles in a row.", "nether_star", Tier.LEGENDARY,
                10, d -> d.bestDoubleStreak));
        list.add(count("streak_delete_10", "Hexed", "10 deletions in a row.", "crying_obsidian", Tier.LEGENDARY,
                10, d -> d.bestDeleteStreak));

        list.add(new Achievement("rare_double", "High Roller", "Have a drop worth your rare threshold doubled.",
                "diamond", Tier.EPIC, c -> c.doubled() && c.drop.coins >= c.rareThreshold, 0, d -> 0));
        list.add(new Achievement("rare_delete", "Heartbreaker", "Lose a drop worth your rare threshold.",
                "redstone", Tier.EPIC, c -> c.deleted() && c.drop.coins >= c.rareThreshold, 0, d -> 0));
        list.add(simple("mega_double", "Generational Wealth", "Have a drop worth 500M+ doubled.", "totem_of_undying",
                Tier.MYTHIC, c -> c.doubled() && c.drop.coins >= MEGA));
        list.add(simple("mega_delete", "Generational Trauma", "Lose a drop worth 500M+.", "wither_rose",
                Tier.MYTHIC, c -> c.deleted() && c.drop.coins >= MEGA));

        for (RareItem rare : RARE_ITEMS) {
            list.add(simple("double_" + rare.key, rare.doubledTitle, "Have " + article(rare.name) + " doubled.",
                    rare.icon, rare.tier, c -> c.doubled() && rare.matches.test(c.drop.item)));
            list.add(simple("delete_" + rare.key, rare.deletedTitle, "Lose " + article(rare.name) + " to the helmet.",
                    rare.icon, rare.tier, c -> c.deleted() && rare.matches.test(c.drop.item)));
        }

        list.add(count("profit_100m", "In the Black", "Reach +100M net from the helmet.", "emerald", Tier.EPIC,
                100_000_000L, d -> Math.max(0, Math.round(d.total.net()))));
        list.add(count("profit_1b", "The Archfiend's Favourite", "Reach +1B net from the helmet.", "beacon",
                Tier.MYTHIC, 1_000_000_000L, d -> Math.max(0, Math.round(d.total.net()))));
        list.add(count("loss_100m", "In the Red", "Sink to -100M net from the helmet.", "red_dye", Tier.EPIC,
                100_000_000L, d -> Math.max(0, Math.round(-d.total.net()))));
        list.add(count("loss_1b", "Bankrupt by Design", "Sink to -1B net from the helmet.", "skeleton_skull",
                Tier.MYTHIC, 1_000_000_000L, d -> Math.max(0, Math.round(-d.total.net()))));

        list.add(simple("redemption", "Redemption", "Have an item doubled right after losing one of it.",
                "golden_apple", Tier.RARE, c -> c.doubled() && sameItemAsBefore(c, DropType.DELETED)));
        list.add(simple("karma", "Instant Karma", "Lose an item right after it was doubled.", "poisonous_potato",
                Tier.RARE, c -> c.deleted() && sameItemAsBefore(c, DropType.DOUBLED)));
        list.add(simple("balanced", "Perfectly Balanced", "Exactly as many doubles as deletions, after 100+ drops.",
                "clock", Tier.EPIC, c -> {
                    Ledger t = c.data.total;
                    return t.doubled() + t.deleted() >= 100 && t.doubled() == t.deleted();
                }));
        return List.copyOf(list);
    }

    private static boolean sameItemAsBefore(Context c, DropType previousType) {
        return c.previous != null && c.previous.type == previousType
                && ItemNames.normalize(c.previous.item).equals(ItemNames.normalize(c.drop.item));
    }

    private static String article(String name) {
        if (name.startsWith("any ")) return name;
        return (Set.of('A', 'E', 'I', 'O', 'U').contains(name.charAt(0)) ? "an " : "a ") + name;
    }

    private static Achievement simple(String id, String title, String description, String icon, Tier tier,
                                      Predicate<Context> unlocks) {
        return new Achievement(id, title, description, icon, tier, unlocks, 0, d -> 0);
    }

    private static Achievement count(String id, String title, String description, String icon, Tier tier, long goal,
                                     ToLongFunction<PlayerData> progress) {
        return new Achievement(id, title, description, icon, tier, c -> progress.applyAsLong(c.data) >= goal, goal,
                progress);
    }

    /** Unlocks (records in {@code data}) and returns every achievement this drop earns that wasn't held yet. */
    public static List<Achievement> check(Context context) {
        List<Achievement> unlocked = new ArrayList<>();
        for (Achievement a : ALL) {
            if (context.data.achievements.containsKey(a.id)) continue;
            if (a.unlocks.test(context)) {
                context.data.achievements.put(a.id, context.drop.at);
                unlocked.add(a);
            }
        }
        return unlocked;
    }

    /** Description with the threshold filled in, for the two threshold achievements. */
    public static String describe(Achievement a, long rareThreshold) {
        return a.description.replace("your rare threshold", Fmt.coins(rareThreshold) + "+");
    }

    public static Achievement byId(String id) {
        for (Achievement a : ALL) if (a.id.equals(id)) return a;
        return null;
    }
}
