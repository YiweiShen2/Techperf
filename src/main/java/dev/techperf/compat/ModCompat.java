// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Makes TechPerf step aside where another mod changes the game.
 *
 * Every shortcut gives vanilla's answer without running (all of) vanilla's code. When another mod adds its own code to a
 * method a shortcut skips, that code would not run, or the remembered answer would be wrong. So before the game starts,
 * the mixins of all installed mods are read from their files, and each shortcut that stands in for a method one of them
 * changes is turned off, through the same -Dtechperf.no... setting a user could give. All other shortcuts stay on.
 *
 * To overrule it for one shortcut, set it yourself: -Dtechperf.noRestSkip=false. To turn the check off:
 * -Dtechperf.noModCheck=true.
 */
public final class ModCompat {
    private ModCompat() {}
    private static final Logger LOG = LoggerFactory.getLogger("techperf");

    private static final String PUSH = "LivingEntity#pushEntities,doPush,push,isPushable;Entity#push,isPushable,getTeam;AbstractCubeMob#push;"
            + "EntitySelector#pushableBy;Level#getPushableEntities;PlayerTeam#getCollisionRule";
    private static final String SHAPES = "BlockStateBase#getCollisionShape,hasLargeCollisionShape,isCollisionShapeFullBlock;BlockBehaviour#getCollisionShape;"
            + "Block#getCollisionShape;EntityCollisionContext#*;CollisionContext#of,empty";
    private static final String COLLIDE = SHAPES + ";Entity#collide,collideBoundingBox,collideWithShapes,collectCollidersIgnoringWorldBorder,collectAllColliders,"
            + "canCollideWith,canBeCollidedWith,collectCandidateStepUpHeights;LivingEntity#canCollideWith,canBeCollidedWith;"
            + "CollisionGetter#getBlockCollisions,getBlockCollisionsFromContext,getCollisions,noCollision,noBlockCollision,noEntityCollision,noBorderCollision,borderCollision;BlockCollisions#*;"
            + "EntityGetter#getEntityCollisions;Level#getEntityCollisions,getBlockCollisions;ServerLevel#getEntityCollisions,getBlockCollisions;WorldBorder#getCollisionShape,isInsideCloseToBorder";
    private static final String INSIDE = "Entity#applyEffectsFromBlocks,checkInsideBlocks,onInsideBlock,isAffectedByBlocks;BlockStateBase#entityInside,getEntityInsideCollisionShape;"
            + "BlockBehaviour#entityInside,getEntityInsideCollisionShape;Block#entityInside;StepBasedCollector#*;FluidState#entityInside";
    /** What the movement step of any entity runs. */
    private static final String STEP_ANY = COLLIDE + ";Entity#move,moveRelative,maybeBackOffFromEdge,limitPistonMovement,checkFallDamage,getBlockSpeedFactor,"
            + "getBlockPosBelowThatAffectsMyMovement,getOnPos,getOnPosLegacy,setOnGroundWithMovement,checkSupportingBlock,applyMovementEmissionAndPlaySound,"
            + "getGravity,getDefaultGravity,isNoGravity,getBlockJumpFactor,restituteMovementAfterCollisions,isSuppressingBounce,getEntityBounciness,maxUpStep,"
            + "recordMovement,canSimulateMovement,isStateClimbable,vibrationAndSoundEffectsFromBlock,updateFallDistanceAndCheckFallDamage,getAirDrag,getBlockBounciness,addMovementThisTick;"
            + "Block#getFriction,getSpeedFactor,stepOn,fallOn";
    /** The same for a mob. */
    private static final String STEP = STEP_ANY + ";LivingEntity#travelInAir,handleRelativeFrictionAndCalculateMovement,handleOnClimbable,getEffectiveGravity,"
            + "getFrictionInfluencedSpeed,getFlyingSpeed,maxUpStep,getBlockSpeedFactor,onClimbable,getGravity,checkFallDamage,shouldDiscardFriction,move,"
            + "omnidirectionalAirMover;Mob#travelInAir,maxUpStep,move;ArmorStand#travel";
    private static final String PATHS = "WalkNodeEvaluator#getPathType,getPathTypeOfMob,getPathTypeWithinMobBB,getPathTypeStatic,getPathTypeFromState,checkNeighbourBlocks,"
            + "getFloorLevel,getCachedPathType,getMobJumpHeight,isAmphibious;PathTypeCache#*;PathfindingContext#*;BlockStateBase#isPathfindable;BlockBehaviour#isPathfindable";
    private static final String EXPLODE = "ServerExplosion#calculateExplodedPositions;ExplosionDamageCalculator#*;EntityBasedExplosionDamageCalculator#*;"
            + "SimpleExplosionDamageCalculator#*;Block#getExplosionResistance;FluidState#getExplosionResistance";
    private static final String SPAWN_LIST = "NaturalSpawner#mobsAt,getRandomSpawnMobAt,canSpawnMobAt,isInNetherFortressBounds;ChunkGenerator#getMobsAt;StructureManager#getAllStructuresAt,startsForStructure,structureHasPieceAt";
    private static final String TARGETS = "NearestAttackableTargetGoal#findTarget,getTargetSearchArea,getTargetConditions;TargetingConditions#*;"
            + "ServerEntityGetter#getNearestEntity,getNearestPlayer;ServerLevel#getNearestEntity";
    private static final String TYPED = "Level#getEntities,hasEntities;EntitySection#getEntities;EntitySectionStorage#getEntities,forEachAccessibleNonEmptySection;"
            + "LevelEntityGetterAdapter#get;EntityLookup#getEntities;EntityGetter#getEntities,getEntitiesOfClass";
    private static final String EQUIP = "LivingEntity#detectEquipmentUpdates,collectEquipmentChanges,equipmentHasChanged,getItemBySlot,handleEquipmentChanges;EntityEquipment#get,isEmpty";

