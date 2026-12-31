// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.world;

import com.mojang.brigadier.CommandDispatcher;
import dev.techperf.TechPerfConfig;
import dev.techperf.dim.DimThreads;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** /techperf [help|mspt|dimThreads [on|off]]: registered directly, so TechPerf needs no Fabric API. dimThreads needs op. */
@Mixin(Commands.class)
public abstract class CommandsMixin {
    // 26.4: Commands no longer keeps the dispatcher; vanilla commands are registered by this static method.
    @Inject(method = "registerVanillaCommands", at = @At("TAIL"))
    private static void techperf$register(CommandDispatcher<CommandSourceStack> dispatcher, Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {
        dispatcher.register(Commands.literal("techperf")
                .executes(c -> techperf$help(c.getSource()))
                .then(Commands.literal("help").executes(c -> techperf$help(c.getSource())))
                .then(Commands.literal("mspt").executes(c -> techperf$mspt(c.getSource())))
                .then(Commands.literal("report")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .executes(c -> techperf$report(c.getSource())))
                .then(Commands.literal("lag")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .executes(c -> techperf$lag(c.getSource(), 10))
                        .then(Commands.argument("seconds", net.minecraft.commands.arguments.IntegerArgument.integer(1, 120))
                                .executes(c -> techperf$lag(c.getSource(), net.minecraft.commands.arguments.IntegerArgument.getInteger(c, "seconds")))))
                .then(Commands.literal("commandBlocks")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .executes(c -> techperf$commandBlocks(c.getSource())))
                .then(Commands.literal("relaxedOwners")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("on").executes(c -> techperf$relaxedOwners(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> techperf$relaxedOwners(c.getSource(), false))))
                .then(Commands.literal("relaxedIds")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("on").executes(c -> techperf$relaxed(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> techperf$relaxed(c.getSource(), false))))
                .then(Commands.literal("dimThreads")
                        .requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .executes(c -> techperf$status(c.getSource()))
                        .then(Commands.literal("on").executes(c -> techperf$set(c.getSource(), true)))
                        .then(Commands.literal("fast").executes(c -> techperf$fast(c.getSource())))
                        .then(Commands.literal("exact").executes(c -> techperf$exact(c.getSource())))
                        .then(Commands.literal("off").executes(c -> techperf$set(c.getSource(), false)))));
    }

    @Unique
    private static final String[] techperf$HELP = {
            "TechPerf " + net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("techperf").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("") + ": vanilla-exact server speedups.",
            "/techperf help - this list",
            "/techperf mspt - server MSPT, and each dimension's own tick time (avg / max over 5 s), entities and loaded chunks",
            "/techperf report - write everything that pauses or turns off TechPerf to techperf-report.txt in the server folder, to send for review (op)",
            "/techperf lag [seconds] - time every entity, block entity and block tick for 10 s (or the seconds given) and list the slowest types and chunks; written to techperf-lag.txt (op)",
            "/techperf commandBlocks - where the loaded command blocks are, per dimension; click one to teleport there (op)",
            "/techperf dimThreads - whether dimensions tick on their own cores, and why any tick ran in order (op)",
            "/techperf dimThreads on|off - turn dimension threads on or off, keeping fast/exact mode; saved to config/techperf.properties (op)",
            "/techperf dimThreads exact - dimension threads on in exact (vanilla) mode (op)",
            "Startup flags (add after java): -Dtechperf.dimThreads=true|false, -Dtechperf.verify=true (self-check, slow; for testing)",
            "/techperf relaxedIds on|off - let the nether and end create entities without waiting for the overworld. Entity id numbers then differ from vanilla, which can shift some mob AI updates by a tick; redstone and items are unaffected (op)",
            "/techperf dimThreads fast - dimension threads that never pause for pets, projectiles or cross-dimension lookups, with relaxed ids and owners; not exactly vanilla (op)",
            "/techperf relaxedOwners on|off - stop pausing for pets, horses and projectiles whose owner is a player in another dimension. They may see the owner's health or attacker up to a tick early (op)",
            "-Dtechperf.dimThreadsAllow=modid1,modid2 - let dimension threads run with mods TechPerf has not reviewed (at your own risk)",
            "-Dtechperf.dimThreadsKeepOnError=true - keep dimension threads on after a safety error instead of turning them off (not guaranteed vanilla)",
    };

    @Unique
    private static int techperf$help(CommandSourceStack src) {
        for (String line : techperf$HELP) src.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    @Unique
    private static int techperf$lag(CommandSourceStack src, int seconds) {
        if (dev.techperf.stats.LagFinder.on()) { src.sendFailure(Component.literal("A lag measurement is already running.")); return 0; }
        dev.techperf.stats.LagFinder.start(src.getServer(), seconds, src);
        src.sendSuccess(() -> Component.literal("Measuring every entity, block entity and block tick for " + seconds + " seconds..."), false);
        return 1;
    }

    @Unique
    private static int techperf$mspt(CommandSourceStack src) {
        for (String line : dev.techperf.stats.LevelTimes.lines(src.getServer())) src.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    @Unique
    private static int techperf$report(CommandSourceStack src) {
        net.minecraft.server.MinecraftServer server = src.getServer();
        java.util.List<String> r = new java.util.ArrayList<>();
        var fl = net.fabricmc.loader.api.FabricLoader.getInstance();
        r.add("TechPerf report, " + java.time.ZonedDateTime.now().withNano(0));
        r.add("TechPerf " + fl.getModContainer("techperf").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?")
                + ", Minecraft " + server.getServerVersion() + ", Java " + System.getProperty("java.version")
                + ", " + Runtime.getRuntime().availableProcessors() + " CPU threads, max memory " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
        r.add("Server ticks since start: " + server.getTickCount());
        r.add("");
        r.add("== Startup flags");
        System.getProperties().forEach((k, v) -> { if (String.valueOf(k).startsWith("techperf.")) r.add("  -D" + k + "=" + v); });
        r.add("");
        r.add("== Tick times");
        r.addAll(dev.techperf.stats.LevelTimes.lines(server));
        r.add("");
        r.add("== What is in each dimension (counted now)");
        r.addAll(dev.techperf.stats.LagFinder.census(server));
        r.add("");
        r.add("== Last /techperf lag measurement");
        if (dev.techperf.stats.LagFinder.lastResult.isEmpty()) r.add("  none yet: run /techperf lag, wait 10 seconds, then /techperf report");
        else r.addAll(dev.techperf.stats.LagFinder.lastResult);
        r.add("");
        r.add("== Dimension threads");
        r.addAll(DimThreads.statusLines());
        r.add("Mods blocking dimension threads: " + (DimThreads.unknownModsText().isEmpty() ? "none" : DimThreads.unknownModsText()));
        r.add("Carpet/TIS feature pausing right now: " + DimThreads.carpetNow());
        r.add("Safety errors ignored (-Dtechperf.dimThreadsKeepOnError" + (DimThreads.KEEP_ON_ERROR ? " is set" : " is not set") + "): " + (DimThreads.KEPT_ERRORS.isEmpty() ? "none" : DimThreads.KEPT_ERRORS));
        r.add("Raw: " + DimThreads.stats().split("\n")[0]);
        r.add("Where dimensions stopped running alongside (reason <- code path: count):");
        DimThreads.CALLERS.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue().get(), a.getValue().get())).limit(25)
                .forEach(e -> r.add("  " + e.getValue().get() + "  " + e.getKey()));
        r.add("All pause reasons since start (one count per waiting dimension per tick):");
        DimThreads.refuseCounts().forEach((k, v) -> r.add("  " + k + ": " + v));
        r.add("What caused entity-related pauses (entity type, dimension, area rounded to 8 blocks: count):");
        DimThreads.EXAMPLES.forEach((why, m) -> {
            r.add("  " + why + ":");
            m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(15).forEach(e -> r.add("    " + e.getKey() + ": " + e.getValue()));
        });
        r.add("");
        r.add("== Command blocks (loaded ones)");
        int before = r.size();
        for (net.minecraft.server.level.ServerLevel l : server.getAllLevels()) {
            var list = ((DimThreads.LevelHooks) l).techperf$commandBlockList();
            if (list.isEmpty()) continue;
            r.add("  " + l.dimension().identifier() + ": " + list.size());
            list.stream().limit(40).forEach(be -> {
                var p = be.getBlockPos();
                String cmd = be instanceof net.minecraft.world.level.block.entity.CommandBlockEntity cb ? cb.getCommandBlock().getCommand() : "";
                r.add("    " + p.getX() + " " + p.getY() + " " + p.getZ() + "  " + cmd);
            });
        }
        if (r.size() == before) r.add("  none loaded");
        r.add("");
        r.add("== TNT parallel rays");
        r.add("  " + (dev.techperf.tnt.ExplosionRays.SAFE_MIXINS ? "on" : "off") + (dev.techperf.tnt.ExplosionRays.UNKNOWN_MIXINS.isEmpty() ? "" : ", turned off by: " + dev.techperf.tnt.ExplosionRays.UNKNOWN_MIXINS));
        r.add("== Dropped items lying still");
        r.add("  " + (dev.techperf.collide.RestItem.ON ? "on" : "off") + ", item ticks shortened since the start: " + dev.techperf.collide.RestItem.quiet);
        r.add("  sleeping items: " + dev.techperf.collide.ItemSleep.state());
        r.add("");
        r.add("== Redstone dust and hoppers");
        r.add("  dust power remembered: " + dev.techperf.redstone.WireMemo.hits + " of " + (dev.techperf.redstone.WireMemo.hits + dev.techperf.redstone.WireMemo.misses) + ", item lookups near hoppers and merging items: " + dev.techperf.push.SectionScan.itemLookups);
        r.add("");
        r.add("== TNT visibility from the block map");
        r.add("  " + (dev.techperf.tnt.OpenView.ENABLED && dev.techperf.tnt.ExplosionRays.VIEW_SAFE ? "on" : "off") + ", since the start: open air " + dev.techperf.tnt.OpenView.open + ", rays over the map " + dev.techperf.tnt.OpenView.walked + ", normal calculation " + dev.techperf.tnt.OpenView.vanilla);
        r.add("");
        r.add("== Left alone because another mod changes that part of the game");
        r.add("  " + (dev.techperf.compat.ModCompat.describe().isEmpty() ? "nothing" : dev.techperf.compat.ModCompat.describe()));
        r.add("");
        r.add("== Mods");
        fl.getAllMods().stream().filter(m -> m.getContainingMod().isEmpty()).map(m -> m.getMetadata().getId() + " " + m.getMetadata().getVersion().getFriendlyString())
                .sorted().forEach(x -> r.add("  " + x));
        java.nio.file.Path out = server.getServerDirectory().resolve("techperf-report.txt");
        try {
            java.nio.file.Files.write(out, r);
            src.sendSuccess(() -> Component.literal("Wrote " + out.toAbsolutePath().normalize() + " (" + r.size() + " lines). Send that file for review."), false);
        } catch (java.io.IOException e) {
            src.sendFailure(Component.literal("Could not write techperf-report.txt: " + e.getMessage()));
            return 0;
        }
        return 1;
    }

    @Unique
    private static int techperf$commandBlocks(CommandSourceStack src) {
        int total = 0;
        for (net.minecraft.server.level.ServerLevel l : src.getServer().getAllLevels()) {
            java.util.List<net.minecraft.world.level.block.entity.BlockEntity> list = ((DimThreads.LevelHooks) l).techperf$commandBlockList();
            java.util.List<net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock> carts = new java.util.ArrayList<>();
            for (net.minecraft.world.entity.Entity e : l.getAllEntities()) if (e instanceof net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock m) carts.add(m);
            if (list.isEmpty() && carts.isEmpty()) continue;
            String dim = l.dimension().identifier().toString();
            src.sendSuccess(() -> Component.literal(dim + ": " + list.size() + " command blocks, " + carts.size() + " command block minecarts"), false);
            list.sort(java.util.Comparator.comparing(b -> b.getBlockPos()));
            int shown = 0;
            for (net.minecraft.world.level.block.entity.BlockEntity be : list) {
                if (shown++ >= 30) { int more = list.size() - 30; src.sendSuccess(() -> Component.literal("  ... and " + more + " more"), false); break; }
                net.minecraft.core.BlockPos p = be.getBlockPos();
                String kind = be.getBlockState().getBlock().getDescriptionId().replace("block.minecraft.", "").replace("_command_block", "").replace("command_block", "impulse");
                String cmd = be instanceof net.minecraft.world.level.block.entity.CommandBlockEntity cb ? cb.getCommandBlock().getCommand() : "";
                boolean auto = be instanceof net.minecraft.world.level.block.entity.CommandBlockEntity cb2 && cb2.isAutomatic();
                if (cmd.length() > 60) cmd = cmd.substring(0, 57) + "...";
                String tp = "/execute in " + dim + " run tp @s " + p.getX() + " " + (p.getY() + 1) + " " + p.getZ();
                String line = "  " + p.getX() + " " + p.getY() + " " + p.getZ() + "  " + kind + (auto ? ", always active" : "") + "  " + cmd;
                src.sendSuccess(() -> Component.literal(line).withStyle(st -> st.withClickEvent(new net.minecraft.network.chat.ClickEvent.SuggestCommand(tp))
                        .withHoverEvent(new net.minecraft.network.chat.HoverEvent.ShowText(Component.literal("Click to put a teleport command in your chat")))), false);
            }
            for (var m : carts) {
                String line = "  minecart at " + m.blockPosition().getX() + " " + m.blockPosition().getY() + " " + m.blockPosition().getZ();
                src.sendSuccess(() -> Component.literal(line), false);
            }
            total += list.size() + carts.size();
        }
        if (total == 0) src.sendSuccess(() -> Component.literal("No command blocks are loaded."), false);
        else src.sendSuccess(() -> Component.literal("Command blocks in the overworld make the nether and end start after the overworld's command blocks run each tick; command blocks in the nether pause the end."), false);
        return total;
    }

    @Unique
    private static int techperf$status(CommandSourceStack src) {
        for (String line : DimThreads.statusLines()) src.sendSuccess(() -> Component.literal(line), false);
        return DimThreads.on ? 1 : 0;
    }

    @Unique
    private static int techperf$relaxedOwners(CommandSourceStack src, boolean value) {
        DimThreads.relaxedOwners = value;
        boolean saved = TechPerfConfig.save("relaxedOwners", value);
        src.sendSuccess(() -> Component.literal("Relaxed owners " + (value ? "on" : "off") + ", from the next tick."
                + (saved ? " Saved to config/techperf.properties." : " Could not save the setting; see the server log.")
                + (value ? " A pet whose owner is in another dimension may see the owner's health or attacker up to one tick early." : "")), true);
        return 1;
    }

    @Unique
    private static int techperf$relaxed(CommandSourceStack src, boolean value) {
        DimThreads.relaxedIds = value;
        boolean saved = TechPerfConfig.save("relaxedIds", value);
        src.sendSuccess(() -> Component.literal("Relaxed entity ids " + (value ? "on" : "off") + ", from the next tick."
                + (saved ? " Saved to config/techperf.properties." : " Could not save the setting; see the server log.")
                + (value ? " Entity id numbers now differ from vanilla, which can shift some mob AI updates by a tick." : "")), true);
        return 1;
    }

    @Unique
    private static int techperf$fast(CommandSourceStack src) {
        if (DimThreads.BLOCKED_BY != null) { src.sendFailure(Component.literal("Dimension threads are not available in " + DimThreads.BLOCKED_BY + ".")); return 0; }
        boolean cleared = DimThreads.reEnable();
        DimThreads.on = true; DimThreads.fast = true; DimThreads.relaxedIds = true; DimThreads.relaxedOwners = true;
        boolean saved = TechPerfConfig.saveDimThreads(true) & TechPerfConfig.save("fast", true) & TechPerfConfig.save("relaxedIds", true) & TechPerfConfig.save("relaxedOwners", true);
        src.sendSuccess(() -> Component.literal("Dimension threads on in fast mode, from the next tick: no pausing for pets, projectiles or other cross-dimension lookups, and errors are logged instead of turning threads off. Not exactly vanilla. Portals, pearls, command blocks and Carpet's global features still pause. /techperf dimThreads exact goes back to exact mode; on/off keep the mode."
                + (saved ? " Saved to config/techperf.properties." : " Could not save the setting; see the server log.") + (cleared ? " It had turned itself off after a safety error; that is cleared now." : "")), true);
        return 1;
    }

    @Unique
    private static int techperf$exact(CommandSourceStack src) {
        if (DimThreads.BLOCKED_BY != null) { src.sendFailure(Component.literal("Dimension threads are not available in " + DimThreads.BLOCKED_BY + ".")); return 0; }
        boolean cleared = DimThreads.reEnable();
        DimThreads.on = true; DimThreads.fast = false; DimThreads.relaxedIds = false; DimThreads.relaxedOwners = false;
        boolean saved = TechPerfConfig.saveDimThreads(true) & TechPerfConfig.save("fast", false) & TechPerfConfig.save("relaxedIds", false) & TechPerfConfig.save("relaxedOwners", false);
        src.sendSuccess(() -> Component.literal("Dimension threads on in exact mode, from the next tick: same results as vanilla, pauses whenever a dimension needs another one."
                + (saved ? " Saved to config/techperf.properties." : " Could not save the setting; see the server log.") + (cleared ? " It had turned itself off after a safety error; that is cleared now." : "")), true);
        return 1;
    }

    @Unique
    private static int techperf$set(CommandSourceStack src, boolean value) {
        if (value && DimThreads.BLOCKED_BY != null) { src.sendFailure(Component.literal("Dimension threads are not available in " + DimThreads.BLOCKED_BY + ".")); return 0; }
        boolean cleared = value && DimThreads.reEnable();
        DimThreads.on = value;
        boolean saved = TechPerfConfig.saveDimThreads(value);
        String msg = "Dimension threads " + (value ? "on" : "off") + (value ? (DimThreads.fast ? " (fast mode)" : " (exact mode)") : "") + ", from the next tick."
                + (saved ? " Saved to config/techperf.properties." : " Could not save the setting; see the server log.")
                + (TechPerfConfig.dimThreadsForcedByFlag() ? " Note: the -Dtechperf.dimThreads startup flag still decides the setting at the next start." : "") + (cleared ? " It had turned itself off after a safety error; that is cleared now." : "");
        src.sendSuccess(() -> Component.literal(msg), true);
        if (value) for (String line : DimThreads.statusLines()) if (!line.startsWith("Dimension threads:") && !line.startsWith("Ticks split")) src.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }
}
