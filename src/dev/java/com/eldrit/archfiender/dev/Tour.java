package com.eldrit.archfiender.dev;

import com.eldrit.archfiender.Tracker;
import com.eldrit.archfiender.achievements.Achievements;
import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.data.DropRecord;
import com.eldrit.archfiender.gui.ArchScreen;
import com.eldrit.archfiender.hud.HudEditScreen;
import com.eldrit.archfiender.hud.Popups;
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
            STEPS.add(() -> mc.gui.setScreen(new ArchScreen(null, ArchScreen.Page.SETTINGS)));
            STEPS.add(() -> shot(mc));
            STEPS.add(() -> {
                mc.gui.setScreen(new HudEditScreen(null));
                Popups.achievement(Achievements.byId("double_judgement_core"));
            });
            STEPS.add(() -> shot(mc));
            STEPS.add(mc::stop);
        }
        if (--wait > 0) return;
        step++;
        if (step >= STEPS.size()) return;
        STEPS.get(step).run();
        wait = SETTLE_TICKS;
    }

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
