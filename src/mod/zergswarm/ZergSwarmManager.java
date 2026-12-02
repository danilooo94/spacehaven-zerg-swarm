package mod.zergswarm;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import fi.bugbyte.framework.Game;
import fi.bugbyte.framework.animation.Animation;
import fi.bugbyte.spacehaven.GridUtils;
import fi.bugbyte.spacehaven.SpaceHaven;
import fi.bugbyte.spacehaven.ai.BaseAI;
import fi.bugbyte.spacehaven.ai.BaseDerelictEnemyAI;
import fi.bugbyte.spacehaven.ai.GameTargets;
import fi.bugbyte.spacehaven.ai.MonsterAI;
import fi.bugbyte.spacehaven.ai.Targetable;
import fi.bugbyte.spacehaven.stuff.Character;
import fi.bugbyte.spacehaven.stuff.Entity;
import fi.bugbyte.spacehaven.stuff.Enums;
import fi.bugbyte.spacehaven.stuff.ExplosionHelper;
import fi.bugbyte.spacehaven.stuff.FactionUtils;
import fi.bugbyte.spacehaven.stuff.Monster;
import fi.bugbyte.spacehaven.stuff.Projectile;
import fi.bugbyte.spacehaven.stuff.Robot;
import fi.bugbyte.spacehaven.stuff.SpaceProjectile;
import fi.bugbyte.spacehaven.world.Environment;
import fi.bugbyte.spacehaven.world.HabitatBuilder;
import fi.bugbyte.spacehaven.world.Ship;
import fi.bugbyte.spacehaven.world.ShipHelper;
import fi.bugbyte.spacehaven.world.World;
import fi.bugbyte.spacehaven.world.elements.Effect;
import fi.bugbyte.spacehaven.world.elements.ElementLink;
import fi.bugbyte.spacehaven.world.elements.MultiElement;
import fi.bugbyte.spacehaven.world.elements.WorldElement;
import fi.bugbyte.spacehaven.world.elements.WorldObject;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Core runtime manager for Zerg Swarm: Leviathan & Colmeia (modid=928000):
 * - Converts unexplored derelicts into custom sculpted Zerg Leviathan bio-ships
 * - Drives Colmeia Zerg (Hatchery/Hive): spreads Creep, spawns Zangões, Zergnídeos & Hidraliscas,
 *   and fires Leviathan Spore Pods (SpaceProjectile) across space
 * - Drives Tentáculos de Ataque (Spine Crawlers): stationary rooted bio-turrets launching impaling bone-spines
 * - Drives Hidraliscas (Hydralisks): ranged Acid Needle Spine artillery
 * - Drives Zangões (Drones): spreads Zerg Creep and morphs into new Tentáculos de Ataque!
 */
public final class ZergSwarmManager {

    public static final int ZERG_ZERGLING_ID = 928011;
    public static final int ZERG_HYDRALISK_ID = 928012;
    public static final int ZERG_DRONE_ID = 928013;
    public static final int ZERG_HATCHERY_ID = 928014;
    public static final int ZERG_TENTACLE_ID = 928015;

    public static final int EXP_LEVIATHAN_SPORE_POD_ID = 928030;
    public static final int EXP_HYDRA_SPINE_ID = 928031;
    public static final int EXP_SPINE_TENTACLE_ID = 928032;

    public static final int ME_ZERG_CREEP_VEINS_ID = 928040;
    public static final int ME_ZERG_CREEP_FLESH_ID = 928041;
    public static final int ME_ZERG_CREEP_POOL_ID = 928042;
    public static final int ME_ZERG_CREEP_TUMOR_ID = 928043;
    public static final int ME_ZERG_EGG_SAC_ID = 928044;
    public static final int ME_LEVIATHAN_ROOF_SAC_ID = 928045;

    public static final int[] CREEP_FLOOR_IDS = new int[] {
        ME_ZERG_CREEP_VEINS_ID,
        ME_ZERG_CREEP_FLESH_ID,
        ME_ZERG_CREEP_POOL_ID
    };

    // Vanilla Alien MultiElement IDs
    private static final int VANILLA_ME_WALL_COCOON = 1432;
    private static final int VANILLA_ME_DECO_EGG = 1434;
    private static final int VANILLA_ME_PREHIVE = 3689;

    // Vanilla Alien Monster IDs
    private static final int VANILLA_CRAWLER_ID = 989;
    private static final int VANILLA_EGG1_ID = 994;
    private static final int VANILLA_HIVE_ID = 1426;
    private static final int VANILLA_HAULER_ID = 1427;
    private static final int VANILLA_EGG2_ID = 1429;

    // Vanilla Resource IDs for Zerg Biomass / Mutagen loot drops
    private static final int PROD_BIO_MATTER = 71;
    private static final int PROD_ENERGIUM = 158;
    private static final int PROD_HYPERIUM = 172;
    private static final int PROD_ENERGY_CELL = 1926;
    private static final int PROD_ENERGY_BLOCK = 1919;

    // Visual Effects
    private static final int FX_BIO_BURST = 2036;
    private static final int FX_SPORE_FLASH = 2194;

    private static final Color COLOR_ZERG_ALERT = new Color(0.86f, 0.34f, 1.0f, 1.0f);
    private static final Color COLOR_ZERG_ACID = new Color(0.52f, 1.0f, 0.38f, 1.0f);
    private static final Color COLOR_ZERG_CREEP_ICHOR = new Color(0.42f, 0.10f, 0.54f, 1.0f);

    private static final Set<Ship> EVALUATED_SHIPS =
            Collections.newSetFromMap(new WeakHashMap<Ship, Boolean>());

    private static final Set<Monster> LOOT_DROPPED_ZERGS =
            Collections.newSetFromMap(new WeakHashMap<Monster, Boolean>());

    private static final Map<Monster, Float> RANGED_COOLDOWNS =
            new WeakHashMap<Monster, Float>();

    private static final Map<Monster, HatcheryState> HATCHERY_STATES =
            new WeakHashMap<Monster, HatcheryState>();

    private static final Map<Monster, Float> TENTACLE_COOLDOWNS =
            new WeakHashMap<Monster, Float>();

    private static final Map<Monster, DroneState> DRONE_STATES =
            new WeakHashMap<Monster, DroneState>();

    private static Field monsterShaderField;
    private static Field aiTargetField;
    private static Field hiveAreaMakerField;
    private static Method areaMakerCanMakeMethod;
    private static Method areaMakerUpdateMethod;
    private static Method areaMakerIsDoneMethod;

