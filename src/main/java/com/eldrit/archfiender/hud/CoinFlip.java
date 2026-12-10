package com.eldrit.archfiender.hud;

import com.eldrit.archfiender.Archfiender;
import com.eldrit.archfiender.config.Config;
import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.core.Fmt;
import com.eldrit.archfiender.core.HelmetDrop;
import com.eldrit.archfiender.gui.Anim;
import com.eldrit.archfiender.gui.Draw;
import com.eldrit.archfiender.price.PriceService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.joml.Matrix3x2fStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;
import java.util.concurrent.CompletableFuture;

/**
 * Reveals each helmet roll with a coin toss in the middle of the screen: the coin is thrown up spinning, drifts
 * down as the spin slows, and lands on DOUBLED (winged ×2) or DELETED (horned ×0). Nothing gives the result away
 * before it lands: the spin, glow and sounds are the same either way. The helmet's chat line is held back and
 * only appears in chat as the coin lands, and the drop is recorded at that moment too.
 *
 * <p>Time is kept from the client tick as well as every frame, so a flip always finishes (and releases its chat
 * line) even when the HUD isn't being drawn. Several rolls at once queue up and play faster.
 *
 * <p>Drawing is a pure function of the time since the flip started ({@link #draw}), particles included, so any
 * moment of the animation can be drawn on its own.
 */
public final class CoinFlip {
    // Timeline, in milliseconds at normal speed.
    static final float APPEAR = 320;
    static final float PEAK = 950;
    static final float LAND = 2700;
    static final float HOLD = 4600;
    static final float END = 5100;

    /** Whole turns before the coin settles; deleted adds half a turn to land on the back. */
    private static final int TURNS = 6;
    private static final float TOSS_HEIGHT = 1.9f;   // in coin radii

    private static final int FACE_PX = 256;
    private static final int RAYS_PX = 256;
    private static final int GLOW_PX = 128;
    private static final int RING_PX = 128;
    private static final int SPARK_PX = 32;
    private static final Identifier DOUBLED_FACE = texture("doubled");
    private static final Identifier DELETED_FACE = texture("deleted");
    private static final Identifier RAYS = texture("rays");
    private static final Identifier GLOW = texture("glow");
    private static final Identifier RING = texture("ring");
    private static final Identifier SPARK = texture("spark");

    private static final int GOLD = 0xFFFFD36B;
    private static final int EMBER = 0xFFFF5A2A;
    private static final int WIN = 0xFF6BFF8A;
    private static final int LOSE = 0xFFFF4D5E;

    /** One roll waiting to be revealed. {@code held} is the chat message to release on landing, if any. */
    private record Flip(DropType type, String item, int amount, Component held,
                        CompletableFuture<PriceService.Quote> price, CompletableFuture<Void> landed, long seed) {
    }

    private static final Deque<Flip> QUEUE = new ArrayDeque<>();
    private static Flip current;
    private static float elapsed;
    private static long lastNanos;
    private static boolean landed;
    private static int halfTurns;

    private CoinFlip() {
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath(Archfiender.MOD_ID, "textures/gui/coin/" + name + ".png");
    }

    public static boolean enabled() {
        return Config.get().coinFlip;
    }

    /**
     * Queues a reveal. The returned future completes on the game thread when the coin lands, after
     * {@code held} (if not null) has been put back into chat.
     */
    public static CompletableFuture<Void> start(HelmetDrop drop, Component held,
                                                CompletableFuture<PriceService.Quote> price) {
        Flip flip = new Flip(drop.type(), drop.item(), drop.amount(), held, price, new CompletableFuture<>(),
                System.nanoTime());
        QUEUE.add(flip);
        return flip.landed;
    }

    /** A flip that records nothing, for /archfiender coinflip and the settings page. */
    public static void preview(DropType type, String item) {
        DropType result = type != null ? type : (new Random().nextBoolean() ? DropType.DOUBLED : DropType.DELETED);
        start(new HelmetDrop(result, item, 1, false, null, null), null, PriceService.quote(item));
    }

    // ---- Timing ----------------------------------------------------------------------------------

    /** Advances the current flip; called every client tick and every frame. */
    public static void update() {
        long now = System.nanoTime();
        if (current == null) {
            current = QUEUE.poll();
            if (current == null) return;
            elapsed = 0;
            lastNanos = now;
            landed = false;
            halfTurns = 0;
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.8f);
            return;
        }
        float dt = Math.min((now - lastNanos) / 1_000_000f, 500f);
        lastNanos = now;
        elapsed += dt * speed();

