package com.eldrit.archfiender;

import com.eldrit.archfiender.config.Config;
import com.eldrit.archfiender.core.DropType;
import com.eldrit.archfiender.core.Fmt;
import com.eldrit.archfiender.data.Ledger;
import com.eldrit.archfiender.gui.ArchScreen;
import com.eldrit.archfiender.hud.HudEditScreen;
import com.eldrit.archfiender.medal.Medal;
import com.eldrit.archfiender.price.PriceService;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

/** /archfiender (and /af): open the menu, move the HUD, reset, re-value, test a chat line. */
final class Commands {
    private static final String PREFIX = "§4§l⚔ §cArchfiender §8» §7";
    private static long confirmResetUntil;

    private Commands() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
            add(dispatcher, "archfiender");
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
                    Archfiender.openLater(() -> new HudEditScreen(null));
                    return 1;
                }))
                .then(literal("toggle").executes(c -> {
                    Config.get().hud.enabled = !Config.get().hud.enabled;
                    Config.save();
                    return say(c, "HUD " + (Config.get().hud.enabled ? "§ashown" : "§chidden") + "§7.");
                }))
                .then(literal("stats").executes(Commands::stats))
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
                            return say(c, "SkyCofl API key saved to config/archfiender/settings.json (only on this PC).");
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
        Archfiender.open(page);
        return 1;
    }

    private static int stats(CommandContext<FabricClientCommandSource> c) {
        Ledger session = Tracker.session();
        Ledger total = Tracker.data().total;
        say(c, "§fSession §8(" + Fmt.duration(System.currentTimeMillis() - session.startedAt) + ")§7: §6▲"
                + session.doubled() + " §a+" + Fmt.coins(session.gained()) + "  §c▼" + session.deleted() + " -"
                + Fmt.coins(session.lost()) + "  §7net " + colour(session.net()) + Fmt.signedCoins(session.net()));
        return say(c, "§fAll time§7: §6▲" + total.doubled() + " §a+" + Fmt.coins(total.gained()) + "  §c▼"
                + total.deleted() + " -" + Fmt.coins(total.lost()) + "  §7net " + colour(total.net())
                + Fmt.signedCoins(total.net()) + " §8(luck " + Fmt.percent(total.luck()) + ")");
    }

    private static String colour(double net) {
        return net > 0 ? "§a" : net < 0 ? "§c" : "§f";
    }

    private static int say(CommandContext<FabricClientCommandSource> c, String text) {
        c.getSource().sendFeedback(Component.literal(PREFIX + text));
        return 1;
    }
}