    static {
        try {
            monsterShaderField = Monster.class.getDeclaredField("shader");
            monsterShaderField.setAccessible(true);

            aiTargetField = BaseDerelictEnemyAI.class.getDeclaredField("target");
            aiTargetField.setAccessible(true);

            hiveAreaMakerField = MonsterAI.HiveAI.class.getDeclaredField("areaMaker");
            hiveAreaMakerField.setAccessible(true);

            Class<?> areaMakerCls = Class.forName(
                    "fi.bugbyte.spacehaven.ai.MonsterAI$AlienClaimedAreaMaker",
                    false,
                    ZergSwarmManager.class.getClassLoader());
            areaMakerCanMakeMethod = areaMakerCls.getDeclaredMethod(
                    "canMake", new Class<?>[] { int.class, int.class, Ship.class });
            areaMakerCanMakeMethod.setAccessible(true);
            areaMakerUpdateMethod = areaMakerCls.getDeclaredMethod("update", new Class<?>[] { float.class });
            areaMakerUpdateMethod.setAccessible(true);
            areaMakerIsDoneMethod = areaMakerCls.getDeclaredMethod("isDone", new Class<?>[0]);
            areaMakerIsDoneMethod.setAccessible(true);
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Reflection init warning: " + t);
        }
    }

    private static final class HatcheryState {
        float creepTimer = 0.0f;
        float spawnCooldown = 13.0f + Game.random.nextFloat() * 7.0f;
        float creepPropCooldown = 8.0f + Game.random.nextFloat() * 6.0f;
        float sporePodCooldown;
        int extraCreepProps = 0;

        HatcheryState() {
            float base = ZergSwarmConfig.getLeviathanSporePodIntervalSec();
            this.sporePodCooldown = (base > 0.0f)
                    ? (base * (0.60f + Game.random.nextFloat() * 0.65f))
                    : 999999.0f;
        }
    }

    private static final class DroneState {
        float creepSpreadCooldown = 10.0f + Game.random.nextFloat() * 8.0f;
        float morphCooldown = 28.0f + Game.random.nextFloat() * 18.0f;
    }

    private ZergSwarmManager() {
    }

    public static boolean isZergEntityId(int cid) {
        return cid >= ZERG_ZERGLING_ID && cid <= ZERG_TENTACLE_ID;
    }

    public static boolean isZergMobileUnitId(int cid) {
        return cid == ZERG_ZERGLING_ID || cid == ZERG_HYDRALISK_ID || cid == ZERG_DRONE_ID;
    }

