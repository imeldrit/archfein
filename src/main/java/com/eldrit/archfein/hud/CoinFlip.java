package com.eldrit.archfein.hud;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.core.HelmetDrop;
import com.eldrit.archfein.gui.Anim;
import com.eldrit.archfein.gui.Draw;
import com.eldrit.archfein.price.PriceService;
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
    static final float TOSS_HEIGHT = 1.9f;   // in coin radii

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
    /** Deleted: how long the drop glows red hot in the hand before it bursts into embers. */
    private static final float BURN_MS = 260;

    private static final int GOLD = 0xFFFFD36B;
    private static final int EMBER = 0xFFFF5A2A;
    private static final int WIN = 0xFF6BFF8A;
    private static final int LOSE = 0xFFFF4D5E;

    /**
     * One roll waiting to be revealed. {@code held} is the chat message to release on landing, if any; {@code seed}
     * is when it was queued (System.nanoTime), which also seeds its randomness.
     */
    private record Flip(DropType type, String item, int amount, boolean dye, Component held,
                        CompletableFuture<PriceService.Quote> price, CompletableFuture<Boolean> landed, long seed,
                        boolean preview) {
    }

    /**
     * With a minimum set, a coin waits for its price before it starts, so drops under it get no coin. The price
     * itself gives up after 8 seconds (Tracker); this is only a safety net.
     */
    private static final long PRICE_WAIT_NANOS = 10_000_000_000L;

    private static final Deque<Flip> QUEUE = new ArrayDeque<>();
    private static Flip current;
    private static float elapsed;
    private static long lastNanos;
    private static boolean landed;
    private static int halfTurns;

    private CoinFlip() {
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath(Archfein.MOD_ID, "textures/gui/coin/" + name + ".png");
    }

    public static boolean enabled() {
        return Config.get().coinFlip;
    }

    /**
     * Queues a reveal. The returned future completes on the game thread when the coin lands, after
     * {@code held} (if not null) has been put back into chat.
     */
    public static CompletableFuture<Boolean> start(HelmetDrop drop, Component held,
                                                CompletableFuture<PriceService.Quote> price) {
        Flip flip = new Flip(drop.type(), drop.item(), drop.amount(), drop.dye(), held, price, new CompletableFuture<>(),
                System.nanoTime(), false);
        QUEUE.add(flip);
        return flip.landed;
    }

    /** A flip that records nothing, for /archfein coinflip and the settings page. */
    public static void preview(DropType type, String item) {
        DropType result = type != null ? type : (new Random().nextBoolean() ? DropType.DOUBLED : DropType.DELETED);
        QUEUE.add(new Flip(result, item, 1, false, null, PriceService.quote(item), new CompletableFuture<>(),
                System.nanoTime(), true));
    }

    /** Loads the textures and the animation ahead of time, so the first flip starts without a hitch. */
    public static void warmUp(Minecraft mc) {
        for (Identifier id : new Identifier[]{DOUBLED_FACE, DELETED_FACE, RAYS, GLOW, RING, SPARK}) {
            mc.getTextureManager().getTexture(id);
        }
        PlayerScene.animation();
    }

    /** True while a coin is on screen (not just waiting for its price). */
    public static boolean showing() {
        return current != null;
    }

    /** True while a flip is showing or waiting: popups hold back until it's over. */
    public static boolean busy() {
        return current != null || !QUEUE.isEmpty();
    }

    /** Development only: log frame timing for each flip. */
    public static boolean logFrames;
    private static int frames;
    private static long frameStart;
    private static long lastFrame;
    private static long worstFrame;

    private static void countFrame() {
        long now = System.nanoTime();
        if (frames == 0) {
            frameStart = now;
            worstFrame = 0;
        } else {
            worstFrame = Math.max(worstFrame, now - lastFrame);
        }
        lastFrame = now;
        frames++;
    }

    private static void logFrameStats() {
        if (logFrames && frames > 1) {
            float seconds = (lastFrame - frameStart) / 1e9f;
            Archfein.LOG.info("Coin flip: {} frames in {}s ({} fps), slowest frame {}ms", frames,
                    String.format("%.2f", seconds), Math.round(frames / seconds), worstFrame / 1_000_000);
        }
        frames = 0;
    }

    // ---- Timing ----------------------------------------------------------------------------------

    /** Development only: hold the current flip at this moment (ms), for screenshots. Null to let it run. */
    public static Float frozenAt;

    /** Advances the current flip; called every client tick and every frame. */
    public static void update() {
        long now = System.nanoTime();
        if (current == null) {
            current = next(now);
            if (current == null) return;
            elapsed = 0;
            lastNanos = now;
            landed = false;
            halfTurns = 0;
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.8f);
            return;
        }
        if (frozenAt != null) {
            elapsed = frozenAt;
            lastNanos = now;
            return;
        }
        // Capped, so a slow frame slows the animation for a moment instead of skipping part of it.
        float dt = Math.min((now - lastNanos) / 1_000_000f, 50f);
        lastNanos = now;
        elapsed += dt * speed();

        // A soft tick every time the coin turns over, slowing down with the spin.
        if (elapsed < LAND) {
            int turns = (int) Math.floor(spin(current.type, elapsed) / Math.PI);
            if (turns > halfTurns) {
                halfTurns = turns;
                sound(SoundEvents.NOTE_BLOCK_HAT.value(), 0.85f + 0.06f * turns, 0.3f);
            }
        }
        if (!landed && elapsed >= LAND) land();
        if (elapsed >= END) {
            logFrameStats();
            current = null;
            update();
        }
    }

    /**
     * The next coin to toss, once its price is in (or it has waited long enough). A drop the price shows is under
     * your minimum gets no coin: its chat line comes straight back and the tracker skips it as usual.
     */
    private static Flip next(long now) {
        while (true) {
            Flip flip = QUEUE.peek();
            if (flip == null) return null;
            PriceService.Quote quote = flip.price.getNow(null);
            long minimum = Math.max(Config.get().minPrice, Config.get().flipMinPrice);
            if (quote == null && !flip.preview && minimum > 0 && now - flip.seed < PRICE_WAIT_NANOS) return null;
            QUEUE.poll();
            if (flip.preview || !belowMinimum(flip, quote, minimum)) return flip;
            release(flip, false);
        }
    }

    /**
     * Under the tracking minimum (not tracked) or the coin flip minimum (tracked, no coin). With a minimum set, a
     * drop whose price couldn't be found gets no coin either, unless it's one of the named rare drops.
     */
    static boolean belowMinimum(Flip flip, PriceService.Quote quote, long minimum) {
        if (minimum <= 0) return false;
        if (quote == null || !quote.found()) {
            return !com.eldrit.archfein.achievements.Achievements.isNamedRare(flip.item);
        }
        return quote.price() * Math.max(1, flip.amount) < minimum;
    }

    /** Later flips in a queue play faster so a burst of drops doesn't take forever. */
    private static float speed() {
        return 1f + 0.55f * Math.min(QUEUE.size(), 3);
    }

    private static void land() {
        landed = true;
        release(current, true);
        boolean doubled = current.type == DropType.DOUBLED;
        PriceService.Quote quote = current.price.getNow(null);
        boolean rare = com.eldrit.archfein.achievements.Achievements.isNamedRare(current.item)
                || (quote != null && quote.found() && quote.price() * current.amount >= Config.get().rareThreshold);
        if (com.eldrit.archfein.sound.CustomSounds.playFor(doubled, rare, current.dye)) return;
        if (doubled) {
            sound(SoundEvents.PLAYER_LEVELUP, 1.15f, 0.55f);
            sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.9f);
        } else {
            sound(SoundEvents.ANVIL_LAND, 0.5f, 0.35f);
            sound(SoundEvents.FIRECHARGE_USE, 0.65f, 0.6f);
        }
    }

    /** Puts the held chat line back; {@code played} says whether a coin (and its sound) was shown. */
    private static void release(Flip flip, boolean played) {
        if (flip.held != null) Minecraft.getInstance().gui.hud.getChat().addServerSystemMessage(flip.held);
        flip.landed.complete(played);
    }

    /** Lands every waiting coin at once (when leaving a server): chat lines come back, drops get recorded. */
    public static void flush() {
        if (current != null && !landed) release(current, false);
        current = null;
        Flip flip;
        while ((flip = QUEUE.poll()) != null) release(flip, false);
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
        if (logFrames) countFrame();
        draw(g, mc, flip.type, flip.item, flip.amount, value(flip), elapsed, flip.seed);
    }

    private static String value(Flip flip) {
        PriceService.Quote quote = flip.price.getNow(null);
        if (quote == null || !quote.found()) return null;
        return (flip.type == DropType.DOUBLED ? "+" : "-") + Fmt.coins(quote.price() * flip.amount) + " coins";
    }

    /** One frame of the animation, {@code t} milliseconds in. */
    public static void draw(GuiGraphicsExtractor g, Minecraft mc, DropType type, String item, int amount, String value,
                            float t, long seed) {
        if (PlayerScene.available(mc)) scene(g, mc, type, item, amount, value, t, seed);
        else plain(g, mc.font, type, item, amount, value, t, seed);
    }

    /** True while a flip is filling the screen with the player scene (the rest of the HUD stays out of the way). */
    public static boolean coversScreen() {
        return current != null && PlayerScene.available(Minecraft.getInstance());
    }

    /** The coin's turn in radians, from the animation when the player scene is on. */
    private static double spin(DropType type, float t) {
        if (!PlayerScene.available(Minecraft.getInstance())) return angle(type, t);
        double turn = Math.toRadians(PlayerScene.pose(t).spin());
        if (type != DropType.DELETED) return turn;
        // Deleted turns half a turn more, spread over the flight, so both results start on the same face and nothing
        // gives the result away before the catch.
        float u = Math.clamp((t - 300f) / (LAND - 300f), 0f, 1f);
        return turn + Math.PI * u * u * (3 - 2 * u);
    }

    /**
     * The cinematic: black screen, your player waist-up flicking the coin, the camera following it up and back
     * down onto the fist, then pushing in on the coin as the hand presents it. The held item reacts to the result:
     * a second one pops out when doubled, it burns away when deleted.
     */
    private static void scene(GuiGraphicsExtractor g, Minecraft mc, DropType type, String item, int amount, String value,
                              float t, long seed) {
        boolean doubled = type == DropType.DOUBLED;
        int w = g.guiWidth();
        int h = g.guiHeight();
        float since = t - LAND;
        int resultColour = doubled ? GOLD : EMBER;

        // Black comes up first, the player rises into it; at the end the player sinks away, then the black fades.
        float black = t < 90 ? Anim.easeOutCubic(t / 90f)
                : t > HOLD + 250 ? 1f - Anim.easeOutCubic((t - HOLD - 250) / (END - HOLD - 250)) : 1f;
        float rise = t < 260 ? 0.4f * (float) Math.pow(1f - Anim.easeOutCubic(t / 260f), 1.5)
                : t > HOLD ? 0.8f * (float) Math.pow(Math.min(1f, (t - HOLD) / 300f), 2) : 0f;
        float fade = t < HOLD ? 1f : 1f - Anim.easeOutCubic(Math.min(1f, (t - HOLD) / 300f));

        PlayerScene.Frame frame = PlayerScene.frame(t, w, h, rise);
        float cx = frame.coinX();
        float cy = frame.coinY();
        float radius = frame.coinRadius();
        float ix = frame.itemX();
        float iy = frame.itemY();

        // A jolt when a roll is deleted: everything shakes.
        if (!doubled && since > 0 && since < 420) {
            Random shake = new Random((long) (since / 28) * 7919 + seed);
            float k = (1f - since / 420f) * h * 0.014f;
            float dx = (shake.nextFloat() - 0.5f) * 2 * k;
            float dy = (shake.nextFloat() - 0.5f) * 2 * k;
            cx += dx;
            cy += dy;
            ix += dx;
            iy += dy;
        }

        g.nextStratum();
        g.fill(0, 0, w, h, colour(0xFF000000, black));
        // A faint light behind the player so the silhouette reads against the black, and a warm rim light
        // behind the hand holding the drop.
        sprite(g, GLOW, GLOW_PX, w / 2f, h * (0.36f + rise), h * 1.5f, h * 1.2f, 0, colour(0xFF2A1418, 0.9f * fade));
        float itemSize = Math.max(radius * 1.5f, h * 0.06f);
        sprite(g, GLOW, GLOW_PX, ix, iy, itemSize * 4.5f, itemSize * 4.5f, 0, colour(0xFFB07A3A, 0.75f * fade));
        if (since >= 0) {
            float in = Anim.easeOutCubic(since / 600f);
            sprite(g, GLOW, GLOW_PX, w / 2f, h * (0.36f + rise), h * 1.8f, h * 1.4f, 0,
                    colour(doubled ? 0xFF3A2A08 : 0xFF3A0A06, in * fade));
        }

        // Doubled: rays burst out behind the player. Deleted: no jackpot rays, a ring of fire collapses onto the
        // coin and the room goes a dull red.
        if (since >= 0 && !doubled) {
            float in = Anim.easeOutCubic(since / 500f);
            g.fill(0, 0, w, h, colour(0xFF2A0604, 0.55f * in * fade));
            float pull = Math.min(1f, since / 420f);
            if (pull < 1f) {
                float size = radius * (9f - 6.5f * pull * pull);
                sprite(g, RING, RING_PX, cx, cy, size, size, 0, colour(0xFFFF5A2A, 0.8f * (1f - pull * 0.6f) * fade));
            }
            sprite(g, GLOW, GLOW_PX, cx, cy, radius * 4f, radius * 4f, 0, colour(0xFF8A1A0A, 0.5f * in * fade));
        }
        if (since >= 0 && doubled) {
            float in = Anim.easeOutCubic(since / 400f);
            float turn = t * (doubled ? 0.00045f : -0.00035f);
            float flicker = doubled ? 1f : 0.7f + 0.3f * (float) Math.abs(Math.sin(t / 37f) * Math.sin(t / 23f));
            sprite(g, GLOW, GLOW_PX, cx, cy, radius * 5f, radius * 5f, 0, colour(resultColour, 0.45f * in * fade));
            sprite(g, RAYS, RAYS_PX, cx, cy, radius * 9f * in, radius * 9f * in, turn,
                    colour(resultColour, 0.6f * fade * flicker));
            sprite(g, RAYS, RAYS_PX, cx, cy, radius * 6.5f * in, radius * 6.5f * in, -turn * 1.6f + 0.2f,
                    colour(doubled ? 0xFFFFFFFF : 0xFFFFB347, 0.4f * fade * flicker));
        }

        // Deleted: the drop is gone from the hand a moment after the coin lands.
        boolean burned = !doubled && since > BURN_MS;
        if (fade > 0) PlayerScene.drawPlayer(g, mc, frame, burned ? net.minecraft.world.item.ItemStack.EMPTY
                : PlayerScene.held(item));

        g.nextStratum();
        // Fade the cut-off torso into the black, and darken the body as the camera closes in on the coin.
        g.fillGradient(0, (int) (h * 0.42f), w, (int) (h * 0.62f), 0x00000000, colour(0xFF000000, 0.45f * black));
        g.fillGradient(0, (int) (h * 0.62f), w, (int) (h * 0.78f), colour(0xFF000000, 0.45f * black),
                colour(0xFF000000, black));
        g.fill(0, (int) (h * 0.78f), w, h, colour(0xFF000000, black));
        if (since >= 0 && !doubled) {
            float in = Anim.easeOutCubic(since / 500f) * fade;
            g.fillGradient(0, 0, w, (int) (h * 0.3f), colour(0xFF3A0000, 0.7f * in), 0x00000000);
        }
        float spotlight = Anim.easeOutCubic(Math.clamp((t - 2850) / 700f, 0f, 1f)) * fade;
        if (spotlight > 0) g.fill(0, 0, w, h, colour(0xFF000000, 0.58f * spotlight));

        // Keep the drop in hand readable: a soft warm light over it.
        if (!burned) sprite(g, GLOW, GLOW_PX, ix, iy, itemSize * 2.2f, itemSize * 2.2f, 0, colour(0xFFFFE2B0, 0.34f * fade));

        // The item's fate.
        if (since >= 0) itemOutcome(g, mc, doubled, item, ix, iy, itemSize, since, seed, fade);

        double angle = spin(type, t);

        // Once caught, a tight halo in front of the body so the coin stands out from the rays behind.
        if (since >= 0) {
            float in = Anim.easeOutCubic(since / 400f);
            sprite(g, GLOW, GLOW_PX, cx, cy, radius * 3f, radius * 3f, 0, colour(resultColour, 0.5f * in * fade));
        }

        // Motion smear while it spins fast: one faint copy a moment behind.
        if (since < 0 && t > 320) {
            double behind = spin(type, t - 16f);
            if (Math.abs(angle - behind) > 0.25) coin(g, cx, cy, radius, behind, 0.16f * fade);
        }
        coin(g, cx, cy, radius, angle, fade);
        if (t > 60 && t < 380) {
            float glint = (float) Math.sin(Math.PI * (t - 60) / 320f);
            sprite(g, SPARK, SPARK_PX, cx - radius * 0.45f, cy - radius * 0.45f, radius * 1.4f * glint,
                    radius * 1.4f * glint, t / 400f, colour(0xFFFFFFFF, glint * fade));
        }

        if (since >= 0) {
            float flash = 1f - since / 380f;
            if (flash > 0) {
                float size = radius * (2.6f + since / 140f);
                sprite(g, GLOW, GLOW_PX, cx, cy, size * 0.8f, size * 0.8f, 0, colour(0xFFFFFFFF, flash * 0.5f));
            }
            float wave = since / 750f;
            if (wave < 1) {
                float size = doubled ? radius * (2.2f + 3.4f * Anim.easeOutCubic(wave))
                        : radius * (5.5f - 3.3f * Anim.easeOutCubic(wave));
                sprite(g, RING, RING_PX, cx, cy, size, size, 0, colour(resultColour, (1f - wave) * fade));
            }
            if (doubled) particles(g, true, cx, cy, radius, since, seed, fade);
        }

        labels(g, mc.font, doubled, item, amount, value, w / 2f, h * 0.75f, t, fade);
    }

    /** Doubled: a second copy of the drop pops out of the hand. Deleted: the drop flares, shrinks and burns away. */
    private static void itemOutcome(GuiGraphicsExtractor g, Minecraft mc, boolean doubled, String item, float x, float y,
                                    float size, float since, long seed, float fade) {
        net.minecraft.world.item.ItemStack stack = PlayerScene.held(item);
        if (doubled) {
            float u = Math.min(1f, since / 650f);
            float pop = Anim.easeOutBack(u);
            // Up and out of the hand, then settling beside it with a small bounce.
            float px = x - size * 1.1f * pop;
            float py = y - size * (1.2f * (float) Math.sin(Math.PI * Math.min(1f, since / 500f)) * (1f - u * 0.4f)
                    + 1.5f * pop);
            px = Math.max(px, size * 1.6f);
            py = Math.max(py, size * 1.6f);
            float scale = size * 1.3f / 16f * (0.4f + 0.6f * pop) * (since > 0 ? 1f : 0f);
            sprite(g, GLOW, GLOW_PX, px, py, size * 3f, size * 3f, 0, colour(GOLD, 0.6f * fade * (1f - u * 0.4f)));
            itemIcon(g, stack, px, py, scale * fade);
            if (since > 200) {
                float tick = Anim.easeOutBack(Math.min(1f, (since - 200) / 300f));
                Matrix3x2fStack pose = g.pose();
                pose.pushMatrix();
                pose.translate(px + size * 0.75f, py + size * 0.55f);
                pose.scale(2f * tick, 2f * tick);
                String x2 = "×2";
                g.text(mc.font, x2, -mc.font.width(x2) / 2, -4, colour(GOLD, fade), true);
                pose.popMatrix();
            }
            particles(g, true, px, py, size * 0.5f, since, seed + 7, fade * 0.6f);
        } else if (since < BURN_MS) {
            // Red hot: a growing ember glow around the drop, still in the hand.
            float heat = since / BURN_MS;
            sprite(g, GLOW, GLOW_PX, x, y, size * (2f + 2.5f * heat), size * (2f + 2.5f * heat), 0,
                    colour(EMBER, (0.35f + 0.6f * heat) * fade));
        } else {
            // Gone: a flash, then embers rising from where it was.
            float burst = since - BURN_MS;
            float flash = 1f - burst / 300f;
            if (flash > 0) sprite(g, GLOW, GLOW_PX, x, y, size * 5f, size * 5f, 0, colour(0xFFFFB070, flash * fade));
            particles(g, false, x, y, size * 1.1f, burst, seed + 7, fade);
            particles(g, false, x, y - size * 0.3f, size * 0.8f, burst + 120, seed + 13, fade);
        }
    }

    private static void itemIcon(GuiGraphicsExtractor g, net.minecraft.world.item.ItemStack stack, float x, float y,
                                 float scale) {
        if (scale <= 0.01f || stack.isEmpty()) return;
        Matrix3x2fStack pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        g.item(stack, -8, -8);
        pose.popMatrix();
    }

    /** Without a player (or with the scene turned off): just the coin, tossed in the middle of the screen. */
    private static void plain(GuiGraphicsExtractor g, Font font, DropType type, String item, int amount, String value,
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
        if (!doubled) {
            // Grey smoke rising and spreading where the drop burned.
            for (int i = 0; i < 9; i++) {
                Random r = new Random(seed * 17 + i);
                float age = seconds - r.nextFloat() * 0.3f;
                float life = 1.2f + r.nextFloat() * 0.8f;
                if (age <= 0 || age >= life) continue;
                float u = age / life;
                float x = cx + (r.nextFloat() - 0.5f) * radius * (1f + 2f * u);
                float y = cy - radius * (0.4f + 3.2f * u) * (0.7f + r.nextFloat() * 0.6f);
                float s = radius * (1.4f + 2.6f * u);
                sprite(g, GLOW, GLOW_PX, x, y, s, s, 0, colour(0xFF4A4440, 0.17f * (1f - u) * fade));
            }
        }
        int count = doubled ? 34 : 24;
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
                float delay = r.nextFloat() * 0.35f;
                age = seconds - delay;
                life = 0.9f + r.nextFloat() * 0.8f;
                float start = (r.nextFloat() - 0.5f) * radius * 1.8f;
                x = cx + start + (float) Math.sin(age * 5 + i) * radius * 0.18f + (r.nextFloat() - 0.5f) * radius * age;
                y = cy + radius * 0.4f + (r.nextFloat() - 0.5f) * radius * 0.9f - age * radius * (1.6f + r.nextFloat() * 1.6f);
                tint = Draw.lerpColor(0xFFFFC04A, 0xFFFF2A1A, r.nextFloat());
                size = radius * (0.1f + r.nextFloat() * 0.12f);
            }
            if (age <= 0 || age >= life) continue;
            float left = 1f - age / life;
            float twinkle = 0.65f + 0.35f * (float) Math.sin(age * 22 + i * 1.7f);
            float spin = age * (doubled ? 3f : 1.2f) * (i % 2 == 0 ? 1 : -1);
            float sz = size * (0.6f + 0.4f * left);
            if (doubled) {
                sprite(g, SPARK, SPARK_PX, x, y, sz, sz, spin, colour(tint, left * twinkle * fade));
            } else {
                float flick = 0.55f + 0.45f * (float) Math.abs(Math.sin(age * 17 + i * 2.3f));
                int half = Math.max(1, Math.round(sz * 0.35f));
                g.fill((int) x - half, (int) y - half, (int) x + half, (int) y + half, colour(tint, left * flick * fade));
            }
        }
    }

    /** Under the coin: what's at stake while it spins, then the verdict, the item and what it was worth. */
    private static void labels(GuiGraphicsExtractor g, Font font, boolean doubled, String item, int amount,
                               String value, float cx, float top, float t, float fade) {
        float since = t - LAND;
        float intro = Anim.easeOutCubic((t - 150) / 350f);
        String name = item + (amount > 1 ? " x" + amount : "");

        if (since < 0) {
            float dots = 1 + (t / 350f) % 3;
            String suspense = "DOUBLE OR NOTHING" + ".".repeat((int) dots);
            float a = intro * (0.85f + 0.15f * (float) Math.sin(t / 300f));
            outlined(g, font, suspense, cx - font.width("DOUBLE OR NOTHING") * 0.5f, top + 5, 1f, 0xFFFFE6A0,
                    0xFFFFC34D, a, false);
        } else {
            float pop = Anim.easeOutBack(since / 380f);
            String verdict = doubled ? "DOUBLED!" : "DELETED!";
            float big = 2.3f * pop;
            if (big > 0.05f) {
                outlined(g, font, verdict, cx, top - 2 + 9 * (2.3f - big) * 0.5f, big,
                        doubled ? 0xFFFFFFFF : 0xFFFFB0A0, doubled ? GOLD : LOSE, fade, true);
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
