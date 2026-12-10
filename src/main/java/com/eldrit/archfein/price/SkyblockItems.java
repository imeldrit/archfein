package com.eldrit.archfein.price;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.core.ItemNames;
import com.google.common.collect.ImmutableMultimap;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ResolvableProfile;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What SkyBlock items really look like, so the coin flip and the menus show the item you know and not a vanilla
 * stand-in. Hypixel's public item list (no key, nothing about you is sent) gives each item's head texture, its
 * model in Hypixel's own resource pack, glint and leather colour. A trimmed copy is kept in
 * config/archfein/skyblock-items.json and refreshed every few days.
 *
 * <p>An item you're carrying wins over all of that: the copy in your inventory is used as it is.
 */
public final class SkyblockItems {
    private static final String URL = "https://api.hypixel.net/v2/resources/skyblock/items";
    private static final long REFRESH_MS = Duration.ofDays(3).toMillis();
    private static final Gson GSON = new Gson();

    /** One item as Hypixel describes it; only what the look needs. */
    record Entry(String id, String name, String material, int durability, String skin, String signature,
                 String model, boolean glowing, String color) {
    }

    /** Normalised name → item. Empty until the list is loaded. */
    private static volatile Map<String, Entry> byName = Map.of();
    private static final Map<String, ItemStack> BUILT = new ConcurrentHashMap<>();
    private static volatile boolean loading;

    private SkyblockItems() {
    }

    /** Loads the cached list (and refreshes it in the background when it's old). Safe to call more than once. */
    public static void load() {
        if (loading || !byName.isEmpty()) return;
        loading = true;
        Thread.ofVirtual().name("Archfein items").start(() -> {
            try {
                Path file = file();
                boolean fresh = Files.exists(file)
                        && System.currentTimeMillis() - Files.getLastModifiedTime(file).toMillis() < REFRESH_MS;
                if (Files.exists(file)) use(read(Files.readString(file, StandardCharsets.UTF_8)));
                if (!fresh) {
                    Map<String, Entry> latest = download();
                    if (!latest.isEmpty()) {
                        use(latest);
                        Files.createDirectories(file.getParent());
                        Files.writeString(file, GSON.toJson(latest.values()), StandardCharsets.UTF_8);
                    }
                }
            } catch (IOException | RuntimeException e) {
                Archfein.LOG.warn("Couldn't load SkyBlock item looks: {}", e.toString());
            } finally {
                loading = false;
            }
        });
    }

    /** The item that looks like it does in game, or null when it isn't known (yet). */
    public static ItemStack stack(String name) {
        Entry entry = byName.get(ItemNames.normalize(name));
        ItemStack carried = fromInventory(entry, name);
        if (carried != null) return carried;
        if (entry == null) return null;
        ItemStack built = BUILT.get(entry.id);
        if (built != null) return built;
        built = build(entry);
        // Before a world loads the game can't make items yet: try again later rather than remember the failure.
        if (!built.isEmpty()) BUILT.put(entry.id, built);
        return built;
    }