        // A soft tick every time the coin turns over, slowing down with the spin.
        if (elapsed < LAND) {
            int turns = (int) Math.floor(angle(current.type, elapsed) / Math.PI);
            if (turns > halfTurns) {
                halfTurns = turns;
                sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.85f + 0.06f * turns, 0.3f);
            }
        }
        if (!landed && elapsed >= LAND) land();
        if (elapsed >= END) {
            current = null;
            update();
        }
    }

    /** Later flips in a queue play faster so a burst of drops doesn't take forever. */
    private static float speed() {
        return 1f + 0.55f * Math.min(QUEUE.size(), 3);
    }

    private static void land() {
        landed = true;
        release(current);
        if (current.type == DropType.DOUBLED) {
            sound(SoundEvents.PLAYER_LEVELUP, 1.15f, 0.55f);
            sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.9f);
        } else {
            sound(SoundEvents.ANVIL_LAND, 0.5f, 0.35f);
            sound(SoundEvents.FIRECHARGE_USE, 0.65f, 0.6f);
        }
    }

    private static void release(Flip flip) {
        if (flip.held != null) Minecraft.getInstance().gui.hud.getChat().addServerSystemMessage(flip.held);
        flip.landed.complete(null);
    }

    /** Lands every waiting coin at once (when leaving a server): chat lines come back, drops get recorded. */
    public static void flush() {
        if (current != null && !landed) release(current);
        current = null;
        Flip flip;
        while ((flip = QUEUE.poll()) != null) release(flip);
    }

    private static void sound(SoundEvent sound, float pitch, float volume) {
        if (!Config.get().sounds) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // ---- Drawing ---------------------------------------------------------------------------------

    /** Draws the current flip, if any; called from the HUD every frame. */
    public static void extract(GuiGraphicsExtractor g, Minecraft mc) {
        update();
        Flip flip = current;
        if (flip == null) return;
        draw(g, mc.font, flip.type, flip.item, flip.amount, value(flip), elapsed, flip.seed);
    }

    private static String value(Flip flip) {
        PriceService.Quote quote = flip.price.getNow(null);
        if (quote == null || !quote.found()) return null;
        return (flip.type == DropType.DOUBLED ? "+" : "-") + Fmt.coins(quote.price() * flip.amount) + " coins";
    }

    /** One frame of the animation, {@code t} milliseconds in. */
    public static void draw(GuiGraphicsExtractor g, Font font, DropType type, String item, int amount, String value,
                            float t, long seed) {
        boolean doubled = type == DropType.DOUBLED;
        int w = g.guiWidth();
        int h = g.guiHeight();
        float r = Math.clamp(h * 0.1f, 20f, 46f);
        float cx = w / 2f;
        float ground = h * 0.34f;

        float appear = Anim.easeOutBack(t / APPEAR);
        float fade = t < HOLD ? 1f : 1f - Anim.easeOutCubic((t - HOLD) / (END - HOLD));
        float lift = height(t);
        float since = t - LAND;            // > 0 once the coin has landed
        float scale = appear * (1f + 0.16f * lift / TOSS_HEIGHT) * (0.75f + 0.25f * fade);
        float cy = ground - lift * r;
        float radius = r * scale;
        int resultColour = doubled ? GOLD : EMBER;

        // A shake when a roll is deleted.
        if (!doubled && since > 0 && since < 320) {
            Random shake = new Random((long) (since / 30) * 7919 + seed);
            float k = (1f - since / 320f) * r * 0.07f;
            cx += (shake.nextFloat() - 0.5f) * 2 * k;
            cy += (shake.nextFloat() - 0.5f) * 2 * k;
        }

        g.nextStratum();

        // Behind the coin: a neutral aura while it spins (no hint of the result), then rays in the result colour.
        if (since < 0) {
            float pulse = 0.22f + 0.08f * (float) Math.sin(t / 90f);
            sprite(g, GLOW, GLOW_PX, cx, cy, radius * 4.2f, radius * 4.2f, 0, colour(0xFFFFF2C8, pulse * fade));
        } else {
            float in = Anim.easeOutCubic(since / 400f);
            float spin = t * (doubled ? 0.00045f : -0.00035f);
            float flicker = doubled ? 1f : 0.85f + 0.15f * (float) Math.sin(t / 45f);
            sprite(g, GLOW, GLOW_PX, cx, cy, radius * 5f, radius * 5f, 0, colour(resultColour, 0.45f * in * fade));
            sprite(g, RAYS, RAYS_PX, cx, cy, radius * 6.4f * in, radius * 6.4f * in, spin,
                    colour(resultColour, 0.55f * fade * flicker));
            sprite(g, RAYS, RAYS_PX, cx, cy, radius * 4.6f * in, radius * 4.6f * in, -spin * 1.6f + 0.2f,
                    colour(doubled ? 0xFFFFFFFF : 0xFFFFB347, 0.35f * fade * flicker));
        }

        // Shadow on the "ground" under the coin, smaller and fainter the higher it is.
        float shadow = 1f - 0.55f * lift / TOSS_HEIGHT;
        sprite(g, GLOW, GLOW_PX, cx, ground + r * 1.12f, r * 2.1f * shadow * appear, r * 0.42f * shadow * appear, 0,
                colour(0xFF000000, 0.5f * shadow * fade));

        coin(g, cx, cy, radius, angle(type, t), fade);

        if (since >= 0) {
            // Flash and shockwave on landing.
            float flash = 1f - since / 380f;
            if (flash > 0) {
                float size = radius * (2.6f + since / 140f);
                sprite(g, GLOW, GLOW_PX, cx, cy, size, size, 0, colour(0xFFFFFFFF, flash * 0.9f));
            }
            float wave = since / 750f;
            if (wave < 1) {
                float size = radius * (2.2f + 4.5f * Anim.easeOutCubic(wave));
                sprite(g, RING, RING_PX, cx, cy, size, size, 0, colour(resultColour, (1f - wave) * fade));
            }
            particles(g, doubled, cx, cy, radius, since, seed, fade);
        }

        labels(g, font, doubled, item, amount, value, cx, ground + r * 1.42f, t, fade);
    }

    /** The coin's turn, in radians: fast at first, slowing to a stop on the right face, then a small wobble. */
    static double angle(DropType type, float t) {
        double target = Math.PI * (2 * TURNS + (type == DropType.DELETED ? 1 : 0));
        if (t <= APPEAR) return 0;
        if (t >= LAND) {
            double s = (t - LAND) / 520.0;
            if (s >= 1) return target;
            return target + Math.sin(s * Math.PI * 3) * 0.32 * (1 - s) * (1 - s);
        }
        double p = (t - APPEAR) / (LAND - APPEAR);
        return target * (1 - Math.pow(1 - p, 3.2));
    }

    /** Height above the ground, in coin radii: a quick throw, a slow drift down, then a couple of bounces. */
    static float height(float t) {
        if (t <= APPEAR) return 0;
        if (t < PEAK) return TOSS_HEIGHT * Anim.easeOutCubic((t - APPEAR) / (PEAK - APPEAR));
        if (t < LAND) {
            float u = (t - PEAK) / (LAND - PEAK);
            return TOSS_HEIGHT * (1f - (float) Math.pow(u, 1.7));
        }
        float s = (t - LAND) / 640f;
        if (s >= 1) return 0;
        return 0.3f * Math.abs((float) Math.sin(s * Math.PI * 2)) * (1 - s) * (1 - s);
    }

    /** The coin seen at {@code theta}: squashed by the turn, with its gold edge showing in between. */
    private static void coin(GuiGraphicsExtractor g, float cx, float cy, float radius, double theta, float alpha) {
        double c = Math.cos(theta);
        double s = Math.sin(theta);
        float squash = (float) Math.max(Math.abs(c), 0.035);
        Identifier face = c >= 0 ? DOUBLED_FACE : DELETED_FACE;
        float d = radius * 2;

        float thickness = radius * 0.17f * (float) Math.abs(s);
        int layers = Math.min(12, Math.max(1, Math.round(thickness * 1.5f)));
        for (int i = layers; i >= 1; i--) {
            float off = thickness * i / layers;
            int edge = Draw.lerpColor(0xFF7A4A10, 0xFFB07A22, 1f - i / (float) layers);
            sprite(g, face, FACE_PX, cx, cy + off, d, d * squash, 0, colour(edge, alpha));
        }
        // Light catches the face as it turns toward you.
        int shade = Draw.lerpColor(0xFFA08060, 0xFFFFFFFF, (float) Math.abs(c));
        sprite(g, face, FACE_PX, cx, cy, d, d * squash, 0, colour(shade, alpha));
    }

    /** Doubled: a burst of gold sparkles. Deleted: embers drifting up for as long as the coin stays. */
    private static void particles(GuiGraphicsExtractor g, boolean doubled, float cx, float cy, float radius,
                                  float since, long seed, float fade) {
        float seconds = since / 1000f;
        int count = doubled ? 34 : 40;
        for (int i = 0; i < count; i++) {
            Random r = new Random(seed * 31 + i);
            float age;
            float x;
            float y;
            float life;
            int tint;
            float size;
            if (doubled) {
                float delay = r.nextFloat() * 0.12f;
                age = seconds - delay;
                life = 0.9f + r.nextFloat() * 0.9f;
                double dir = r.nextDouble() * Math.PI * 2;
                float speed = radius * (2.6f + r.nextFloat() * 3.4f);
                float vx = (float) Math.cos(dir) * speed;
                float vy = (float) Math.sin(dir) * speed - radius * 2.2f;
                float drag = (float) Math.exp(-age * 1.6f);
                float travel = (1f - drag) / 1.6f;
                x = cx + vx * travel;
                y = cy + vy * travel + radius * 2.4f * age * age;
                tint = r.nextInt(3) == 0 ? 0xFFFFFFFF : Draw.lerpColor(0xFFFFE08A, 0xFFFFB020, r.nextFloat());
                size = radius * (0.22f + r.nextFloat() * 0.3f);
            } else {
                float delay = r.nextFloat() * 1.4f;
                age = seconds - delay;
                life = 0.9f + r.nextFloat() * 0.8f;
                float start = (r.nextFloat() - 0.5f) * radius * 1.8f;
                x = cx + start + (float) Math.sin(age * 5 + i) * radius * 0.18f + (r.nextFloat() - 0.5f) * radius * age;
                y = cy + radius * 0.4f - age * radius * (1.6f + r.nextFloat() * 1.6f);
                tint = Draw.lerpColor(0xFFFFC04A, 0xFFFF2A1A, r.nextFloat());
                size = radius * (0.14f + r.nextFloat() * 0.2f);
            }
            if (age <= 0 || age >= life) continue;
            float left = 1f - age / life;
            float twinkle = 0.65f + 0.35f * (float) Math.sin(age * 22 + i * 1.7f);
            float spin = age * (doubled ? 3f : 1.2f) * (i % 2 == 0 ? 1 : -1);
            float sz = size * (0.6f + 0.4f * left);
            sprite(g, SPARK, SPARK_PX, x, y, sz, sz, spin, colour(tint, left * twinkle * fade));
        }
    }

    /** Under the coin: what's at stake while it spins, then the verdict, the item and what it was worth. */
    private static void labels(GuiGraphicsExtractor g, Font font, boolean doubled, String item, int amount,
                               String value, float cx, float top, float t, float fade) {
        float since = t - LAND;
        float intro = Anim.easeOutCubic((t - 150) / 350f);
        String name = item + (amount > 1 ? " x" + amount : "");

        if (since < 0) {
            float dots = (t / 280f) % 4;
            String suspense = "DOUBLE OR NOTHING" + ".".repeat((int) dots);
            float a = intro * (0.7f + 0.3f * (float) Math.sin(t / 160f));
            outlined(g, font, suspense, cx - font.width("DOUBLE OR NOTHING") * 0.5f, top + 5, 1f, 0xFFFFE6A0,
                    0xFFFFC34D, a, false);
        } else {
            float pop = Anim.easeOutBack(since / 380f);
            String verdict = doubled ? "DOUBLED!" : "DELETED!";
            float big = 2.3f * pop;
            if (big > 0.05f) {
                outlined(g, font, verdict, cx, top - 2 + 9 * (2.3f - big) * 0.5f, big,
                        doubled ? 0xFFFFF4B0 : 0xFFFFB0A0, doubled ? WIN : LOSE, fade, true);
            }
        }
        outlined(g, font, name, cx, top + 23, 1.15f, 0xFFFFFFFF, 0xFFE8DADA, intro * fade, true);
        if (since >= 0 && value != null) {
            float in = Anim.easeOutCubic((since - 200) / 300f);
            outlined(g, font, value, cx, top + 37, 1f, doubled ? WIN : LOSE, doubled ? WIN : LOSE, in * fade, true);
        }
    }

    /** Text with a dark outline, shaded top colour to bottom colour per letter; centred on cx when asked. */
    private static void outlined(GuiGraphicsExtractor g, Font font, String text, float x, float y, float scale,
                                 int from, int to, float alpha, boolean centred) {
        if (alpha < 0.03f || scale <= 0.01f) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        int start = centred ? -font.width(text) / 2 : 0;
        int outline = colour(0xFF1A0306, alpha * 0.9f);
        int[][] offsets = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {1, 1}};
        for (int[] o : offsets) g.text(font, text, start + o[0], o[1], outline, false);
        int n = Math.max(1, text.length() - 1);
        int at = start;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            g.text(font, ch, at, 0, colour(Draw.lerpColor(from, to, i / (float) n), alpha), false);
            at += font.width(ch);
        }
        pose.popMatrix();
    }

    /** A texture drawn centred on (cx, cy) at w × h, turned by {@code rotation} radians and tinted. */
    private static void sprite(GuiGraphicsExtractor g, Identifier texture, int px, float cx, float cy, float w,
                               float h, float rotation, int tint) {
        if (((tint >>> 24) & 0xFF) < 3 || w < 0.5f || h < 0.1f) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        if (rotation != 0) pose.rotate(rotation);
        pose.scale(w / px, h / px);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, -px / 2, -px / 2, 0, 0, px, px, px, px, tint);
        pose.popMatrix();
    }

    private static int colour(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * Math.clamp(alpha, 0f, 1f));
        return (a << 24) | (argb & 0xFFFFFF);
    }
}
