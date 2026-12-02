package mod.zergswarm;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import fi.bugbyte.framework.Game;
import fi.bugbyte.spacehaven.SpaceHaven;
import fi.bugbyte.spacehaven.stuff.Enums;
import fi.bugbyte.spacehaven.stuff.Monster;
import fi.bugbyte.spacehaven.world.Environment;
import fi.bugbyte.spacehaven.world.HabitatBuilder;
import fi.bugbyte.spacehaven.world.Ship;
import fi.bugbyte.spacehaven.world.ShipRoof;
import fi.bugbyte.spacehaven.world.elements.ElementLink;
import fi.bugbyte.spacehaven.world.elements.MultiElement;
import fi.bugbyte.spacehaven.world.elements.Wall;
import fi.bugbyte.spacehaven.world.elements.WorldElement;
import fi.bugbyte.spacehaven.world.elements.WorldObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Sculpts unexplored derelicts into living StarCraft-inspired Zerg Leviathan bio-ships:
 * - Custom organic Leviathan hull silhouette (sweeping mandibles, bulbous carapace belly,
 *   lateral bio-fins, and stern tail tendrils)
 * - Deep Zerg purple/magenta painted ShipRoof + exterior RoofMount dorsal bio-sacs
 * - Guaranteed boarding Airlock (ME 993) so player shuttles can dock & board
 * - Interior Zerg Creep carpeting + bioluminescent Creep Tumors + Hatchery (Colmeia)
 *   + Spine Crawlers (Tentáculos de Ataque) + Drones (Zangões), Zerglings & Hydralisks.
 */
public final class LeviathanShipBuilder {

    // Vanilla standard ship Airlock MultiElement (canBuildAt="All")
    private static final int VANILLA_ME_AIRLOCK = 993;

    private static final Color ZERG_ROOF_PRIMARY = new Color(0.32f, 0.12f, 0.44f, 1.0f);
    private static final Color ZERG_ROOF_SECONDARY = new Color(0.58f, 0.16f, 0.48f, 1.0f);

    private static final String[] LEVIATHAN_NAMES = new String[] {
        "Leviatã Zerg [Ninhada Char]",
        "Leviatã Zerg [Ninhada Tiamat]",
        "Leviatã Zerg [Ninhada Baelrog]",
        "Leviatã Zerg [Ninhada Garm]",
        "Leviatã Zerg [Ninhada Kerrigan]",
        "Leviatã Zerg [Ninhada Jormungand]"
    };

    private LeviathanShipBuilder() {
    }

    /**
     * Converts an unexplored derelict ship into a full Zerg Leviathan Bio-Ship.
     */
    public static void transformDerelictIntoLeviathan(Ship ship) {
        if (ship == null || ship.isPlayerShip() || ship.isClaimable() || ship.isStation()) {
            return;
        }
        try {
            // 1. Remove any vanilla monsters (aliens) cleanly
            purgeExistingMonsters(ship);

            int sizeX = ship.getSizeX();
            int sizeY = ship.getSizeY();

            // 2. Sculpt hull into the iconic StarCraft Leviathan silhouette (if enabled & grid large enough)
            boolean sculpted = false;
            if (ZergSwarmConfig.isSculptLeviathanHull() && sizeX >= 22 && sizeY >= 22) {
                sculpted = sculptLeviathanHull(ship, sizeX, sizeY);
            }

            // 3. Paint the ShipRoof in Zerg Leviathan chitin purple & Creep magenta
            applyLeviathanRoofPaint(ship);

            // 4. Rename the ship to a Zerg Leviathan Brood designation
            String name = LEVIATHAN_NAMES[Game.random.nextInt(LEVIATHAN_NAMES.length)];
            ship.setNewName(name);

            // 5. Purge any remaining vanilla alien slime/eggs
            ZergSwarmManager.purgeVanillaAlienTraces(ship);

            // 6. Seed the Leviathan interior: Colmeia, Tentáculos, Creep, Egg Sacs, Roof Bio-Sacs & Swarm castas!
            populateLeviathanInterior(ship, sculpted);
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Error transforming derelict into Leviathan: " + t);
        }
    }

    private static void purgeExistingMonsters(Ship ship) {
        Array<Monster> monsters = ship.getMonsters();
        if (monsters == null || monsters.size == 0) {
            return;
        }
        List<Monster> copy = new ArrayList<Monster>(monsters.size);
        for (int i = 0; i < monsters.size; i++) {
            Monster m = monsters.get(i);
            if (m != null) {
                copy.add(m);
            }
        }
        for (int i = 0; i < copy.size(); i++) {
            ZergSwarmManager.removeMonsterSilently(ship, copy.get(i));
        }
    }