    public static void ensureMonsterShaderReady(Monster monster) {
        if (monster == null || monsterShaderField == null) {
            return;
        }
        try {
            if (monsterShaderField.get(monster) == null) {
                monster.makeRandomColor();
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Called after Ship.update(float) on every ship in the sector.
     */
    public static void onAfterShipUpdate(Ship ship, float dt) {
        if (ship == null || dt <= 0.0f) {
            return;
        }
        float stepDt = Math.min(dt, 0.25f);

        if (!ship.isPlayerShip() && !ship.isClaimable()) {
            maybeEvaluateDerelictForLeviathan(ship);
            ZergVisionTracker.refreshVision(ship, stepDt);
        }

        if (ZergSwarmConfig.isEnableRangedBioAttacks()) {
            updateHydraliskRangedAttacks(ship, stepDt);
        }

        updateZergDronesOnShip(ship, stepDt);
    }

    private static void maybeEvaluateDerelictForLeviathan(Ship ship) {
        synchronized (EVALUATED_SHIPS) {
            if (EVALUATED_SHIPS.contains(ship)) {
                return;
            }
        }

        ShipHelper.RoomDetectData roomDetect = ship.getRoomDetectData();
        if (roomDetect == null || !roomDetect.roomDetectDone()) {
            return;
        }
        Environment.GasMap gasMap = ship.getCurrentGasMap();
        byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
        if (hullMap == null) {
            return;
        }

        synchronized (EVALUATED_SHIPS) {
            if (!EVALUATED_SHIPS.add(ship)) {
                return;
            }
        }

        if (!ship.isDerelict() || !ship.isUnexplored() || ship.isStation()) {
            return;
        }
        if (hasAnyZergEntities(ship)) {
            return;
        }
        // Do not overwrite another mod's already-spawned custom monsters (e.g. DOOM Demons)
        Array<Monster> monsters = ship.getMonsters();
        boolean hasVanillaAliens = false;
        if (monsters != null) {
            for (int i = 0; i < monsters.size; i++) {
                Monster m = monsters.get(i);
                if (m != null && m.isAlive()) {
                    int cid = m.getLibraryEntityId();
                    if (isVanillaAlienId(cid)) {
                        hasVanillaAliens = true;
                    } else {
                        return;
                    }
                }
            }
        }

        if (hasVanillaAliens) {
            int chance = ZergSwarmConfig.getConvertAlienDerelictToLeviathanChance();
            if (chance > 0 && Game.random.nextInt(100) < chance) {
                LeviathanShipBuilder.transformDerelictIntoLeviathan(ship);
            }
            return;
        }

        Array<Character> chars = ship.getCharacters();
        if (chars != null && chars.size > 0) {
            return;
        }
        Array<Robot> robots = ship.getRobots();
        if (robots != null && robots.size > 0) {
            return;
        }

        int emptyChance = ZergSwarmConfig.getEmptyDerelictToLeviathanChance();
        if (emptyChance > 0 && Game.random.nextInt(100) < emptyChance) {
            LeviathanShipBuilder.transformDerelictIntoLeviathan(ship);
        }
    }

    /**
     * Custom update loop for Colmeia Zerg / Hatchery-Hive (cid=928014):
     * - Spreads Zerg Creep & maintains unclaimed hostile zone
     * - Spawns Zangões (Drones), Zergnídeos (Zerglings), and Hidraliscas (Hydralisks)
     * - Periodically fires Leviathan Spore Pods across space!
     */
    public static void updateZergHatchery(MonsterAI.HiveAI hiveAi, Monster hatchery, Ship ship, float dt) {
        if (hiveAi == null || hatchery == null || ship == null || !hatchery.isAlive() || dt <= 0.0f) {
            return;
        }
        int hx = hatchery.getGridX();
        int hy = hatchery.getGridY();
        if (ship.isWall(hx, hy)) {
            hatchery.died();
            return;
        }

        HatcheryState state;
        synchronized (HATCHERY_STATES) {
            state = HATCHERY_STATES.get(hatchery);
            if (state == null) {
                state = new HatcheryState();
                HATCHERY_STATES.put(hatchery, state);
            }
        }

        float stepDt = Math.min(dt, 0.25f);
        state.creepTimer += stepDt;
        if (state.creepTimer >= 0.50f) {
            float elapsed = state.creepTimer;
            state.creepTimer = 0.0f;
            runCreepSpreadAndClaimedArea(hiveAi, ship, hx, hy, elapsed, !ship.isPlayerShip());
        }

        if (!ship.isPlayerShip() && state.extraCreepProps < 16) {
            state.creepPropCooldown -= stepDt;
            if (state.creepPropCooldown <= 0.0f) {
                state.creepPropCooldown = 10.0f + Game.random.nextFloat() * 8.0f;
                int propId;
                if (state.extraCreepProps % 5 == 0) {
                    propId = ME_ZERG_CREEP_TUMOR_ID;
                } else if (state.extraCreepProps % 6 == 4) {
                    propId = ME_ZERG_EGG_SAC_ID;
                } else {
                    propId = CREEP_FLOOR_IDS[Game.random.nextInt(CREEP_FLOOR_IDS.length)];
                }
                int maxRad = Math.min(10, 3 + (state.extraCreepProps / 2));
                if (spawnZergPropNear(ship, hx, hy, propId, 1, maxRad)) {
                    state.extraCreepProps++;
                }
            }
        }

        // Spawn Zerg units: Zangões, Zergnídeos, and Hidraliscas
        state.spawnCooldown -= stepDt;
        if (state.spawnCooldown <= 0.0f) {
            boolean combatActive = hasLiveHostilesToZergOnShip(ship);
            state.spawnCooldown = combatActive
                    ? (12.0f + Game.random.nextFloat() * 6.0f)
                    : (22.0f + Game.random.nextFloat() * 10.0f);

            int currentMobile = countLivingZergMobileUnits(ship);
            int maxUnits = ZergSwarmConfig.getMaxZergUnitsPerHive();
            if (currentMobile < maxUnits) {
                int chosenId = rollHatcherySpawnType(ship);
                boolean dormant = !combatActive && ship.isDerelict() && ship.isUnclaimedArea(hx, hy);
                spawnZergNearTile(ship, hx, hy, chosenId, dormant, combatActive, 1, 3);
                // Zerglings hatch in classic StarCraft pairs when space allows!
                if (chosenId == ZERG_ZERGLING_ID && currentMobile + 1 < maxUnits) {
                    spawnZergNearTile(ship, hx, hy, ZERG_ZERGLING_ID, dormant, combatActive, 1, 3);
                }
            }
        }

        // Launch Leviathan Spore Pod across space to other ships in the sector
        float sporeInterval = ZergSwarmConfig.getLeviathanSporePodIntervalSec();
        if (sporeInterval > 0.0f && !ship.isJumping()) {
            state.sporePodCooldown -= stepDt;
            if (state.sporePodCooldown <= 0.0f) {
                state.sporePodCooldown = sporeInterval * (0.85f + Game.random.nextFloat() * 0.45f);
                tryLaunchLeviathanSporePod(ship, hx, hy);
            }
        }
    }

    /**
     * Custom update loop for Tentáculo de Ataque / Spine Crawler (cid=928015):
     * Rooted organic bio-turret that detects hostile intruders within 11 tiles + line-of-sight
     * and fires high-speed impaling bone-spines!
     */
    public static void updateSpineTentacle(MonsterAI.HiveAI hiveAi, Monster tentacle, Ship ship, float dt) {
        if (hiveAi == null || tentacle == null || ship == null || !tentacle.isAlive() || dt <= 0.0f) {
            return;
        }
        int tx = tentacle.getGridX();
        int ty = tentacle.getGridY();
        if (ship.isWall(tx, ty)) {
            tentacle.died();
            return;
        }
        if (!ZergSwarmConfig.isEnableRangedBioAttacks()) {
            return;
        }

        float stepDt = Math.min(dt, 0.25f);
        Float cdObj = TENTACLE_COOLDOWNS.get(tentacle);
        float cd = (cdObj != null) ? (cdObj.floatValue() - stepDt) : (0.5f + Game.random.nextFloat() * 0.8f);
        if (cd > 0.0f) {
            TENTACLE_COOLDOWNS.put(tentacle, Float.valueOf(cd));
            return;
        }

        Targetable target = findNearestHostileTarget(ship, tentacle, 11, 1);
        if (target == null || !target.isAlive()) {
            TENTACLE_COOLDOWNS.put(tentacle, Float.valueOf(0.55f));
            return;
        }

        GameTargets gt = ship.getGameTargets();
        if (gt == null) {
            return;
        }
        GameTargets.RayCast rc = gt.isVisible(target.getGridX(), target.getGridY(), tx, ty, 11);
        if (rc == null || !rc.hitTarget || rc.hitsWall) {
            TENTACLE_COOLDOWNS.put(tentacle, Float.valueOf(0.55f));
            return;
        }

        if (launchZergProjectile(
                ship, tentacle, target, "tentacleImpalerProj", EXP_SPINE_TENTACLE_ID, 14.5f, 88, 26.0f)) {
            TENTACLE_COOLDOWNS.put(tentacle, Float.valueOf(2.1f + Game.random.nextFloat() * 0.8f));
        } else {
            TENTACLE_COOLDOWNS.put(tentacle, Float.valueOf(1.0f));
        }
    }

    /**
     * Drives Zerg Drones (Zangões, cid=928013):
     * - Spreads Zerg Creep floor patches as they roam
     * - Morphs into new Tentáculos de Ataque (Spine Crawlers) on Creep to fortify the Hive!
     */
    private static void updateZergDronesOnShip(Ship ship, float dt) {
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null || monsters.size == 0) {
            return;
        }
        List<Monster> dronesToMorph = null;

        for (int i = 0; i < monsters.size; i++) {
            Monster m = monsters.get(i);
            if (m == null || !m.isAlive() || m.isFloatingInSpace() || m.getLibraryEntityId() != ZERG_DRONE_ID) {
                continue;
            }
            DroneState ds;
            synchronized (DRONE_STATES) {
                ds = DRONE_STATES.get(m);
                if (ds == null) {
                    ds = new DroneState();
                    DRONE_STATES.put(m, ds);
                }
            }

            if (!ship.isPlayerShip()) {
                ds.creepSpreadCooldown -= dt;
                if (ds.creepSpreadCooldown <= 0.0f) {
                    ds.creepSpreadCooldown = 14.0f + Game.random.nextFloat() * 10.0f;
                    int gx = m.getGridX();
                    int gy = m.getGridY();
                    paintCreepIchorCluster(ship, gx, gy, 2);
                    int creepId = CREEP_FLOOR_IDS[Game.random.nextInt(CREEP_FLOOR_IDS.length)];
                    spawnZergPropNear(ship, gx, gy, creepId, 0, 2);
                }
            }

            if (ZergSwarmConfig.isEnableDroneMorphToTentacle() && !m.isDormant()) {
                ds.morphCooldown -= dt;
                if (ds.morphCooldown <= 0.0f) {
                    ds.morphCooldown = 25.0f + Game.random.nextFloat() * 15.0f;
                    int tentacles = countLivingZergOfType(ship, ZERG_TENTACLE_ID);
                    int drones = countLivingZergOfType(ship, ZERG_DRONE_ID);
                    if (tentacles < ZergSwarmConfig.getMaxTentaclesPerShip()
                            && drones >= 2
                            && hasLivingZergOfType(ship, ZERG_HATCHERY_ID)) {
                        int gx = m.getGridX();
                        int gy = m.getGridY();
                        if (!ship.isWall(gx, gy) && !ship.isSpace(gx, gy) && ship.getDoorAt(gx, gy) == null) {
                            if (dronesToMorph == null) {
                                dronesToMorph = new ArrayList<Monster>(2);
                            }
                            dronesToMorph.add(m);
                            break; // At most one drone morph per tick
                        }
                    }
                }
            }
        }

        if (dronesToMorph != null) {
            for (int i = 0; i < dronesToMorph.size(); i++) {
                Monster drone = dronesToMorph.get(i);
                int gx = drone.getGridX();
                int gy = drone.getGridY();
                synchronized (LOOT_DROPPED_ZERGS) {
                    LOOT_DROPPED_ZERGS.add(drone);
                }
                removeMonsterSilently(ship, drone);
                Monster newTentacle = spawnMonsterExact(ship, gx, gy, ZERG_TENTACLE_ID, false, true);
                if (newTentacle != null) {
                    showFloatingAtShipTile(
                            ship, gx, gy, "ZANGAO METAMORFOSEOU EM TENTACULO DE ATAQUE!", COLOR_ZERG_ALERT);
                }
            }
        }
    }

    /**
     * Drives ranged Acid Needle Spine attacks for Hydralisks (Hidraliscas, cid=928012).
     */
    private static void updateHydraliskRangedAttacks(Ship ship, float dt) {
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null || monsters.size == 0 || SpaceHaven.library == null || Game.library == null) {
            return;
        }
        for (int i = 0; i < monsters.size; i++) {
            Monster hydra = monsters.get(i);
            if (hydra == null || !hydra.isAlive() || hydra.isDormant() || hydra.isFloatingInSpace()) {
                continue;
            }
            if (hydra.getLibraryEntityId() != ZERG_HYDRALISK_ID) {
                continue;
            }

            Float cdObj = RANGED_COOLDOWNS.get(hydra);
            float cd = (cdObj != null) ? (cdObj.floatValue() - dt) : (0.7f + Game.random.nextFloat() * 1.1f);
            if (cd > 0.0f) {
                RANGED_COOLDOWNS.put(hydra, Float.valueOf(cd));
                continue;
            }

            Targetable target = findNearestHostileTarget(ship, hydra, 12, 2);
            if (target == null || !target.isAlive()) {
                RANGED_COOLDOWNS.put(hydra, Float.valueOf(0.65f));
                continue;
            }

            GameTargets gt = ship.getGameTargets();
            if (gt == null) {
                continue;
            }
            GameTargets.RayCast rc = gt.isVisible(
                    target.getGridX(), target.getGridY(), hydra.getGridX(), hydra.getGridY(), 12);
            if (rc == null || !rc.hitTarget || rc.hitsWall) {
                RANGED_COOLDOWNS.put(hydra, Float.valueOf(0.60f));
                continue;
            }

            if (launchZergProjectile(
                    ship, hydra, target, "hydraAcidSpineProj", EXP_HYDRA_SPINE_ID, 13.5f, 86, 22.0f)) {
                RANGED_COOLDOWNS.put(hydra, Float.valueOf(2.4f + Game.random.nextFloat() * 0.9f));
            } else {
                RANGED_COOLDOWNS.put(hydra, Float.valueOf(1.1f));
            }
        }
    }

    private static Targetable findNearestHostileTarget(Ship ship, Monster zerg, int maxRange, int minRange) {
        BaseAI ai = zerg.getAi();
        if (ai instanceof BaseDerelictEnemyAI && aiTargetField != null) {
            try {
                Object t = aiTargetField.get(ai);
                if (t instanceof Targetable && ((Targetable) t).isAlive()) {
                    Targetable tt = (Targetable) t;
                    int dx = tt.getGridX() - zerg.getGridX();
                    int dy = tt.getGridY() - zerg.getGridY();
                    int d2 = dx * dx + dy * dy;
                    if (d2 >= minRange * minRange && d2 <= maxRange * maxRange) {
                        return tt;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        int mx = zerg.getGridX();
        int my = zerg.getGridY();
        int minR2 = minRange * minRange;
        int maxR2 = maxRange * maxRange;
        FactionUtils.FactionSide zergSide = zerg.getTargetableSide();

        Targetable best = null;
        int bestD2 = Integer.MAX_VALUE;

        Array<Character> chars = ship.getCharacters();
        if (chars != null) {
            for (int i = 0; i < chars.size; i++) {
                Character c = chars.get(i);
                if (c == null || !c.isAlive() || c.isInStasis() || c.isFloatingInSpace()) {
                    continue;
                }
                if (zergSide != null && !zergSide.isEnemy(c.getTargetableSide())) {
                    continue;
                }
                int dx = c.getGridX() - mx;
                int dy = c.getGridY() - my;
                int d2 = dx * dx + dy * dy;
                if (d2 >= minR2 && d2 <= maxR2 && d2 < bestD2) {
                    bestD2 = d2;
                    best = c;
                }
            }
        }

        Array<Robot> robots = ship.getRobots();
        if (robots != null) {
            for (int i = 0; i < robots.size; i++) {
                Robot r = robots.get(i);
                if (r == null || !r.isAlive() || r.outOfEnergy() || r.isDormant() || r.isFloatingInSpace()) {
                    continue;
                }
                if (zergSide != null && !zergSide.isEnemy(r.getTargetableSide())) {
                    continue;
                }
                int dx = r.getGridX() - mx;
                int dy = r.getGridY() - my;
                int d2 = dx * dx + dy * dy;
                if (d2 >= minR2 && d2 <= maxR2 && d2 < bestD2) {
                    bestD2 = d2;
                    best = r;
                }
            }
        }
        return best;
    }

    private static boolean launchZergProjectile(
            Ship ship,
            Monster shooter,
            Targetable target,
            String projAid,
            int expId,
            float speed,
            int accuracy,
            float offY) {
        try {
            Animation anim = Game.library.getAnimation(projAid);
            ExplosionHelper.AbsExplosion exp = SpaceHaven.library.getExplosionById(expId);
            if (anim == null || exp == null) {
                return false;
            }
            Projectile proj = new Projectile(speed, 1);
            proj.reset();
            proj.setShip(ship);
            proj.setHost(null, shooter.getGridFloatXpos(), shooter.getGridFloatYpos(), ship, false);
            proj.setStart(shooter.getGridX(), shooter.getGridY());
            proj.setSide(FactionUtils.FactionSide.Monster);
            proj.setAnim(anim);
            proj.setFullLight();
            proj.setOffset(0.0f, offY, 22.0f);
            proj.setTarget(target.getGridFloatXpos(), target.getGridFloatYpos(), accuracy);
            proj.setZSpeed(0.0f);
            proj.setMaxAliveTime(3.0f);
            proj.setExplosion(exp);

            Effect hitFx = SpaceHaven.library.getEffectById(FX_BIO_BURST);
            if (hitFx != null) {
                proj.setEffectOnHit(hitFx);
            }
            ship.addProjectile(proj);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Launches a Leviathan Spore Pod (SpaceProjectile) across space toward another ship in the sector!
     */
    private static void tryLaunchLeviathanSporePod(Ship sourceShip, int srcGx, int srcGy) {
        World world = sourceShip.getWorld();
        if (world == null || world.getTopSpace() == null || SpaceHaven.library == null || Game.library == null) {
            return;
        }
        Ship targetShip = selectSporePodTarget(sourceShip);
        if (targetShip == null) {
            return;
        }
        Environment.GasMap dstGas = targetShip.getCurrentGasMap();
        byte[][] dstHull = (dstGas != null) ? dstGas.getHullMap() : null;
        if (dstHull == null) {
            return;
        }
        int[] dstTile = findInteriorWalkableTile(targetShip, dstHull, false);
        if (dstTile == null) {
            return;
        }

        Animation podAnim = Game.library.getAnimation("zergSporePodSpace");
        Animation tacAnim = Game.library.getAnimation("zergSporePodTactical");
        ExplosionHelper.AbsExplosion absExp = SpaceHaven.library.getExplosionById(EXP_LEVIATHAN_SPORE_POD_ID);
        if (podAnim == null || tacAnim == null || !(absExp instanceof ExplosionHelper.RoofExplosion)) {
            deliverLeviathanSporePod(targetShip, dstTile[0], dstTile[1]);
            return;
        }

        float startWorldX = (float) (sourceShip.getShipGridX() + srcGx);
        float startWorldY = (float) (sourceShip.getShipGridY() + srcGy);
        float dstWorldX = (float) (targetShip.getShipGridX() + dstTile[0]);
        float dstWorldY = (float) (targetShip.getShipGridY() + dstTile[1]);

        SpaceProjectile sp = new SpaceProjectile();
        sp.setTopSpace(world.getTopSpace());
        sp.setAnim(podAnim, tacAnim);
        sp.setStart(startWorldX, startWorldY);
        sp.setTarget(dstWorldX + 2.0f, dstWorldY + 2.0f);
        sp.setSpeed(20.0f, 0.0f);
        sp.setExplosion((ExplosionHelper.RoofExplosion) absExp);

        Vector2 dstIso = GridUtils.toIsometric(dstWorldX, dstWorldY);
        if (dstIso != null) {
            sp.setTargetIcon(dstIso.x, dstIso.y);
        }

        world.addProjectile(sp);
        ZergVisionTracker.markBioActivityVision(sourceShip, 12.0f);

        String banner = targetShip.isPlayerShip()
                ? "ALERTA: LEVIATA ZERG LANCOU SACO DE ESPOROS CONTRA SUA NAVE!"
                : "LEVIATA ZERG DISPARANDO SACO DE ESPOROS NO SETOR!";
        showFloatingAtShipTile(sourceShip, srcGx, srcGy, banner, COLOR_ZERG_ALERT);
    }

    public static void deliverLeviathanSporePod(Ship targetShip, int impactSx, int impactSy) {
        if (targetShip == null || targetShip.isClaimable()) {
            return;
        }
        Environment.GasMap gasMap = targetShip.getCurrentGasMap();
        byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
        if (hullMap == null) {
            return;
        }
        int[] tile = findNearestWalkableTile(targetShip, hullMap, impactSx, impactSy, 10);
        if (tile == null) {
            tile = findInteriorWalkableTile(targetShip, hullMap, false);
        }
        if (tile == null) {
            return;
        }
        int px = tile[0];
        int py = tile[1];

        // Drop Zerg assault pod: Zerglings + Hydralisk + Drone (and Colmeia on empty derelicts!)
        spawnZergNearTile(targetShip, px, py, ZERG_ZERGLING_ID, false, true, 0, 2);
        spawnZergNearTile(targetShip, px, py, ZERG_ZERGLING_ID, false, true, 0, 2);
        spawnZergNearTile(targetShip, px, py, ZERG_HYDRALISK_ID, false, true, 1, 3);
        spawnZergNearTile(targetShip, px, py, ZERG_DRONE_ID, false, true, 1, 3);

        if (!targetShip.isPlayerShip() && targetShip.isDerelict() && !hasLivingZergOfType(targetShip, ZERG_HATCHERY_ID)) {
            spawnMonsterExact(targetShip, px, py, ZERG_HATCHERY_ID, false, true);
            spawnZergNearTile(targetShip, px, py, ZERG_TENTACLE_ID, false, true, 2, 4);
        }

        paintCreepIchorCluster(targetShip, px, py, 3);
        ZergVisionTracker.markBioActivityVision(targetShip, 30.0f);

        String msg = targetShip.isPlayerShip()
                ? "SACO DE ESPOROS ZERG A BORDO! [Zergnideos & Hidralisca emergindo!]"
                : "SACO DE ESPOROS ZERG INFESTANDO NOVA NAVE!";
        showFloatingAtShipTile(targetShip, px, py, msg, COLOR_ZERG_ALERT);
    }

    private static Ship selectSporePodTarget(Ship sourceShip) {
        World world = sourceShip.getWorld();
        if (world == null) {
            return null;
        }
        Array<Ship> ships = world.getShips();
        if (ships == null || ships.size <= 1) {
            return null;
        }
        List<Ship> emptyDerelicts = new ArrayList<Ship>();
        Ship playerShip = null;

        for (int i = 0; i < ships.size; i++) {
            Ship s = ships.get(i);
            if (s == null || s == sourceShip || s.isJumping() || s.isClaimable() || s.isStation()) {
                continue;
            }
            if (hasLivingZergOfType(s, ZERG_HATCHERY_ID)) {
                continue;
            }
            if (s.isPlayerShip()) {
                if (ZergSwarmConfig.isAllowSporePodsToPlayerShip()) {
                    playerShip = s;
                }
            } else if (s.isDerelict()) {
                emptyDerelicts.add(s);
            }
        }

        if (playerShip != null) {
            int pw = ZergSwarmConfig.getPlayerShipSporeWeight();
            if (pw > 0 && Game.random.nextInt(100) < pw) {
                return playerShip;
            }
        }
        if (!emptyDerelicts.isEmpty()) {
            return emptyDerelicts.get(Game.random.nextInt(emptyDerelicts.size()));
        }
        return null;
    }

    /**
     * Spawns Biomass & Mutagen spoils when Zerg units, Spine Crawlers, or Hatcheries die.
     */
    public static void onBeforeMonsterDied(Monster monster) {
        if (monster == null || !monster.isAlive() || !ZergSwarmConfig.isEnableZergLootDrops()) {
            return;
        }
        int cid = monster.getLibraryEntityId();
        if (!isZergEntityId(cid)) {
            return;
        }
        synchronized (LOOT_DROPPED_ZERGS) {
            if (!LOOT_DROPPED_ZERGS.add(monster)) {
                return;
            }
        }

        Entity.EntityWorldElement wa = monster.getWa();
        Ship ship = (wa != null) ? wa.getShip() : null;
        if (ship == null) {
            return;
        }
        int gx = monster.getGridX();
        int gy = monster.getGridY();
        if (ship.isSpace(gx, gy) || ship.isWall(gx, gy)) {
            return;
        }

        try {
            String lootLabel = null;
            if (cid == ZERG_ZERGLING_ID || cid == ZERG_DRONE_ID) {
                if (Game.random.nextInt(100) < 55) {
                    ship.createElementaryItem(PROD_BIO_MATTER, gx, gy, 1, true);
                    lootLabel = "+ Biomassa Zerg";
                }
            } else if (cid == ZERG_HYDRALISK_ID) {
                if (Game.random.nextInt(100) < 75) {
                    int prod = Game.random.nextBoolean() ? PROD_BIO_MATTER : PROD_ENERGIUM;
                    ship.createElementaryItem(prod, gx, gy, 1, true);
                    lootLabel = "+ Glandula Bio-Acida";
                }
            } else if (cid == ZERG_TENTACLE_ID) {
                ship.createElementaryItem(PROD_BIO_MATTER, gx, gy, 2, true);
                if (Game.random.nextBoolean()) {
                    ship.createElementaryItem(PROD_ENERGY_CELL, gx, gy, 1, true);
                }
                lootLabel = "TENTACULO DESTRUIDO! [+ Biomassa]";
            } else if (cid == ZERG_HATCHERY_ID) {
                ship.createElementaryItem(PROD_BIO_MATTER, gx, gy, 3, true);
                ship.createElementaryItem(PROD_HYPERIUM, gx, gy, 1, true);
                ship.createElementaryItem(PROD_ENERGY_BLOCK, gx, gy, 1, true);
                lootLabel = "COLMEIA ZERG DESTRUIDA! [+ Nucleo Mutagenico]";
            }
            if (lootLabel != null) {
                showFloatingAtShipTile(ship, gx, gy, lootLabel, COLOR_ZERG_ACID);
            }
        } catch (Throwable ignored) {
        }
    }

    private static int rollHatcherySpawnType(Ship ship) {
        // Always ensure at least 1–2 Drones (Zangões) exist to maintain Creep & morph Tentáculos!
        if (countLivingZergOfType(ship, ZERG_DRONE_ID) < 2 && Game.random.nextFloat() < 0.45f) {
            return ZERG_DRONE_ID;
        }
        float r = Game.random.nextFloat();
        if (r < 0.50f) {
            return ZERG_ZERGLING_ID;
        }
        if (r < 0.84f) {
            return ZERG_HYDRALISK_ID;
        }
        return ZERG_DRONE_ID;
    }

    private static void runCreepSpreadAndClaimedArea(
            MonsterAI.HiveAI hiveAi,
            Ship ship,
            int hx,
            int hy,
            float elapsed,
            boolean allowClaimedZone) {
        try {
            paintCreepIchorCluster(ship, hx, hy, 8);
            if (allowClaimedZone
                    && ship.isDerelict()
                    && hiveAreaMakerField != null
                    && areaMakerCanMakeMethod != null
                    && areaMakerUpdateMethod != null
                    && areaMakerIsDoneMethod != null) {
                Object maker = hiveAreaMakerField.get(hiveAi);
                if (maker == null) {
                    maker = areaMakerCanMakeMethod.invoke(
                            null, new Object[] { Integer.valueOf(hx), Integer.valueOf(hy), ship });
                    hiveAreaMakerField.set(hiveAi, maker);
                }
                if (maker != null) {
                    areaMakerUpdateMethod.invoke(maker, new Object[] { Float.valueOf(elapsed) });
                    Boolean isDone = (Boolean) areaMakerIsDoneMethod.invoke(maker, new Object[0]);
                    if (isDone != null && isDone.booleanValue()) {
                        hiveAreaMakerField.set(hiveAi, null);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void paintCreepIchorCluster(Ship ship, int cx, int cy, int maxRadius) {
        try {
            Environment.EnvironmentMap envMap = ship.getEnvironmentMap();
            Environment.GasMap gasMap = ship.getCurrentGasMap();
            byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
            if (envMap == null || hullMap == null) {
                return;
            }
            for (int k = 0; k < 2; k++) {
                int dx = Game.random.nextInt(maxRadius * 2 + 1) - maxRadius;
                int dy = Game.random.nextInt(maxRadius * 2 + 1) - maxRadius;
                if (dx * dx + dy * dy > maxRadius * maxRadius) {
                    continue;
                }
                int tx = cx + dx;
                int ty = cy + dy;
                if (ty < 1 || ty >= hullMap.length - 1 || tx < 1 || tx >= hullMap[ty].length - 1) {
                    continue;
                }
                if (hullMap[ty][tx] == 3 || ship.isSpace(tx, ty)) {
                    continue;
                }
                if (ship.getFloorAt(tx, ty) != null || ship.getWallAt(tx, ty) != null) {
                    envMap.incrementBloodType(
                            tx, ty, Environment.EnvironmentMap.EnvType.Blood, COLOR_ZERG_CREEP_ICHOR);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void purgeVanillaAlienTraces(Ship ship) {
        if (ship == null) {
            return;
        }
        try {
            Environment.EnvironmentMap envMap = ship.getEnvironmentMap();
            int sizeX = ship.getSizeX();
            int sizeY = ship.getSizeY();
            for (int y = 0; y < sizeY; y++) {
                for (int x = 0; x < sizeX; x++) {
                    if (envMap != null && envMap.getType(x, y, Environment.EnvironmentMap.EnvType.Alien) > 0) {
                        envMap.clearValue(x, y, Environment.EnvironmentMap.EnvType.Alien);
                    }
                    WorldObject wo = ship.getWorldObjectAt(x, y);
                    if (wo != null && !ship.characterAt(x, y)) {
                        int meId = wo.getMeId();
                        if (meId == VANILLA_ME_WALL_COCOON
                                || meId == VANILLA_ME_DECO_EGG
                                || meId == VANILLA_ME_PREHIVE) {
                            removeWorldObjectCleanly(ship, wo);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void removeWorldObjectCleanly(Ship ship, WorldObject wo) {
        try {
            ElementLink link = wo.getElementLink();
            if (link != null && link.getElements() != null) {
                Array<WorldElement> elems = link.getElements();
                List<WorldElement> copy = new ArrayList<WorldElement>(elems.size);
                for (int i = 0; i < elems.size; i++) {
                    WorldElement el = elems.get(i);
                    if (el != null) {
                        copy.add(el);
                    }
                }
                for (int i = 0; i < copy.size(); i++) {
                    WorldElement el = copy.get(i);
                    ship.removeElement(el, el.getGridX(), el.getGridY());
                }
            }
            ship.removeElement(wo, wo.getGridX(), wo.getGridY());
        } catch (Throwable ignored) {
        }
    }

    public static boolean spawnZergPropNear(
            Ship ship, int cx, int cy, int multiElementId, int minRadius, int maxRadius) {
        if (ship == null || SpaceHaven.library == null) {
            return false;
        }
        try {
            MultiElement me = SpaceHaven.library.getMultiElementById(multiElementId);
            if (me == null) {
                return false;
            }
            Environment.GasMap gasMap = ship.getCurrentGasMap();
            byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
            if (hullMap == null) {
                return false;
            }
            int minR2 = minRadius * minRadius;
            int maxR2 = maxRadius * maxRadius;
            List<int[]> candidates = new ArrayList<int[]>();
            for (int dy = -maxRadius; dy <= maxRadius; dy++) {
                int ty = cy + dy;
                if (ty < 1 || ty >= hullMap.length - 1) {
                    continue;
                }
                for (int dx = -maxRadius; dx <= maxRadius; dx++) {
                    int d2 = dx * dx + dy * dy;
                    if (d2 < minR2 || d2 > maxR2) {
                        continue;
                    }
                    int tx = cx + dx;
                    if (tx < 1 || tx >= hullMap[ty].length - 1) {
                        continue;
                    }
                    if (!isWalkableIndoorFloor(ship, hullMap, tx, ty)) {
                        continue;
                    }
                    if (ship.getBluePrintAt(tx, ty) != null) {
                        continue;
                    }
                    if (ship.getDoorAt(tx + 1, ty) != null
                            || ship.getDoorAt(tx - 1, ty) != null
                            || ship.getDoorAt(tx, ty + 1) != null
                            || ship.getDoorAt(tx, ty - 1) != null) {
                        continue;
                    }
                    candidates.add(new int[] { tx, ty });
                }
            }
            if (candidates.isEmpty()) {
                return false;
            }
            int[] pick = candidates.get(Game.random.nextInt(candidates.size()));
            HabitatBuilder.addMultiElement(me, pick[0], pick[1], Enums.Rotation.R0, ship, true);
            ship.initWorldElements(true);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static Monster spawnZergNearTile(
            Ship ship, int cx, int cy, int monsterId, boolean dormant, boolean playFx, int minR, int maxR) {
        Environment.GasMap gasMap = ship.getCurrentGasMap();
        byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
        if (hullMap == null) {
            return null;
        }
        int minR2 = minR * minR;
        int maxR2 = maxR * maxR;
        List<int[]> candidates = new ArrayList<int[]>();
        for (int dy = -maxR; dy <= maxR; dy++) {
            int ty = cy + dy;
            if (ty < 1 || ty >= hullMap.length - 1) {
                continue;
            }
            for (int dx = -maxR; dx <= maxR; dx++) {
                int d2 = dx * dx + dy * dy;
                if (d2 < minR2 || d2 > maxR2) {
                    continue;
                }
                int tx = cx + dx;
                if (tx < 1 || tx >= hullMap[ty].length - 1) {
                    continue;
                }
                if (isWalkableForZergSpawn(ship, hullMap, tx, ty)) {
                    candidates.add(new int[] { tx, ty });
                }
            }
        }
        int sx = cx;
        int sy = cy;
        if (!candidates.isEmpty()) {
            int[] pick = candidates.get(Game.random.nextInt(candidates.size()));
            sx = pick[0];
            sy = pick[1];
        }
        return spawnMonsterExact(ship, sx, sy, monsterId, dormant, playFx);
    }

    public static Monster spawnMonsterExact(
            Ship ship, int gx, int gy, int monsterId, boolean dormant, boolean playFx) {
        if (ship == null || SpaceHaven.library == null) {
            return null;
        }
        try {
            Monster m = SpaceHaven.library.getMonster(monsterId);
            if (m == null) {
                return null;
            }
            m.setPos(gx, gy);
            m.setAi(ship);
            m.makeRandomColor();
            m.init();
            m.setSide(FactionUtils.FactionSide.Monster, null);
            ship.addMonster(m);
            ship.initEntity(m);
            if (dormant) {
                m.setDormant(true);
            }
            if (playFx) {
                Effect fx = SpaceHaven.library.getEffectById(FX_BIO_BURST);
                if (fx != null) {
                    fx.add(ship, gx, gy);
                }
                Effect flash = SpaceHaven.library.getEffectById(FX_SPORE_FLASH);
                if (flash != null) {
                    flash.add(ship, gx, gy);
                }
            }
            return m;
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Failed to spawn Zerg entity " + monsterId + ": " + t);
            return null;
        }
    }

    public static void removeMonsterSilently(Ship ship, Monster m) {
        try {
            Entity.EntityWorldElement wa = m.getWa();
            if (wa != null) {
                ship.removeMovable(wa, wa.getGridX(), wa.getGridY());
            }
            Array<Monster> list = ship.getMonsters();
            if (list != null) {
                list.removeValue(m, true);
            }
        } catch (Throwable ignored) {
        }
    }

    public static int[] findNearestWalkableTile(
            Ship ship, byte[][] hullMap, int cx, int cy, int maxRadius) {
        int bestX = -1;
        int bestY = -1;
        int bestD2 = Integer.MAX_VALUE;
        for (int dy = -maxRadius; dy <= maxRadius; dy++) {
            int ty = cy + dy;
            if (ty < 1 || ty >= hullMap.length - 1) {
                continue;
            }
            for (int dx = -maxRadius; dx <= maxRadius; dx++) {
                int tx = cx + dx;
                if (tx < 1 || tx >= hullMap[ty].length - 1) {
                    continue;
                }
                if (!isWalkableIndoorFloor(ship, hullMap, tx, ty)) {
                    continue;
                }
                int d2 = dx * dx + dy * dy;
                if (d2 < bestD2) {
                    bestD2 = d2;
                    bestX = tx;
                    bestY = ty;
                }
            }
        }
        return (bestX >= 0) ? new int[] { bestX, bestY } : null;
    }

    public static int[] findInteriorWalkableTile(Ship ship, byte[][] hullMap, boolean preferCenter) {
        List<int[]> valid = new ArrayList<int[]>();
        for (int y = 2; y < hullMap.length - 2; y++) {
            byte[] row = hullMap[y];
            if (row == null) {
                continue;
            }
            for (int x = 2; x < row.length - 2; x++) {
                if (!isWalkableIndoorFloor(ship, hullMap, x, y)) {
                    continue;
                }
                if (ship.getDoorAt(x + 1, y) != null
                        || ship.getDoorAt(x - 1, y) != null
                        || ship.getDoorAt(x, y + 1) != null
                        || ship.getDoorAt(x, y - 1) != null) {
                    continue;
                }
                valid.add(new int[] { x, y });
            }
        }
        if (valid.isEmpty()) {
            return null;
        }
        if (!preferCenter) {
            return valid.get(Game.random.nextInt(valid.size()));
        }
        int cx = ship.getSizeX() / 2;
        int cy = ship.getSizeY() / 2;
        int[] best = valid.get(0);
        int bestD2 = Integer.MAX_VALUE;
        for (int i = 0; i < valid.size(); i++) {
            int[] cand = valid.get(i);
            int dx = cand[0] - cx;
            int dy = cand[1] - cy;
            int d2 = dx * dx + dy * dy;
            if (d2 < bestD2) {
                bestD2 = d2;
                best = cand;
            }
        }
        return best;
    }

    private static boolean isWalkableForZergSpawn(Ship ship, byte[][] hullMap, int x, int y) {
        if (y < 0 || y >= hullMap.length || x < 0 || x >= hullMap[y].length) {
            return false;
        }
        if (hullMap[y][x] == 3 || ship.isWall(x, y) || ship.isSpace(x, y) || ship.getDoorAt(x, y) != null) {
            return false;
        }
        if (ship.getFloorAt(x, y) == null && ship.getGroundAt(x, y) == null) {
            return false;
        }
        WorldObject wo = ship.getWorldObjectAt(x, y);
        return wo == null || wo.getWalkGridCost() == 0;
    }

    private static boolean isWalkableIndoorFloor(Ship ship, byte[][] hullMap, int x, int y) {
        if (y < 0 || y >= hullMap.length || x < 0 || x >= hullMap[y].length) {
            return false;
        }
        if (hullMap[y][x] == 3 || ship.isWall(x, y) || ship.isSpace(x, y)) {
            return false;
        }
        if (ship.getFloorAt(x, y) == null && ship.getGroundAt(x, y) == null) {
            return false;
        }
        return ship.getWorldObjectAt(x, y) == null && ship.getDoorAt(x, y) == null;
    }

    private static boolean isVanillaAlienId(int cid) {
        return cid == VANILLA_CRAWLER_ID
                || cid == VANILLA_EGG1_ID
                || cid == VANILLA_HIVE_ID
                || cid == VANILLA_HAULER_ID
                || cid == VANILLA_EGG2_ID;
    }

    private static boolean hasAnyZergEntities(Ship ship) {
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null) {
            return false;
        }
        for (int i = 0; i < monsters.size; i++) {
            Monster m = monsters.get(i);
            if (m != null && m.isAlive() && isZergEntityId(m.getLibraryEntityId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasLivingZergOfType(Ship ship, int cid) {
        return countLivingZergOfType(ship, cid) > 0;
    }

    private static int countLivingZergOfType(Ship ship, int cid) {
        int count = 0;
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null) {
            return 0;
        }
        for (int i = 0; i < monsters.size; i++) {
            Monster m = monsters.get(i);
            if (m != null && m.isAlive() && m.getLibraryEntityId() == cid) {
                count++;
            }
        }
        return count;
    }

    private static int countLivingZergMobileUnits(Ship ship) {
        int count = 0;
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null) {
            return 0;
        }
        for (int i = 0; i < monsters.size; i++) {
            Monster m = monsters.get(i);
            if (m != null && m.isAlive() && isZergMobileUnitId(m.getLibraryEntityId())) {
                count++;
            }
        }
        return count;
    }

    private static boolean hasLiveHostilesToZergOnShip(Ship ship) {
        Array<Character> chars = ship.getCharacters();
        if (chars != null) {
            for (int i = 0; i < chars.size; i++) {
                Character c = chars.get(i);
                if (c != null && c.isAlive() && !c.isInStasis()) {
                    return true;
                }
            }
        }
        Array<Robot> robots = ship.getRobots();
        if (robots != null) {
            for (int i = 0; i < robots.size; i++) {
                Robot r = robots.get(i);
                if (r != null && r.isAlive() && !r.outOfEnergy() && !r.isDormant()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void showFloatingAtShipTile(Ship ship, int gx, int gy, String text, Color color) {
        if (ship == null || text == null || ship.getWorld() == null) {
            return;
        }
        int wgx = ship.getShipGridX() + gx;
        int wgy = ship.getShipGridY() + gy;
        Vector2 iso = GridUtils.toIsometric((float) wgx, (float) wgy);
        if (iso != null) {
            ship.getWorld().addFloatingText(iso.x, iso.y + 40.0f, text, color);
        }
    }
}
