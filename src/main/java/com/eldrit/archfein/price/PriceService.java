package com.eldrit.archfein.price;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.ItemNames;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Item prices from SkyCofl (sky.coflnet.com). Names from chat are matched to SkyBlock item tags through
 * SkyCofl's item list (cached on disk for a day); prices are fetched per tag and kept for ten minutes.
 * Everything runs off the game thread; callers get futures.
 */
public final class PriceService {
    private static final String API = "https://sky.coflnet.com/api";
    private static final long NAMES_MAX_AGE_MS = TimeUnit.HOURS.toMillis(24);
    private static final long PRICE_MAX_AGE_MS = TimeUnit.MINUTES.toMillis(10);

    /** A price for one copy of an item. {@code tag} is null when the item wasn't found. */
    public record Quote(String tag, double price, boolean found) {
        static final Quote UNKNOWN = new Quote(null, 0, false);
    }

    private record Price(double sell, double buy, long fetchedAt) {
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static volatile Map<String, String> tagsByName = Map.of();
    private static volatile CompletableFuture<Void> namesLoading;
    private static final Map<String, Price> PRICES = new ConcurrentHashMap<>();
    private static volatile String status = "Not loaded";

    private PriceService() {
    }

    public static String status() {
        return status;
    }

    public static int knownItems() {
        return tagsByName.size();
    }

    /** Starts loading the item list (from disk if fresh, else from SkyCofl). Safe to call more than once. */
    public static synchronized CompletableFuture<Void> loadNames(boolean forceDownload) {
        if (namesLoading != null && !namesLoading.isDone()) return namesLoading;
        namesLoading = CompletableFuture.runAsync(() -> {
            Path cache = Config.folder().resolve("skycofl-items.json");
            try {
                String json = null;
                if (!forceDownload && Files.exists(cache)
                        && System.currentTimeMillis() - Files.getLastModifiedTime(cache).toMillis() < NAMES_MAX_AGE_MS) {
                    json = Files.readString(cache, StandardCharsets.UTF_8);
                }
                if (json == null) {
                    status = "Downloading item list...";
                    json = get(API + "/items");
                    Files.createDirectories(cache.getParent());
                    Files.writeString(cache, json, StandardCharsets.UTF_8);
                }
                tagsByName = parseNames(json);
                status = "Ready (" + tagsByName.size() + " items)";
            } catch (Exception e) {
                // An old cache beats nothing.
                try {
                    if (Files.exists(cache)) {
                        tagsByName = parseNames(Files.readString(cache, StandardCharsets.UTF_8));
                        status = "Offline, using saved item list";
                        return;
                    }
                } catch (Exception ignored) {
                    // fall through
                }
                status = "Price server unreachable";
                Archfein.LOG.warn("Couldn't load SkyCofl's item list", e);
            }
        });
        return namesLoading;
    }

    /**
     * SkyCofl's list has a few names more than once (old ids, starred versions, "null"). Prefer bazaar items,
     * then plain tags (no ":" data value, no STARRED_ prefix), then the first one seen.
     */
    static Map<String, String> parseNames(String json) {
        JsonArray array = JsonParser.parseString(json).getAsJsonArray();
        Map<String, String> tags = new HashMap<>();
        Map<String, Integer> rank = new HashMap<>();
        for (JsonElement element : array) {
            if (!element.isJsonObject()) continue;
            JsonObject item = element.getAsJsonObject();
            if (!item.has("name") || !item.has("tag") || item.get("name").isJsonNull()) continue;
            String name = item.get("name").getAsString();
            String tag = item.get("tag").getAsString();
            if (name.isBlank() || name.equals("null")) continue;
            String flags = item.has("flags") && !item.get("flags").isJsonNull() ? item.get("flags").getAsString() : "";
            int score = (flags.contains("BAZAAR") ? 4 : 0) + (tag.contains(":") ? 0 : 2) + (tag.startsWith("STARRED_") ? 0 : 1);
            String key = ItemNames.normalize(name);
            if (key.isEmpty()) continue;
            Integer best = rank.get(key);
            if (best == null || score > best) {
                rank.put(key, score);
                tags.put(key, tag);
            }
        }
        return Map.copyOf(tags);
    }

    /** SkyCofl's tag for an item name, or null. */
    public static String tagFor(String itemName) {
        return tagsByName.get(ItemNames.normalize(itemName));
    }

    /** One copy's price, in the current {@link Config.PriceMode}. Never fails: unknown items cost 0. */
    public static CompletableFuture<Quote> quote(String itemName) {
        CompletableFuture<Void> names = namesLoading != null ? namesLoading : loadNames(false);
        return names.handle((ok, error) -> tagFor(itemName))
                .thenCompose(tag -> tag == null ? CompletableFuture.completedFuture(Quote.UNKNOWN) : quoteTag(tag))
                .exceptionally(e -> Quote.UNKNOWN);
    }

    public static CompletableFuture<Quote> quoteTag(String tag) {
        Price cached = PRICES.get(tag);
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < PRICE_MAX_AGE_MS) {
            return CompletableFuture.completedFuture(new Quote(tag, pick(cached), true));
        }
        return CompletableFuture.supplyAsync(() -> {
            try {
                String body = get(API + "/item/price/" + URLEncoder.encode(tag, StandardCharsets.UTF_8) + "/current");
                JsonObject json = JsonParser.parseString(body).getAsJsonObject();
                Price price = new Price(number(json, "sell"), number(json, "buy"), System.currentTimeMillis());
                PRICES.put(tag, price);
                return new Quote(tag, pick(price), true);
            } catch (Exception e) {
                Archfein.LOG.debug("No SkyCofl price for {}", tag, e);
                // A stale price beats none.
                return cached != null ? new Quote(tag, pick(cached), true) : new Quote(tag, 0, false);
            }
        });
    }

    /**
     * Fetches prices for {@code tags} that aren't fresh in the cache, one after another in the background, so the
     * next drop of one of them is priced at once.
     */
    public static void warm(java.util.Collection<String> tags) {
        long now = System.currentTimeMillis();
        CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
        for (String tag : tags) {
            Price cached = PRICES.get(tag);
            if (tag == null || (cached != null && now - cached.fetchedAt < PRICE_MAX_AGE_MS / 2)) continue;
            chain = chain.thenCompose(x -> quoteTag(tag)).exceptionally(e -> null);
        }
    }

    public static void clearPrices() {
        PRICES.clear();
    }

    private static double pick(Price price) {
        double preferred = Config.get().priceMode == Config.PriceMode.BUY ? price.buy : price.sell;
        double other = Config.get().priceMode == Config.PriceMode.BUY ? price.sell : price.buy;
        return preferred > 0 ? preferred : Math.max(0, other);
    }

    private static double number(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || value.isJsonNull() ? 0 : value.getAsDouble();
    }

    private static String get(String url) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15))
                .header("User-Agent", "Archfein/" + Archfein.version())
                .header("Accept", "application/json")
                .GET();
        String key = Config.get().skycoflApiKey;
        if (key != null && !key.isBlank()) builder.header("Authorization", "Bearer " + key.strip());
        HttpResponse<String> response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        // 204 = SkyCofl has nothing for this item.
        if (response.statusCode() / 100 != 2 || response.body() == null || response.body().isBlank()) {
            throw new IOException("HTTP " + response.statusCode() + " from " + url.toLowerCase(Locale.ROOT));
        }
        return response.body();
    }
}