    private static boolean sculptLeviathanHull(Ship ship, int sizeX, int sizeY) {
        try {
            // Clear existing interior objects/doors/walls so no floating furniture remains
            for (int y = 0; y < sizeY; y++) {
                for (int x = 0; x < sizeX; x++) {
                    WorldObject wo = ship.getWorldObjectAt(x, y);
                    if (wo != null) {
                        ZergSwarmManager.removeWorldObjectCleanly(ship, wo);
                    }
                    WorldElement door = ship.getDoorAt(x, y);
                    if (door != null) {
                        ship.removeElement(door, x, y);
                    }
                    Wall wall = ship.getWallAt(x, y);
                    if (wall != null) {
                        ship.removeElement(wall, x, y);
                    }
                }
            }

            // Compute organic Leviathan hull mask inside [3 .. size-4]
            boolean[][] mask = buildLeviathanMask(sizeX, sizeY);

            // First remove space tiles, then build Leviathan hull tiles
            for (int y = 0; y < sizeY; y++) {
                for (int x = 0; x < sizeX; x++) {
                    boolean wantHull = mask[y][x];
                    boolean isCurrentlySpace = ship.isSpace(x, y);
                    if (!wantHull && !isCurrentlySpace) {
                        ship.deleteHullFinished(x, y);
                    } else if (wantHull && isCurrentlySpace) {
                        ship.buildHullFinished(x, y);
                    }
                }
            }

            ship.hullCornerDetect();

            // Place a guaranteed docking Airlock (ME 993) on the southern/ventral Leviathan flank
            placeLeviathanAirlock(ship, mask, sizeX, sizeY);

            ship.initWorldElements(true);
            return true;
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Leviathan hull sculpt fallback: " + t);
            return false;
        }
    }

    /**
     * Generates a symmetric StarCraft Leviathan organic silhouette:
     * - Elongated bulbous carapace body in center
     * - Sweeping twin forward mandible pincers (+X bow)
     * - Lateral bio-wings / rib fins
     * - Trailing stern tentacles (-X stern)
     */
    private static boolean[][] buildLeviathanMask(int sizeX, int sizeY) {
        boolean[][] mask = new boolean[sizeY][sizeX];
        float cx = (sizeX - 1) * 0.5f;
        float cy = (sizeY - 1) * 0.5f;
        float rx = Math.max(8.0f, (sizeX - 8) * 0.5f);
        float ry = Math.max(8.0f, (sizeY - 8) * 0.5f);

        for (int y = 3; y < sizeY - 3; y++) {
            float v = (y - cy) / ry; // -1..+1 lateral
            float av = Math.abs(v);
            for (int x = 3; x < sizeX - 3; x++) {
                float u = (x - cx) / rx; // -1 (stern) .. +1 (bow)
                boolean inside = false;

                // 1) Central bulbous Hive carapace belly
                float bu = (u + 0.04f) / 0.62f;
                float bv = v / 0.52f;
                if (bu * bu + bv * bv <= 1.0f) {
                    inside = true;
                }

                // 2) Sweeping lateral carapace bio-fins
                if (!inside && u >= -0.38f && u <= 0.28f) {
                    float finMaxV = 0.78f - Math.abs(u + 0.05f) * 0.85f;
                    if (av <= finMaxV && av >= 0.35f) {
                        inside = true;
                    }
                }

                // 3) Iconic twin curved forward Leviathan mandible horns (+X bow)
                if (!inside && u >= 0.32f && u <= 0.94f) {
                    float t = (u - 0.32f) / 0.62f; // 0 at shoulder, 1 at horn tip
                    float hornCenter = 0.44f - 0.22f * t * t;
                    float hornHalfW = 0.14f * (1.0f - 0.55f * t);
                    if (Math.abs(av - hornCenter) <= hornHalfW) {
                        inside = true;
                    }
                }

                // 4) Central stern tail & twin flanking tail tendrils (-X stern)
                if (!inside && u >= -0.92f && u <= -0.45f) {
                    float t = (-0.45f - u) / 0.47f;
                    if (av <= 0.16f * (1.0f - 0.55f * t)) {
                        inside = true;
                    } else if (u >= -0.82f && Math.abs(av - (0.34f - 0.06f * t)) <= 0.10f * (1.0f - 0.45f * t)) {
                        inside = true;
                    }
                }

                mask[y][x] = inside;
            }
        }
        return mask;
    }

