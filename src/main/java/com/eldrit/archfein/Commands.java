package com.eldrit.archfein;

import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.core.DropType;
import com.eldrit.archfein.core.Fmt;
import com.eldrit.archfein.data.Ledger;
import com.eldrit.archfein.gui.ArchScreen;
import com.eldrit.archfein.hud.HudEditScreen;
import com.eldrit.archfein.medal.Medal;
import com.eldrit.archfein.online.Online;
import com.eldrit.archfein.online.VipNames;
import com.eldrit.archfein.price.PriceService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/** /archfein (and /af): open the menu, move the HUD, reset, re-value, test a chat line. */
final class Commands {
    private static final String PREFIX = "§4§l⚔ §cArchfein §8» §7";
    private static long confirmResetUntil;

    private Commands() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
            add(dispatcher, "archfein");
            add(dispatcher, "af");
        });
    }

    private static void add(CommandDispatcher<FabricClientCommandSource> dispatcher, String name) {
        LiteralArgumentBuilder<FabricClientCommandSource> root = literal(name)
                .executes(c -> open(ArchScreen.Page.HOME))
                .then(literal("tracker").executes(c -> open(ArchScreen.Page.TRACKER)))
                .then(literal("achievements").executes(c -> open(ArchScreen.Page.ACHIEVEMENTS)))
                .then(literal("settings").executes(c -> open(ArchScreen.Page.SETTINGS)))
                .then(literal("hud").executes(c -> {
                    Archfein.openLater(() -> new HudEditScreen(null));
                    return 1;
                }))
                .then(literal("toggle").executes(c -> {
                    Config.get().hud.enabled = !Config.get().hud.enabled;
                    Config.save();
                    return say(c, "HUD " + (Config.get().hud.enabled ? "§ashown" : "§chidden") + "§7.");
                }))
                .then(literal("stats").executes(Commands::stats))
                .then(literal("online")
                        .executes(c -> say(c, "Online: §f" + Online.status()))
                        .then(literal("signin").executes(c -> {
                            Online.signIn().thenRun(() -> reply("Online: §f" + Online.status()));
                            return say(c, "Signing in…");
                        }))
                        .then(literal("off").executes(c -> {
                            Config.get().online.enabled = false;
                            Config.save();
                            Online.stopSharing();
                            return say(c, "Online features §coff§7: you're off the leaderboards.");
                        }))
                        .then(literal("on").executes(c -> {
                            Config.get().online.enabled = true;
                            Config.save();
                            Online.signIn().thenRun(() -> reply("Online: §f" + Online.status()));
                            return say(c, "Online features §aon§7. Signing in…");
                        })))
                .then(literal("lb")
                        .executes(c -> leaderboard(c, "net"))
                        .then(argument("board", StringArgumentType.word()).suggests(Commands::boards)
                                .executes(c -> leaderboard(c, StringArgumentType.getString(c, "board")))))
                .then(literal("nametag")
                        .executes(c -> say(c, "Over your head: §f" + Config.get().online.nametagBoard
                                + " §8(/af nametag <board|none>)"))
                        .then(argument("board", StringArgumentType.word()).suggests((c, b) -> {
                                    b.suggest("none");
                                    return boards(c, b);
                                })
                                .executes(c -> {
                                    String board = StringArgumentType.getString(c, "board").toLowerCase(java.util.Locale.ROOT);
                                    if (!board.equals("none") && !BOARDS.contains(board)) return say(c, "§cUnknown board.");
                                    Online.setNametag(board).whenComplete((ok, e) -> reply(e == null
                                            ? "Over your head: §f" + (board.equals("none") ? "nothing" : VipNames.label(board))
                                            : "§c" + Online.reason(e)));
                                    return 1;
                                })))
                .then(literal("vip")
                        .executes(c -> say(c, Online.vip() ? "You're §6VIP§7. Style it with §f/af vip style …"
                                : "VIP is given by Eldritt."))
                        .then(literal("give").requires(s -> Online.admin()).then(argument("player", StringArgumentType.word())
                                .executes(c -> vip(c, StringArgumentType.getString(c, "player"), true))))
                        .then(literal("take").requires(s -> Online.admin()).then(argument("player", StringArgumentType.word())
                                .executes(c -> vip(c, StringArgumentType.getString(c, "player"), false))))
                        .then(literal("list").requires(s -> Online.admin()).executes(c -> {
                            Online.vips().whenComplete((names, e) -> reply(e == null
                                    ? "VIPs (" + names.size() + "): §f" + String.join(", ", names)
                                    : "§c" + Online.reason(e)));
                            return 1;
                        }))
                        .then(literal("style")
                                .then(literal("rank").then(argument("text", StringArgumentType.greedyString())
                                        .executes(c -> style(c, o -> o.vipRank = StringArgumentType.getString(c, "text").strip()))))
                                .then(literal("rankcolors").then(argument("hexes", StringArgumentType.greedyString())
                                        .executes(c -> style(c, o -> o.vipRankColors = new java.util.ArrayList<>(
                                                java.util.List.of(StringArgumentType.getString(c, "hexes").trim().split("[ ,]+")))))))
                                .then(literal("rankanimation").then(argument("name", StringArgumentType.word())
                                        .suggests((c, b) -> {
                                            VipNames.ANIMATIONS.forEach(b::suggest);
                                            return b.buildFuture();
                                        })
                                        .executes(c -> style(c, o -> o.vipRankAnimation = StringArgumentType.getString(c, "name")))))
                                .then(literal("colors").then(argument("hexes", StringArgumentType.greedyString())
                                        .executes(c -> style(c, o -> o.vipColors = new java.util.ArrayList<>(
                                                java.util.List.of(StringArgumentType.getString(c, "hexes").trim().split("[ ,]+")))))))
                                .then(literal("animation").then(argument("name", StringArgumentType.word())
                                        .suggests((c, b) -> {
                                            VipNames.ANIMATIONS.forEach(b::suggest);
                                            return b.buildFuture();
                                        })
                                        .executes(c -> style(c, o -> o.vipAnimation = StringArgumentType.getString(c, "name")))))
                                .then(literal("speed").then(argument("x", com.mojang.brigadier.arguments.DoubleArgumentType.doubleArg(0.25, 4))
                                        .executes(c -> style(c, o -> o.vipSpeed = com.mojang.brigadier.arguments.DoubleArgumentType.getDouble(c, "x")))))
                                .then(literal("bold").executes(c -> style(c, o -> o.vipBold = !o.vipBold)))))
                .then(literal("coinflip")
                        .executes(c -> {
                            com.eldrit.archfein.hud.CoinFlip.preview(null, "Warden Heart");
                            return 1;
                        })
                        .then(literal("doubled").executes(c -> {
                            com.eldrit.archfein.hud.CoinFlip.preview(DropType.DOUBLED, "Warden Heart");
                            return 1;
                        }))
                        .then(literal("deleted").executes(c -> {
                            com.eldrit.archfein.hud.CoinFlip.preview(DropType.DELETED, "Warden Heart");
                            return 1;
                        })))
                .then(literal("sounds")
                        .executes(c -> {
                            var dir = com.eldrit.archfein.sound.CustomSounds.ensureFolder();
                            var found = com.eldrit.archfein.sound.CustomSounds.present();
                            say(c, "Your sounds: " + (found.isEmpty() ? "§fnone yet" : "§a" + found.stream()
                                    .map(s -> s.fileName()).collect(java.util.stream.Collectors.joining(", "))));
                            com.eldrit.archfein.util.Folders.open(dir);
                            return say(c, "Opened §f" + dir.getFileName() + "§7: add .ogg or .wav files named "
                                    + "doubled, deleted, rare_doubled, rare_deleted, dye_doubled or dye_deleted.");
                        })
                        .then(literal("test").then(argument("slot", StringArgumentType.word())
                                .suggests((c, b) -> {
                                    for (var s : com.eldrit.archfein.sound.CustomSounds.Slot.values()) b.suggest(s.fileName());
                                    return b.buildFuture();
                                })
                                .executes(c -> {
                                    String slotName = StringArgumentType.getString(c, "slot");
                                    for (var s : com.eldrit.archfein.sound.CustomSounds.Slot.values()) {
                                        if (s.fileName().equalsIgnoreCase(slotName)) {
                                            return say(c, com.eldrit.archfein.sound.CustomSounds.test(s)
                                                    ? "Playing §f" + s.fileName() + "§7."
                                                    : "§cNo " + s.fileName() + ".ogg or .wav in the sounds folder.");
                                        }
                                    }
                                    return say(c, "§cUnknown slot. Use doubled, deleted, rare_doubled, rare_deleted, "
                                            + "dye_doubled or dye_deleted.");
                                }))))
                .then(literal("revalue").executes(c -> {
                    say(c, "Re-valuing with today's SkyCofl prices…");
                    Tracker.revalue().thenAccept(n -> c.getSource().sendFeedback(
                            Component.literal(PREFIX + "Re-valued; " + n + " items priced.")));
                    return 1;
                }))
                .then(literal("medal")
                        .executes(c -> {
                            Config.Medal m = Config.get().medal;
                            return say(c, "Medal auto-clip: " + (m.enabled ? "§aon" : "§coff") + "§7, key "
                                    + (m.publicKey.isBlank() ? "§cnot set §8(/af medal key <key>)" : "§aset")
                                    + "§7, clips " + (m.everyDrop ? "every drop" : "rare drops") + ", " + m.seconds + "s.");
                        })
                        .then(literal("toggle").executes(c -> {
                            Config.get().medal.enabled = !Config.get().medal.enabled;
                            Config.save();
                            return say(c, "Medal auto-clip " + (Config.get().medal.enabled ? "§aon" : "§coff") + "§7.");
                        }))
                        .then(literal("key")
                                .then(literal("clear").executes(c -> {
                                    Config.get().medal.publicKey = "";
                                    Config.save();
                                    return say(c, "Medal key removed.");
                                }))
                                .then(argument("key", StringArgumentType.greedyString()).executes(c -> {
                                    Config.get().medal.publicKey = StringArgumentType.getString(c, "key").strip();
                                    Config.save();
                                    return say(c, "Medal key saved (only on this PC). Try §f/af medal test§7.");
                                })))
                        .then(literal("test")
                                .executes(c -> {
                                    Medal.test(DropType.DOUBLED);
                                    return say(c, "Asking Medal for a test clip…");
                                })
                                .then(literal("doubled").executes(c -> {
                                    Medal.test(DropType.DOUBLED);
                                    return 1;
                                }))
                                .then(literal("deleted").executes(c -> {
                                    Medal.test(DropType.DELETED);
                                    return 1;
                                }))))
                .then(literal("minprice")
                        .executes(c -> say(c, "Minimum drop value: §f" + (Config.get().minPrice <= 0 ? "off (every drop counts)"
                                : Fmt.coins(Config.get().minPrice) + " coins")))
                        .then(argument("coins", StringArgumentType.greedyString()).executes(c -> {
                            String text = StringArgumentType.getString(c, "coins").strip();
                            long value = text.equalsIgnoreCase("off") ? 0 : Fmt.parseCoins(text);
                            if (value < 0) return say(c, "§c\"" + text + "\" isn't a coin amount. Try 500k, 2.5m or off.");
                            Config.get().minPrice = value;
                            Config.save();
                            return say(c, value == 0 ? "Every drop is tracked again."
                                    : "Drops worth under §f" + Fmt.coins(value) + "§7 coins won't be tracked.");
                        })))
                .then(literal("flipmin")
                        .executes(c -> say(c, "Coin flip minimum: §f" + (Config.get().flipMinPrice <= 0 ? "off (every drop flips)"
                                : Fmt.coins(Config.get().flipMinPrice) + " coins")))
                        .then(argument("coins", StringArgumentType.greedyString()).executes(c -> {
                            String text = StringArgumentType.getString(c, "coins").strip();
                            long value = text.equalsIgnoreCase("off") ? 0 : Fmt.parseCoins(text);
                            if (value < 0) return say(c, "§c\"" + text + "\" isn't a coin amount. Try 500k, 2.5m or off.");
                            Config.get().flipMinPrice = value;
                            Config.save();
                            return say(c, value == 0 ? "Every drop gets a coin flip again."
                                    : "Drops worth under §f" + Fmt.coins(value) + "§7 coins are tracked without a coin flip.");
                        })))
                .then(literal("apikey")
                        .executes(c -> say(c, "SkyCofl API key: " + (Config.get().skycoflApiKey.isBlank()
                                ? "§fnot set §8(optional; prices work without one)" : "§aset")))
                        .then(literal("clear").executes(c -> {
                            Config.get().skycoflApiKey = "";
                            Config.save();
                            return say(c, "SkyCofl API key removed.");
                        }))
                        .then(argument("key", StringArgumentType.greedyString()).executes(c -> {
                            Config.get().skycoflApiKey = StringArgumentType.getString(c, "key").strip();
                            Config.save();
                            PriceService.clearPrices();
                            return say(c, "SkyCofl API key saved to config/archfein/settings.json (only on this PC).");
                        })))
                .then(literal("prices").executes(c -> say(c, "SkyCofl: " + PriceService.status()))
                        .then(literal("refresh").executes(c -> {
                            PriceService.clearPrices();
                            PriceService.loadNames(true);
                            return say(c, "Downloading SkyCofl's item list again…");
                        })))
                .then(literal("reset")
                        .then(literal("session").executes(c -> {
                            Tracker.resetSession();
                            return say(c, "Started a new session.");
                        }))
                        .then(literal("all").executes(c -> {
                            if (System.currentTimeMillis() < confirmResetUntil) {
                                confirmResetUntil = 0;
                                Tracker.resetAll();
                                return say(c, "§cEverything for this account was reset.");
                            }
                            confirmResetUntil = System.currentTimeMillis() + 10_000;
                            return say(c, "§cThis wipes all-time totals, achievements and Hall of Fame. "
                                    + "Run it again within 10 seconds to confirm.");
                        })))
                .then(literal("test")
                        .then(argument("line", StringArgumentType.greedyString()).executes(c ->
                                say(c, Tracker.explain(StringArgumentType.getString(c, "line"))))));
        dispatcher.register(root);
    }

    private static int open(ArchScreen.Page page) {
        Archfein.open(page);
        return 1;
    }

    private static int stats(CommandContext<FabricClientCommandSource> c) {
        Ledger session = Tracker.session();
        Ledger total = Tracker.data().total;
        say(c, "§fSession §8(" + Fmt.duration(HelmetWatch.sessionMillis()) + ")§7: §6▲"
                + session.doubled() + " §a+" + Fmt.coins(session.gained()) + "  §c▼" + session.deleted() + " -"
                + Fmt.coins(session.lost()) + "  §7net " + colour(session.net()) + Fmt.signedCoins(session.net()));
        return say(c, "§fAll time§7: §6▲" + total.doubled() + " §a+" + Fmt.coins(total.gained()) + "  §c▼"
                + total.deleted() + " -" + Fmt.coins(total.lost()) + "  §7net " + colour(total.net())
                + Fmt.signedCoins(total.net()) + " §8(luck " + Fmt.percent(total.luck()) + ")");
    }

    private static String colour(double net) {
        return net > 0 ? "§a" : net < 0 ? "§c" : "§f";
    }

    static final java.util.List<String> BOARDS = java.util.List.of("net", "gained", "lost", "doubled", "deleted",
            "rolls", "best_double", "best_delete", "dyes");

    private static java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> boards(
            CommandContext<FabricClientCommandSource> c, com.mojang.brigadier.suggestion.SuggestionsBuilder b) {
        BOARDS.forEach(b::suggest);
        return b.buildFuture();
    }

    private static int leaderboard(CommandContext<FabricClientCommandSource> c, String board) {
        if (!BOARDS.contains(board)) return say(c, "§cUnknown board. Try: " + String.join(", ", BOARDS));
        Online.leaderboard(board).whenComplete((rows, e) -> {
            if (e != null) {
                reply("§c" + Online.reason(e));
                return;
            }
            reply("§6Top " + VipNames.label(board) + "§7:");
            for (int i = 0; i < Math.min(10, rows.size()); i++) {
                Online.Row r = rows.get(i);
                net.minecraft.client.Minecraft.getInstance().execute(() -> {
                    var player = net.minecraft.client.Minecraft.getInstance().player;
                    if (player != null) player.sendSystemMessage(Component.literal("§8 " + r.rank() + ". §f" + r.name() + " ")
                            .append(VipNames.boardLine(board, r.rank(), r.value())));
                });
            }
            if (rows.isEmpty()) reply("§7Nobody yet.");
        });
        return 1;
    }

    private static int vip(CommandContext<FabricClientCommandSource> c, String player, boolean give) {
        Online.setVip(player, give).whenComplete((name, e) -> reply(e == null
                ? (give ? "§6VIP given to §f" : "§7VIP taken from §f") + name
                : "§c" + Online.reason(e)));
        return 1;
    }

    private static int style(CommandContext<FabricClientCommandSource> c, java.util.function.Consumer<Config.Online> change) {
        change.accept(Config.get().online);
        Config.save();
        if (!Online.vip()) return say(c, "§cVIP only. §7(VIP is given by Eldritt.)");
        Online.sendVipStyle().whenComplete((ok, e) -> reply(e == null ? "§aName style saved§7: everyone with Archfein sees it within a minute."
                : "§c" + Online.reason(e)));
        return 1;
    }

    /** A chat line from a background thread. */
    private static void reply(String text) {
        net.minecraft.client.Minecraft.getInstance().execute(() -> {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            if (player != null) player.sendSystemMessage(Component.literal(PREFIX + text));
        });
    }

    private static int say(CommandContext<FabricClientCommandSource> c, String text) {
        c.getSource().sendFeedback(Component.literal(PREFIX + text));
        return 1;
    }
}