    /** Setting that turns a shortcut off, what the shortcut is about, and the methods it stands in for (class#method,method;class#...). */
    private static final String[][] SHORTCUTS = {
        {"noFastPush", "mob cramming", PUSH},
        {"noStackedPushSkip", "mob cramming", PUSH},
        {"noPushIndex", "mob cramming", PUSH},
        {"noPushMemo", "mob cramming", PUSH + ";LivingEntity#isAlive,onClimbable,isFallFlying,getHealth,getTeam,getScoreboardName,trapdoorUsableAsLadder;"
                + "Entity#isAlive,isSpectator,getInBlockState,getScoreboardName;Scoreboard#getPlayersTeam"},
        {"noClimbSkip", "mob cramming", "LivingEntity#onClimbable,trapdoorUsableAsLadder"},
        {"noUnpushableSkip", "mob cramming", PUSH},
        {"noProjectileIndex", "projectile hits", "ProjectileUtil#getEntityHitResult;Level#getEntities;EntityGetter#getEntities"},
        {"noRestSkip", "standing mobs", STEP},
        {"noCollideCache", "collisions", COLLIDE},
        {"noFreeSpace", "collisions", COLLIDE},
        {"noItemCollideCache", "dropped items", COLLIDE},
        {"noSupportCache", "collisions", SHAPES + ";CollisionGetter#findSupportingBlock;Entity#checkSupportingBlock;Level#findSupportingBlock"},
        {"noHardNone", "collisions", "Entity#canBeCollidedWith,canCollideWith;EntityGetter#getEntityCollisions;Level#getEntityCollisions;ServerLevel#getEntityCollisions;EntitySelector#*"},
        {"noInertSkip", "block effects", INSIDE},
        {"noInsideBlocksFastPath", "block effects", INSIDE},
        {"noRestItem", "dropped items", STEP_ANY + ";" + INSIDE + ";ItemEntity#move,applyGravity,baseTick,getDefaultGravity,setUnderwaterMovement,setFluidMovement;"
                + "Entity#baseTick,applyGravity,updateFluidInteraction,getFluidInteractionBox,isInWater,isInLava,isUnderWater,moveTowardsClosestSpace"},
        {"noItemMergeLookup", "dropped items", "ItemEntity#mergeWithNeighbours;Level#getEntitiesOfClass;EntityGetter#getEntitiesOfClass"},
        {"noItemMergeFilter", "dropped items", "ItemEntity#tryToMerge,areMergable,isMergable"},
        {"noRegistryListMemo", "commands", "ParseContext#of;Provider#filterFeatures,create"},
        {"noInWallAirSkip", "suffocation check", "Entity#isInWall;LivingEntity#isInWall;Mob#isInWall"},
        {"noAuthoritySkip", "movement authority", "Entity#isLocalInstanceAuthoritative,isClientAuthoritative,getControllingPassenger;LivingEntity#isLocalInstanceAuthoritative;Mob#getControllingPassenger"},
        {"noEmptyEffectsSkip", "potion effects", "LivingEntity#tickEffects"},
        {"noEquipEmptySkip", "equipment checks", EQUIP},
        {"noZombieHoldSkip", "zombie item pickup", "Zombie#canHoldItem"},
        {"noGolemTargetSkip", "target search", TARGETS + ";" + TYPED},
        {"noGuardianTargets", "target search", TARGETS + ";" + TYPED + ";GuardianAttackSelector#test"},
        {"noNearestTargetSearch", "target search", TARGETS},
        {"noSensorDistanceSort", "target search", "NearestItemSensor#doTick"},
        {"noTypedLookupSkip", "entity lookups", TYPED},
        {"noTypeIndex", "entity lookups", "EntityLookup#getEntities"},
        {"noPathCache", "pathfinding", PATHS},
        {"noPathMemo", "pathfinding", PATHS + ";PathFinder#*;WalkNodeEvaluator#*;NodeEvaluator#*;PathNavigationRegion#*"},
        {"noAttachSpots", "shulker teleports", SHAPES + ";Shulker#canStayAt,isPositionBlocked,findAttachableSurface,findNewAttachment,teleportSomewhere;"
                + "BlockStateBase#isFaceSturdy,getBlockSupportShape;Level#loadedAndEntityCanStandOnFace,loadedAndEntityCanStandOn;CollisionGetter#noCollision"},
        {"noShulkerBlockCache", "shulker teleports", COLLIDE},
        {"noShulkerHardScan", "shulker teleports", COLLIDE},
        {"noSpawnMemo", "mob spawning", SPAWN_LIST},
        {"noSpawnBiomeSkip", "mob spawning", "NaturalSpawner#getRandomSpawnMobAt"},
        {"noSpawnCostSkip", "mob spawning", "NaturalSpawner#createState;PotentialCalculator#*;MobSpawnSettings#getMobSpawnCost"},
        {"noSpawnChunkMemo", "mob spawning", "NaturalSpawner#createState"},
        {"noStructureMask", "mob spawning", SPAWN_LIST},
        {"noDistanceFirst", "nearest player search", "EntityGetter#getNearestPlayer;Level#getNearestPlayer;ServerLevel#getNearestPlayer"},
        {"noSolidMap", "mob spawning", "BlockStateBase#isRedstoneConductor;NaturalSpawner#spawnCategoryForPosition"},
        {"noWireSetOrder", "redstone dust", "DefaultRedstoneWireEvaluator#updatePowerStrength"},
        {"noWireMemo", "redstone dust", "DefaultRedstoneWireEvaluator#*;RedstoneWireEvaluator#*;RedstoneWireBlock#getBlockSignal;SignalGetter#*;Level#getSignal,getBestNeighborSignal;"
                + "BlockStateBase#getSignal,getDirectSignal,isRedstoneConductor;CollectingNeighborUpdater#*"},
        {"noCartStack", "minecarts", "OldMinecartBehavior#pushAndPickupEntities;AbstractMinecart#push,isPushable;Entity#push,hasPassenger;Level#getEntities;EntityGetter#getEntities"},
        {"noHopperCartLookup", "hoppers", "HopperBlockEntity#getEntityContainer;Level#getEntities;EntityGetter#getEntities"},
        {"noHopperLookup", "hoppers", "net.caffeinemc.mods.lithium.common.tracking.entity.SectionedItemEntityMovementTracker#*;net.caffeinemc.mods.lithium.common.tracking.entity.SectionedEntityMovementTracker#*"},
        {"noSetChangedFast", "comparators", "BlockEntity#setChanged;Level#updateNeighbourForOutputSignal"},
        {"noParallelTnt", "TNT", EXPLODE},
        {"noTntSeenMemo", "TNT", SHAPES + ";ServerExplosion#getSeenPercent;ClipContext#*;BlockGetter#clip,traverseBlocks"},
        {"noOpenView", "TNT", SHAPES + ";ServerExplosion#getSeenPercent;ClipContext#*;BlockGetter#clip,traverseBlocks"},
        {"noTickMask", "random ticks", "BlockStateBase#isRandomlyTicking;BlockBehaviour#isRandomlyTicking;LevelChunkSection#isRandomlyTicking"},
        {"noFluidTickSkip", "random ticks", "FluidState#isRandomlyTicking;LevelChunkSection#isRandomlyTickingFluids"},
        {"noStateTagBits", "block tags", "BlockStateBase#is"},
        {"noLeafDistBits", "leaves", "LeavesBlock#getDistanceAt,getOptionalDistanceAt"},
        {"noFrontChunkCache", "chunk lookups", "Level#getChunk;ServerChunkCache#getChunk"},
        {"noTickingChunkCache", "chunk lists", "ChunkMap#forEachBlockTickingChunk;SimulationChunkTracker#*"},
        {"noBorderCache", "world border", "ServerLevel#getWorldBorder"},
        {"noPlainRandom", "random numbers", "LegacyRandomSource#next"},
        {"noProfilerGetCache", "profiler", "Profiler#get"},
        {"noUuidFastReject", "commands", "EntitySelectorParser#parseNameOrUUID"},
        {"noSnbtMemo", "commands", "TagParser#*"},
        {"noFlowCache", "fluids", "FlowingFluid#getFlow;FluidState#getFlow"},
    };

