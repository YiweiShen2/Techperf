// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import java.util.Set;

/**
 * Libraries read by hand and found safe with dimension threads although StateScan can't tell: their shared state is set
 * up at start-up (or changed by a command, a reload or a config screen) and only read while dimensions tick.
 */
public final class Reviewed {
    private Reviewed() {}

    /** Mod ids. A library packed inside one of these is part of it. */
    public static final Set<String> LIBRARIES = Set.of(
            // Config files: values are read in a tick and written by a file reload, a command or a config screen.
            "forgeconfigapiport", "com_electronwill_night-config_core", "com_electronwill_night-config_toml", "org_yaml_snakeyaml", "blue_endless_jankson",
            "cloth-config", "prickle", "midnightlib", "yet_another_config_lib_v3", "resourcefulconfig", "txnilib",
            // Registration and events: tables filled at start-up; what they keep during a call is per thread, per entity or per level.
            "architectury", "kuma_api", "jamlib", "placeholder-api", "modmenu",
            // Components are made with the entity, and creating an entity already waits for the earlier dimensions.
            "cardinal-components", "cardinal-components-base", "cardinal-components-entity", "cardinal-components-item", "cardinal-components-block",
            "cardinal-components-chunk", "cardinal-components-level", "cardinal-components-world", "cardinal-components-scoreboard",
            // These only decide which mixins are used, while Mixin holds its own lock.
            "conditional-mixin", "com_moulberry_mixinconstraints",
            // Balm: its container lookups share a "running" flag, made per thread by BalmLookupMixin.
            "balm",
            // Puzzles Lib: keeps the experience of a block a player is breaking on the block itself; see TURNS.
            "puzzleslib");

    /** Classes of these mods whose methods all wait for the dimension's turn: the only part that keeps something shared. */
    public static final java.util.Map<String, Set<String>> TURNS = java.util.Map.of(
            // Puzzles Lib notes on the block a player breaks that its experience is to be collected, and reads that for every block that drops experience.
            "puzzleslib", Set.of("fuzs/puzzleslib/fabric/mixin/BlockFabricMixin"));

    /**
     * Collective's shared tables that change while dimensions tick (its class name after collective_common_fabric/, then
     * the field). Collective and every mod built on it wait for the dimension's turn right before they use one. Its other
     * static fields are settings and lists filled at start-up.
     */
    public static final Set<String> COLLECTIVE_FIELDS = Set.of(
            "data/GlobalCaches.cachedBlockEntities", "data/GlobalCaches.cachedPlayerHeadsMap", "data/GlobalCaches.cachedGameProfileMap",
            "data/GlobalCaches.cachedPlayerNamesMap", "data/GlobalCaches.cachedPlayerUUIDsMap", "data/GlobalCaches.unlockableRecipesByIngredient",
            "data/GlobalCaches.unlockableRecipesSource", "data/GlobalVariables.random", "data/GlobalVariables.entityDropStacks",
            "data/GlobalVariables.entityPlayerKillDropStacks", "data/GlobalVariables.entitydrops",
            "features/PlayerPlacedBlocksFeature.loadedRegions", "features/PlayerPlacedBlocksFeature.brokenBlockPositions",
            "functions/BlockPosFunctions.blockSearchSteps", "functions/BlockPosFunctions.materialSearchSteps", "functions/BlockPosFunctions.tagSearchSteps",
            "fakeplayer/FakePlayerFactory.fakePlayers");

    /** Whole mods read by hand: what they keep is per dimension, per entity, or a setting that only commands, reloads and start-up change. */
    public static final Set<String> MODS = Set.of(
            // One wire handler per level. Commands switch it on and off.
            "alternate-current",
            // AppleSkin's two per-player maps are made safe by AppleSkinSyncMixin.
            "appleskin",
            // Pre-generates chunks between ticks; in a tick it only sets a "clean up later" flag.
            "chunky",
            // Answers requests from players between ticks.
            "jade",
            // World generation, which already runs on many threads.
            "terralith", "apollib", "sparsestructures", "structure_layout_optimizer",
            // Settings or tables read in a tick.
            "letmedespawn", "dungeonconfig", "com_frikinjay_velocity-prime", "kleeslabs", "axesareweapons", "getittogetherdrops", "maxhealthfix", "entity-view-distance",
            // Start-up, chat, files or parsing only.
            "configureddefaults", "quick-pack", "nochatreports", "crashexploitfixer");

    /** Types of these libraries that a mod may keep in a static field: config values and registration handles. */
    public static final Set<String> TYPES = Set.of("fuzs/puzzleslib/common/api/config/", "fuzs/puzzleslib/common/api/init/", "fuzs/puzzleslib/common/api/attachment/", "fuzs/multiloaderdataextensions/common/api/v2/DataMapToken",
            "net/neoforged/neoforge/common/ModConfigSpec", "net/blay09/mods/balm/platform/event/", "me/shedaniel/autoconfig/ConfigHolder", "net/darkhax/pricklemc/common/api/config/ConfigManager",
            "org/ladysnake/cca/api/v3/component/ComponentKey", "io/github/jamalam360/jamlib/api/config/ConfigManager", "com/teamresourceful/resourcefulconfig/api/loader/Configurator",
            "dev/architectury/registry/registries/", "dev/architectury/event/Event", "net/fabricmc/fabric/api/lookup/v1/", "net/fabricmc/fabric/api/resource/conditions/v1/ResourceConditionType");
}