    /** The same item from your inventory, matched by its SkyBlock id (or by name when the id isn't known). */
    private static ItemStack fromInventory(Entry entry, String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        String wanted = ItemNames.normalize(name);
        Inventory inventory = mc.player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) continue;
            CustomData data = stack.get(DataComponents.CUSTOM_DATA);
            String id = data == null ? "" : data.copyTag().getStringOr("id", "");
            boolean same = entry != null ? entry.id.equals(id)
                    : ItemNames.normalize(stack.getHoverName().getString()).equals(wanted);
            if (same) return stack.copyWithCount(1);
        }
        return null;
    }

    private static ItemStack build(Entry e) {
        try {
            ItemStack stack;
            if (e.model != null && !e.model.isEmpty()) {
                // Hypixel's server resource pack has the model; the base item only matters if the pack is off.
                stack = new ItemStack(base(e));
                Identifier model = Identifier.tryParse(e.model);
                if (model != null) stack.set(DataComponents.ITEM_MODEL, model);
            } else if (e.skin != null && !e.skin.isEmpty()) {
                stack = new ItemStack(Items.PLAYER_HEAD);
                Property textures = e.signature == null ? new Property("textures", e.skin)
                        : new Property("textures", e.skin, e.signature);
                GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(e.skin.getBytes(StandardCharsets.UTF_8)),
                        "archfein", new PropertyMap(ImmutableMultimap.of("textures", textures)));
                stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile));
            } else {
                stack = new ItemStack(base(e));
            }
            // Resource packs that retexture SkyBlock items look at this id.
            CompoundTag tag = new CompoundTag();
            tag.putString("id", e.id);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            if (e.glowing) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            int rgb = rgb(e.color);
            if (rgb >= 0) stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
            return stack;
        } catch (RuntimeException notReady) {
            return ItemStack.EMPTY;
        }
    }

    /** Hypixel still names items the 1.8 way; the few that changed, then the rest as they are. */
    private static Item base(Entry e) {
        String material = e.material == null ? "paper" : e.material.toLowerCase(java.util.Locale.ROOT);
        String modern = switch (material) {
            case "skull_item" -> e.durability == 3 ? "player_head" : "skeleton_skull";
            case "ink_sack" -> "ink_sac";
            case "raw_fish" -> "cod";
            case "empty_map" -> "map";
            case "gold_sword" -> "golden_sword";
            case "gold_hoe" -> "golden_hoe";
            case "gold_pickaxe" -> "golden_pickaxe";
            case "gold_axe" -> "golden_axe";
            case "gold_helmet" -> "golden_helmet";
            case "gold_chestplate" -> "golden_chestplate";
            case "gold_leggings" -> "golden_leggings";
            case "gold_boots" -> "golden_boots";
            case "stained_clay" -> "terracotta";
            case "stained_glass" -> "glass";
            case "wool" -> "white_wool";
            case "red_rose" -> "poppy";
            case "wood_sword" -> "wooden_sword";
            case "watch" -> "clock";
            case "sulphur" -> "gunpowder";
            case "firework_charge" -> "firework_star";
            default -> material;
        };
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("minecraft", modern));
        return item == null || item == Items.AIR ? Items.PAPER : item;
    }

    private static int rgb(String color) {
        if (color == null) return -1;
        String[] parts = color.split(",");
        if (parts.length != 3) return -1;
        try {
            return (Integer.parseInt(parts[0].trim()) << 16) | (Integer.parseInt(parts[1].trim()) << 8)
                    | Integer.parseInt(parts[2].trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void use(Map<String, Entry> entries) {
        Map<String, Entry> names = new HashMap<>();
        for (Entry e : entries.values()) if (e.name != null) names.put(ItemNames.normalize(e.name), e);
        byName = Map.copyOf(names);
        BUILT.clear();
    }

    private static Map<String, Entry> read(String json) {
        Map<String, Entry> out = new HashMap<>();
        for (JsonElement el : JsonParser.parseString(json).getAsJsonArray()) {
            Entry e = GSON.fromJson(el, Entry.class);
            if (e != null && e.id != null) out.put(e.id, e);
        }
        return out;
    }

    private static Map<String, Entry> download() throws IOException {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(URL)).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "Archfein/" + Archfein.version()).GET().build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
            JsonArray items = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("items");
            Map<String, Entry> out = new HashMap<>();
            for (JsonElement el : items) {
                JsonObject o = el.getAsJsonObject();
                String id = string(o, "id");
                if (id == null) continue;
                JsonObject skin = o.has("skin") && o.get("skin").isJsonObject() ? o.getAsJsonObject("skin") : null;
                out.put(id, new Entry(id, string(o, "name"), string(o, "material"),
                        o.has("durability") ? o.get("durability").getAsInt() : 0,
                        skin == null ? null : string(skin, "value"), skin == null ? null : string(skin, "signature"),
                        string(o, "item_model"), o.has("glowing") && o.get("glowing").getAsBoolean(),
                        string(o, "color")));
            }
            return out;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
    }

    private static String string(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v == null || v.isJsonNull() ? null : v.getAsString();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve(Archfein.MOD_ID).resolve("skyblock-items.json");
    }
}