    /** Shape changes for one kind of block only: {@link #shapeChanged}. */
    private static final Set<String> SHAPE = Set.of("getCollisionShape", "getShape", "hasDynamicShape");
    private static final Set<String> BASES = Set.of("BlockStateBase", "BlockBehaviour", "Block", "BlockState");

    /** Mods whose changes were read or tested together with every shortcut (they handle what they need themselves, or are handled by ours). */
    private static final Set<String> CHECKED = Set.of("techperf", "lithium", "carpet", "carpet-tis-addition", "carpet-ams-addition", "gca", "servercore",
            "krypton", "ferritecore", "spark", "scalablelux", "server-replay", "vanish", "servux", "syncmatica", "axiom", "voicechat", "moonrise",
            "layerbot", "builderbot", "invview", "xaeroworldmap", "statisticsupdater", "smp-pvp-bot", "pvptraining", "shulkerbox", "collective");

    /** Mixins that were read and can't be missed by the shortcut of the method they change. */
    private static final Map<String, Set<String>> HARMLESS = Map.of(
            // Asks its event about the mob that was picked; the shortcut is about the block looked at before that.
            "dev.architectury.mixin.fabric.MixinNaturalSpawner", Set.of("spawnCategoryForPosition"),
            // Run for each effect an entity has; the shortcut only applies to entities without any.
            "net.blay09.mods.balm.fabric.internal.mixin.LivingEntityMixin", Set.of("tickEffects"),
            "fuzs.puzzleslib.fabric.mixin.LivingEntityFabricMixin", Set.of("tickEffects"),
            // Other shapes only for the mods' own blocks, which are never remembered.
            "eu.pb4.polymer.core.mixin.block.BlockStateBaseMixin", Set.of("getCollisionShape"),
            "eu.pb4.polymer.core.mixin.block.BlockBehaviourMixin", Set.of("getCollisionShape"),
            "snownee.kiwi.mixin.customization.BlockStateMixin", Set.of("getCollisionShape"));