    private static void placeLeviathanAirlock(Ship ship, boolean[][] mask, int sizeX, int sizeY) {
        if (SpaceHaven.library == null) {
            return;
        }
        MultiElement airlockMe = SpaceHaven.library.getMultiElementById(VANILLA_ME_AIRLOCK);
        if (airlockMe == null) {
            return;
        }
        int cx = sizeX / 2;
        // Scan upward from bottom edge near center to find a flat 3-wide hull edge facing open space
        for (int xOff = 0; xOff <= 5; xOff++) {
            int[] xs = (xOff == 0) ? new int[] { cx } : new int[] { cx + xOff, cx - xOff };
            for (int k = 0; k < xs.length; k++) {
                int ax = xs[k];
                if (ax < 4 || ax >= sizeX - 4) {
                    continue;
                }
                for (int ay = 4; ay < sizeY - 4; ay++) {
                    if (mask[ay][ax]
                            && mask[ay][ax - 1]
                            && mask[ay][ax + 1]
                            && mask[ay + 1][ax]
                            && !mask[ay - 1][ax]
                            && !mask[ay - 1][ax - 1]
                            && !mask[ay - 1][ax + 1]) {
                        try {
                            HabitatBuilder.addMultiElement(airlockMe, ax, ay - 1, Enums.Rotation.R180, ship, true);
                            return;
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        }
    }

    private static void applyLeviathanRoofPaint(Ship ship) {
        try {
            ShipRoof roof = ship.getRoof();
            if (roof != null) {
                roof.setCustomPrimaryColor(new Color(ZERG_ROOF_PRIMARY));
                roof.setCustomSecondaryyColor(new Color(ZERG_ROOF_SECONDARY));
                roof.buildRoof();
                roof.redoHullPattern();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void populateLeviathanInterior(Ship ship, boolean sculpted) {
        Environment.GasMap gasMap = ship.getCurrentGasMap();
        byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
        if (hullMap == null) {
            return;
        }

        // 1. Place the central Colmeia Zerg (Hatchery/Hive) in the heart of the Leviathan
        int[] coreTile = ZergSwarmManager.findInteriorWalkableTile(ship, hullMap, true);
        if (coreTile == null) {
            return;
        }
        int hx = coreTile[0];
        int hy = coreTile[1];
        Monster hatchery = ZergSwarmManager.spawnMonsterExact(
                ship, hx, hy, ZergSwarmManager.ZERG_HATCHERY_ID, false, false);
        if (hatchery == null) {
            return;
        }

        // 2. Carpet the Leviathan interior with Zerg Creep + bioluminescent Creep Tumors + Egg Sacs
        int creepTarget = sculpted ? 26 : 16;
        for (int i = 0; i < creepTarget; i++) {
            int propId;
            if (i % 5 == 0) {
                propId = ZergSwarmManager.ME_ZERG_CREEP_TUMOR_ID;
            } else if (i % 6 == 3) {
                propId = ZergSwarmManager.ME_ZERG_EGG_SAC_ID;
            } else {
                propId = ZergSwarmManager.CREEP_FLOOR_IDS[Game.random.nextInt(ZergSwarmManager.CREEP_FLOOR_IDS.length)];
            }
            ZergSwarmManager.spawnZergPropNear(ship, hx, hy, propId, 1, 10);
        }

        // 3. Add exterior Leviathan Dorsal Bio-Sacs (RoofMount) along the roof carapace!
        placeLeviathanRoofBioSacs(ship, hullMap, hx, hy);

        // 4. Spawn 2–3 Tentáculos de Ataque (Spine Crawlers) defending the Hive & corridors!
        int tentacleCount = sculpted ? 3 : 2;
        for (int i = 0; i < tentacleCount; i++) {
            ZergSwarmManager.spawnZergNearTile(
                    ship, hx, hy, ZergSwarmManager.ZERG_TENTACLE_ID, false, false, 3, 7);
        }

        // 5. Spawn the Zerg Swarm castas: Zangões (Drones), Zergnídeos (Zerglings), and Hidraliscas (Hydralisks)!
        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_DRONE_ID, true, false, 1, 4);
        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_DRONE_ID, true, false, 1, 5);

        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_ZERGLING_ID, true, false, 1, 5);
        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_ZERGLING_ID, true, false, 1, 5);
        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_ZERGLING_ID, true, false, 2, 6);

        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_HYDRALISK_ID, true, false, 2, 6);
        ZergSwarmManager.spawnZergNearTile(ship, hx, hy, ZergSwarmManager.ZERG_HYDRALISK_ID, true, false, 2, 7);
    }

    private static void placeLeviathanRoofBioSacs(Ship ship, byte[][] hullMap, int cx, int cy) {
        if (SpaceHaven.library == null) {
            return;
        }
        MultiElement roofSac = SpaceHaven.library.getMultiElementById(ZergSwarmManager.ME_LEVIATHAN_ROOF_SAC_ID);
        if (roofSac == null) {
            return;
        }
        int[][] offsets = new int[][] {
            { 0, 0 }, { -3, 0 }, { 3, 0 }, { 0, -3 }, { 0, 3 }
        };
        boolean placedAny = false;
        for (int i = 0; i < offsets.length; i++) {
            int tx = cx + offsets[i][0];
            int ty = cy + offsets[i][1];
            if (ty >= 2 && ty < hullMap.length - 2 && tx >= 2 && tx < hullMap[ty].length - 2) {
                if (hullMap[ty][tx] != 3 && !ship.isSpace(tx, ty)) {
                    try {
                        HabitatBuilder.addMultiElement(roofSac, tx, ty, Enums.Rotation.R0, ship, true);
                        placedAny = true;
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        if (placedAny) {
            try {
                ship.initWorldElements(true);
            } catch (Throwable ignored) {
            }
        }
    }
}
