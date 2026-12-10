package com.eldrit.archfiender.achievements;

import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.data.DropRecord;
import com.eldrit.archfiender.data.PlayerData;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AchievementsTest {
    private static final long THRESHOLD = 30_000_000;
    private final PlayerData data = new PlayerData();
    private DropRecord previous;

    private List<String> drop(DropType type, String item, double coins) {
        DropRecord r = new DropRecord();
        r.at = System.currentTimeMillis();
        r.type = type;
        r.item = item;
        r.coins = coins;
        r.priced = true;
        data.total.add(r);
        if (type == DropType.DOUBLED) {
            data.doubleStreak++;
            data.deleteStreak = 0;
            data.bestDoubleStreak = Math.max(data.bestDoubleStreak, data.doubleStreak);
        } else {
            data.deleteStreak++;
            data.doubleStreak = 0;
            data.bestDeleteStreak = Math.max(data.bestDeleteStreak, data.deleteStreak);
        }
        List<String> ids = Achievements.check(new Achievements.Context(data, r, previous, THRESHOLD)).stream()
                .map(Achievements.Achievement::id).toList();
        previous = r;
        return ids;
    }

    @Test
    void idsAreUnique() {
        Set<String> seen = new HashSet<>();
        for (Achievements.Achievement a : Achievements.ALL) assertTrue(seen.add(a.id()), a.id());
    }

    @Test
    void firstDropsAndRareItems() {
        List<String> got = drop(DropType.DOUBLED, "Judgement Core", 1_600_000_000);
        assertTrue(got.contains("first_double"));
        assertTrue(got.contains("double_judgement_core"));
        assertTrue(got.contains("rare_double"));
        assertTrue(got.contains("mega_double"));
        assertTrue(got.contains("profit_1b"));
        assertFalse(got.contains("first_delete"));

        got = drop(DropType.DELETED, "Shattered Locket", 25_000_000);
        assertTrue(got.contains("first_delete"));
        assertTrue(got.contains("delete_shattered_locket"));
        assertFalse(got.contains("rare_delete"), "25M is under the 30M threshold");

        assertTrue(drop(DropType.DELETED, "Archfiend Dye", 900_000_000).contains("delete_dye"));
    }

    @Test
    void unlocksOnlyOnce() {
        assertTrue(drop(DropType.DOUBLED, "Warden Heart", 38_000_000).contains("double_warden_heart"));
        assertFalse(drop(DropType.DOUBLED, "Warden Heart", 38_000_000).contains("double_warden_heart"));
    }

    @Test
    void streaksAndKarma() {
        for (int i = 0; i < 4; i++) assertFalse(drop(DropType.DOUBLED, "Revenant Flesh", 10).contains("streak_double_5"));
        assertTrue(drop(DropType.DOUBLED, "Revenant Flesh", 10).contains("streak_double_5"));
        assertTrue(drop(DropType.DELETED, "Revenant Flesh", 10).contains("karma"));
        assertTrue(drop(DropType.DOUBLED, "Revenant Flesh", 10).contains("redemption"));
    }

    @Test
    void namedRareMatching() {
        assertTrue(Achievements.isNamedRare("End Stone Idol"));
        assertTrue(Achievements.isNamedRare("Necron's Handle"));
        assertTrue(Achievements.isNamedRare("Celeste Dye"));
        assertFalse(Achievements.isNamedRare("Revenant Flesh"));
        assertFalse(Achievements.isNamedRare("Bucket of Dye Stuff"));
    }

    @Test
    void thresholdText() {
        Achievements.Achievement a = Achievements.byId("rare_double");
        assertEquals("Have a drop worth 30M+ doubled.", Achievements.describe(a, THRESHOLD));
    }
}
