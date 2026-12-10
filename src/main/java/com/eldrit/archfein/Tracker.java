package com.eldrit.archfein;

import com.eldrit.archfein.achievements.Achievements;
import com.eldrit.archfein.achievements.Achievements.Achievement;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.ChatParser;
import com.eldrit.archfein.core.FindParser;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.core.HelmetDrop;
import com.eldrit.archfein.core.ItemNames;
import com.eldrit.archfein.data.DataStore;
import com.eldrit.archfein.data.DropRecord;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.data.PlayerData;
import com.eldrit.archfein.hud.CoinFlip;
import com.eldrit.archfein.hud.Popups;
import com.eldrit.archfein.medal.Medal;
import com.eldrit.archfein.price.PriceService;
import com.eldrit.archfein.sound.CustomSounds;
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
    private static final FindParser FINDS = new FindParser(Tracker::isMe, System::currentTimeMillis);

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
                && !text.startsWith("WOW! ") && !text.contains(" chance!") && !text.contains("DROP!")
                && !text.contains("REWARD!")) return true;
        for (FindParser.Find find : FINDS.accept(text)) found(find);
        List<HelmetDrop> drops = PARSER.accept(text);
        if (drops.isEmpty()) return true;
        boolean flip = CoinFlip.enabled();
        boolean holding = false;
        for (int i = 0; i < drops.size(); i++) {
            HelmetDrop drop = drops.get(i);
            CompletableFuture<PriceService.Quote> price = PriceService.quote(drop.item());
            // No coin for a drop we already know is under a minimum (the coin also checks once the price is in).
            PriceService.Quote known = price.getNow(null);
            boolean flipThis = flip && !belowMinimum(drop, known) && !belowFlipMinimum(drop, known);
            // One message can finish more than one roll; it comes back with the last coin.
            boolean last = i == drops.size() - 1;
            Component held = flipThis && last ? message : null;
            handle(drop, flipThis, held, price);
            if (last) holding = flipThis;
        }
        return !holding;
    }

    /** Prices a drop off-thread, then records it on the game thread. */
    public static void handle(HelmetDrop drop) {
        handle(drop, false, null, PriceService.quote(drop.item()));
    }

    /** True when the drop's price is known and the whole drop is worth less than the minimum in Settings. */
    static boolean belowMinimum(HelmetDrop drop, PriceService.Quote quote) {
        long minimum = Config.get().minPrice;
        return minimum > 0 && quote != null && quote.found() && quote.price() * Math.max(1, drop.amount()) < minimum;
    }

    /** True when the drop's price is known and it's worth less than the coin flip minimum (still tracked). */
    static boolean belowFlipMinimum(HelmetDrop drop, PriceService.Quote quote) {
        long minimum = Config.get().flipMinPrice;
        return minimum > 0 && quote != null && quote.found() && quote.price() * Math.max(1, drop.amount()) < minimum;
    }

    /**
     * Prices a drop off-thread and, with {@code flip}, tosses the coin for it; the drop is recorded on the game
     * thread once both the price is in and the coin has landed.
     */
    private static void handle(HelmetDrop drop, boolean flip, Component held,
                               CompletableFuture<PriceService.Quote> quote) {
        long at = System.currentTimeMillis();
        pricing++;
        CompletableFuture<PriceService.Quote> price = quote
                .completeOnTimeout(new PriceService.Quote(null, 0, false), PRICE_WAIT_SECONDS, TimeUnit.SECONDS);
        price.thenAccept(q -> {
            if (q != null && q.tag() != null) SEEN_TAGS.add(q.tag());
        });
        CompletableFuture<Boolean> landed = flip ? CoinFlip.start(drop, held, price) : CompletableFuture.completedFuture(false);
        price.thenCombine(landed, java.util.Map::entry)
                .thenAccept(result -> Minecraft.getInstance().execute(() -> {
                    PriceService.Quote q = result.getKey();
                    boolean played = result.getValue();
                    pricing = Math.max(0, pricing - 1);
                    if (belowMinimum(drop, q)) {
                        skipped(drop, q);
                        return;
                    }
                    String tag = q.tag() != null ? q.tag() : PriceService.tagFor(drop.item());
                    record(DropRecord.of(drop, at, tag, q.price(), q.found()), played);
                }));
    }

    /** A drop under the minimum: not counted anywhere, just a quiet note in chat. */
    private static void skipped(HelmetDrop drop, PriceService.Quote quote) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Config.get().chatValue) return;
        player.sendSystemMessage(Component.literal("§4§l⚔ §cArchfein §8» §7" + drop.item() + " §8("
                + Fmt.coins(quote.price() * Math.max(1, drop.amount())) + ") is under your minimum of "
                + Fmt.coins(Config.get().minPrice) + "; not tracked."));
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
        com.eldrit.archfein.online.Online.pushStatsSoon(15_000);
    }

    private static void tell(DropRecord drop, boolean rare, boolean flipped) {
        Config config = Config.get();
        boolean doubled = drop.type == DropType.DOUBLED;
        // The coin already played a landing sound; otherwise your own sound file (if any) comes first.
        boolean custom = !flipped && CustomSounds.playFor(doubled, rare, drop.dye);
        if (rare) Popups.rareDrop(drop, !flipped && !custom);
        else if (config.sounds && !flipped && !custom) Popups.playDropSound(doubled);

        if (!config.chatValue) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        String amount = drop.amount > 1 ? " §8x" + drop.amount : "";
        String value = drop.priced ? (doubled ? "§a+" : "§c-") + Fmt.coins(drop.coins) : "§7no price";
        String verb = doubled ? "§6doubled" : "§cdeleted";
        String net = Fmt.signedCoins(SESSION.net());
        String netColour = SESSION.net() >= 0 ? "§a" : "§c";
        player.sendSystemMessage(Component.literal("§4§l⚔ §cArchfein §8» " + value + " §f" + drop.item + amount
                + " §7" + verb + " §8(§7session " + netColour + net + "§8)"));
    }

    // ---- Drops you find yourself --------------------------------------------------------------------

    /**
     * A rare drop you found (helmet or not): priced off-thread, then added to your finds and checked for the
     * Found achievements. Nothing goes to chat; Hypixel already said it.
     */
    private static void found(FindParser.Find find) {
        long at = System.currentTimeMillis();
        PriceService.quote(find.item())
                .completeOnTimeout(new PriceService.Quote(null, 0, false), PRICE_WAIT_SECONDS, TimeUnit.SECONDS)
                .thenAccept(q -> Minecraft.getInstance().execute(() -> {
                    double coins = q.price() * Math.max(1, find.amount());
                    PlayerData data = data();
                    data.found.add(find.item(), find.amount(), coins, find.dye());
                    Achievements.FoundDrop drop = new Achievements.FoundDrop(find.item(), find.amount(), coins,
                            find.dye(), find.odds(), at);
                    List<Achievement> unlocked = Achievements.check(
                            Achievements.Context.found(data, drop, Config.get().rareThreshold));
                    markDirty();
                    for (Achievement a : unlocked) Popups.achievement(a);
                }));
    }

    // ---- Maintenance -----------------------------------------------------------------------------

    public static void markDirty() {
        dirty = true;
    }

    /** Saves a few seconds after changes, not on every drop. */
    private static long warmedAt;
    /** Every item tag dropped this session, recorded or not (drops under the minimum aren't recorded). */
    private static final java.util.Set<String> SEEN_TAGS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final long WARM_EVERY_MS = 5 * 60_000;

    /** With a minimum set, keeps the prices of items you've dropped before fresh, so coins needn't wait for them. */
    private static void warmPrices() {
        Config c = Config.get();
        long now = System.currentTimeMillis();
        if (c.minPrice <= 0 && c.flipMinPrice <= 0) return;
        if (owner == null || now - warmedAt < WARM_EVERY_MS) return;
        warmedAt = now;
        java.util.Set<String> tags = new java.util.LinkedHashSet<>(SEEN_TAGS);
        List<DropRecord> recent = data.total.recent;
        for (int i = recent.size() - 1; i >= 0 && tags.size() < 60; i--) {
            DropRecord r = recent.get(i);
            String tag = r.tag != null ? r.tag : PriceService.tagFor(r.item);
            if (tag != null) tags.add(tag);
        }
        PriceService.warm(tags);
    }

    public static void tick() {
        warmPrices();
        FindParser.Find late = FINDS.flush();
        if (late != null) found(late);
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
        HelmetWatch.resetSession();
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

    /** Runs a line of text through the parser without recording anything; for /archfein test. */
    public static String explain(String line) {
        ChatParser probe = new ChatParser(Tracker::isMe, System::currentTimeMillis);
        List<HelmetDrop> drops = probe.accept(line.replace("\\n", "\n"));
        if (drops.isEmpty()) {
            FindParser finds = new FindParser(Tracker::isMe, System::currentTimeMillis);
            List<FindParser.Find> found = finds.accept(line.replace("\\n", "\n"));
            if (found.isEmpty()) return "§7Not a drop message (or a drop that isn't yours).";
            FindParser.Find f = found.get(0);
            return String.format(Locale.ROOT, "§bFOUND §f%s §7x%d%s §8(counts for the Found achievements)", f.item(),
                    f.amount(), f.dye() ? " §d(dye)" : "");
        }
        HelmetDrop d = drops.get(0);
        String tag = PriceService.tagFor(d.item());
        return String.format(Locale.ROOT, "§a%s §f%s §7x%d%s §8→ §7tag %s", d.type(), d.item(), d.amount(),
                d.dye() ? " §d(dye)" : "", tag == null ? "§cnot found" : "§f" + tag);
    }
}
