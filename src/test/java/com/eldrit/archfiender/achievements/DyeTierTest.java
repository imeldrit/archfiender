package com.eldrit.archfiender.achievements;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DyeTierTest {
    /** Dyes are the rarest drops, so their achievements sit alone at the top tier. */
    @Test
    void dyesAreDivineAndAlone() {
        assertEquals(Achievements.Tier.DIVINE, Achievements.byId("double_dye").tier());
        assertEquals(Achievements.Tier.DIVINE, Achievements.byId("delete_dye").tier());
        long divine = Achievements.ALL.stream().filter(a -> a.tier() == Achievements.Tier.DIVINE).count();
        assertEquals(2, divine);
    }
}