    /** What a mod may change on a dropped item or any entity without its tick being different. */
    private static final Set<String> NOT_IN_ITEM_TICK = Set.of("playerTouch", "saveWithoutId", "load", "addAdditionalSaveData", "readAdditionalSaveData", "startRiding",
            "removeVehicle", "stopRiding", "fillCrashReportCategory", "thunderHit", "hurtServer", "hurt", "hurtClient", "spawnAtLocation", "teleport", "setLevel",
            "getDismountLocationForPassenger", "getEncodeId", "interact", "shouldRender", "setId", "onPassengerTurned", "positionRider", "rideTick",
            "shearOffAllLeashConnections", "isAlliedTo", "isInvulnerable", "isInvulnerableToBase", "merge", "mergeWithNeighbours", "setItem", "getAddEntityPacket",
            "restoreFrom", "setLevelCallback", "ignoreExplosion", "canTeleport", "teleportCrossDimension", "refreshDimensions", "playStepSound", "playMuffledStepSound", "getDisplayName");

    private static List<MixinScan.Hook> hooks = List.of();
    private static final Set<String> unreadable = new TreeSet<>();
    private static final Map<String, Set<String>> off = new TreeMap<>();            // what the shortcut is about -> mods
    private static boolean ran;

    /** Before any game class is loaded, from our mixin plugin. */
    public static void init() {
        if (ran) return;
        ran = true;
        if (Boolean.getBoolean("techperf.noModCheck")) return;
        long t0 = System.nanoTime();
        boolean client = FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
        List<MixinScan.Hook> all = new ArrayList<>();
        for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
            String id = m.getMetadata().getId();
            if (skip(m)) continue;
            try { all.addAll(MixinScan.scan(id, n -> m.findPath(n).orElse(null), client)); }
            catch (Throwable t) { unreadable.add(id); LOG.warn("[techperf] could not read the mixins of {}; shortcuts it might change can't be checked: {}", id, t.toString()); }
        }
        hooks = List.copyOf(all);
        Map<String, List<MixinScan.Hook>> byClass = new HashMap<>();
        for (MixinScan.Hook h : hooks) if (!harmless(h)) byClass.computeIfAbsent(simple(h.target()), k -> new ArrayList<>()).add(h);
        for (String[] s : SHORTCUTS) {
            Set<String> why = new LinkedHashSet<>();
            for (String part : s[2].split(";")) {
                int i = part.indexOf('#');
                Set<String> names = Set.of(new LinkedHashSet<>(List.of(part.substring(i + 1).split(","))).toArray(new String[0]));
                for (MixinScan.Hook h : byClass.getOrDefault(part.substring(0, i), List.of()))
                    if (h.method().equals("*") || names.contains("*") && !h.method().contains("$") || names.contains(h.method())) why.add(h.mod());
            }
            if (why.isEmpty()) continue;
            String key = "techperf." + s[0];
            if (System.getProperty(key) != null) continue;           // the user decided
            System.setProperty(key, "true");
            off.computeIfAbsent(s[1], k -> new TreeSet<>()).addAll(why);
        }
        if (!off.isEmpty()) LOG.info("[techperf] other mods change these parts of the game, so TechPerf leaves them alone: {}", describe());
        LOG.info("[techperf] checked other mods' changes in {} ms", (System.nanoTime() - t0) / 1_000_000);
    }

    private static boolean skip(ModContainer m) {
        for (ModContainer k = m; k != null; k = k.getContainingMod().orElse(null)) {
            String id = k.getMetadata().getId();
            if (CHECKED.contains(id) || id.equals("fabric-api") || id.startsWith("fabric-") && k.getMetadata().getCustomValue("fabric-api:module-lifecycle") != null) return true;
        }
        return false;
    }

    private static boolean harmless(MixinScan.Hook h) { return HARMLESS.getOrDefault(h.mixin(), Set.of()).contains(h.method()); }

    private static String simple(String cls) { return cls.startsWith("net.minecraft.") ? cls.substring(Math.max(cls.lastIndexOf('.'), cls.lastIndexOf('$')) + 1) : cls; }

    /** "mob cramming (modA, modB), collisions (modC)", or "" when nothing is off. */
    public static String describe() {
        StringBuilder b = new StringBuilder();
        off.forEach((what, mods) -> b.append(b.length() == 0 ? "" : ", ").append(what).append(" (").append(String.join(", ", mods)).append(')'));
        return b.toString();
    }

    /** Whether another mod changes how blocks of this class (or a class it extends) are shaped. */
    public static boolean shapeChanged(Class<?> block) {
        if (hooks.isEmpty()) return false;
        for (Class<?> c = block; c != null; c = c.getSuperclass()) {
            if (BASES.contains(c.getSimpleName())) break;            // changes to every block turn the shortcuts off instead
            for (MixinScan.Hook h : hooks) if (h.target().equals(c.getName()) && (h.method().equals("*") || SHAPE.contains(h.method()))) return true;
        }
        return false;
    }

    /** Whether this mixin may change one of these methods of its target. True for a mixin that was not read. */
    public static boolean mayChange(String mixin, String... methods) {
        boolean seen = false;
        for (MixinScan.Hook h : hooks) {
            if (!h.mixin().equals(mixin)) continue;
            seen = true;
            if (h.method().equals("*")) return true;
            for (String m : methods) if (h.method().equals(m)) return true;
        }
        return !seen;
    }

    /** Whether this mixin's changes are known from its files. */
    public static boolean wasRead(String mixin) {
        for (MixinScan.Hook h : hooks) if (h.mixin().equals(mixin)) return true;
        return false;
    }

    /** Whether another mod changes one of these methods of a game class (simple name). */
    public static boolean changes(String cls, String... methods) {
        for (MixinScan.Hook h : hooks) if (simple(h.target()).equals(cls)) {
            if (h.method().equals("*")) return true;
            for (String m : methods) if (h.method().equals(m)) return true;
        }
        return false;
    }

    /** Mixins that change something in the tick of a dropped item. */
    public static Set<String> itemTickChanges() {
        Set<String> out = new TreeSet<>(unreadable);
        for (MixinScan.Hook h : hooks) {
            String t = simple(h.target());
            if (!t.equals("ItemEntity") && !t.equals("Entity") || h.method().contains("$") || h.method().startsWith("<") || NOT_IN_ITEM_TICK.contains(h.method())) continue;
            out.add(h.mod() + " (" + h.method() + ")");
        }
        for (MixinScan.Hook h : hooks) {
            String t = simple(h.target());
            if (t.equals("ServerLevel") && (h.method().equals("tickNonPassenger") || h.method().equals("*")) || t.equals("Level") && h.method().equals("guardEntityTick"))
                out.add(h.mod() + " (" + h.method() + ")");
        }
        return out;
    }
}
