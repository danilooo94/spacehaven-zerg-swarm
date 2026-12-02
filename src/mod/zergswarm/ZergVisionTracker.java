package mod.zergswarm;

import com.badlogic.gdx.utils.Array;
import fi.bugbyte.spacehaven.stuff.Character;
import fi.bugbyte.spacehaven.stuff.Entity;
import fi.bugbyte.spacehaven.stuff.Monster;
import fi.bugbyte.spacehaven.stuff.Robot;
import fi.bugbyte.spacehaven.world.Environment;
import fi.bugbyte.spacehaven.world.Light;
import fi.bugbyte.spacehaven.world.Ship;
import fi.bugbyte.spacehaven.world.World;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Reveals live interior telemetry around active Zerg Spore Pod invasions and NPC-vs-Zerg battles,
 * while preserving normal fog-of-war on quiet unexplored Leviathans until boarded or launching spores.
 */
public final class ZergVisionTracker {

    private static final Map<Ship, Float> TELEMETRY_TIMERS =
            new WeakHashMap<Ship, Float>();

    private static Field shipL1Field;
    private static Field shipL2Field;
    private static Field shipForceRoofField;

    static {
        try {
            shipL1Field = Ship.class.getDeclaredField("l1");
            shipL1Field.setAccessible(true);
            shipL2Field = Ship.class.getDeclaredField("l2");
            shipL2Field.setAccessible(true);
            shipForceRoofField = Ship.class.getDeclaredField("forceRoof");
            shipForceRoofField.setAccessible(true);
        } catch (Throwable ignored) {
        }
    }

    private ZergVisionTracker() {
    }

    public static void markBioActivityVision(Ship ship, float seconds) {
        if (ship == null || ship.isPlayerShip()) {
            return;
        }
        synchronized (TELEMETRY_TIMERS) {
            Float prev = TELEMETRY_TIMERS.get(ship);
            float best = (prev != null) ? Math.max(prev.floatValue(), seconds) : seconds;
            TELEMETRY_TIMERS.put(ship, Float.valueOf(best));
        }
        refreshVision(ship, 0.0f);
    }

    public static void refreshVision(Ship ship, float dt) {
        if (ship == null || ship.isPlayerShip()) {
            return;
        }
        try {
            boolean hasTimedWindow = false;
            synchronized (TELEMETRY_TIMERS) {
                Float remObj = TELEMETRY_TIMERS.get(ship);
                if (remObj != null) {
                    float rem = remObj.floatValue() - dt;
                    if (rem > 0.0f) {
                        TELEMETRY_TIMERS.put(ship, Float.valueOf(rem));
                        hasTimedWindow = true;
                    } else {
                        TELEMETRY_TIMERS.remove(ship);
                    }
                }
            }

            Array<Monster> monsters = ship.getMonsters();
            if (monsters == null || monsters.size == 0) {
                return;
            }

            boolean hasAnyZerg = false;
            for (int i = 0; i < monsters.size; i++) {
                Monster m = monsters.get(i);
                if (m != null && m.isAlive() && ZergSwarmManager.isZergEntityId(m.getLibraryEntityId())) {
                    hasAnyZerg = true;
                    break;
                }
            }
            if (!hasAnyZerg) {
                return;
            }

            boolean isNpcBattle = !ship.isDerelict()
                    && ship.getCharacters() != null
                    && ship.getCharacters().size > 0;
            if (!hasTimedWindow && !isNpcBattle) {
                return;
            }

            if (ship.isForceRoof() && shipForceRoofField != null) {
                shipForceRoofField.setBoolean(ship, false);
                ship.setWallMode(World.WallMode.Small, false);
            }

            byte[][] fogCurrent = getFogGrid(ship.getCurrentLightMap());
            byte[][] fogL1 = (shipL1Field != null)
                    ? getFogGrid((Light.LightMap) shipL1Field.get(ship))
                    : null;
            byte[][] fogL2 = (shipL2Field != null)
                    ? getFogGrid((Light.LightMap) shipL2Field.get(ship))
                    : null;
            Environment.GasMap gasMap = ship.getCurrentGasMap();
            byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;

            for (int i = 0; i < monsters.size; i++) {
                Monster m = monsters.get(i);
                if (m == null || !m.isAlive()) {
                    continue;
                }
                int cid = m.getLibraryEntityId();
                if (ZergSwarmManager.isZergEntityId(cid)) {
                    int rad = (cid == ZergSwarmManager.ZERG_HATCHERY_ID) ? 8 : 5;
                    revealCircle(fogCurrent, fogL1, fogL2, hullMap, m.getGridX(), m.getGridY(), rad);
                    Entity.EntityWorldElement wa = m.getWa();
                    if (wa != null) {
                        wa.setDrawEntityFromWa(true);
                    }
                }
            }

            Array<Character> chars = ship.getCharacters();
            if (chars != null) {
                for (int i = 0; i < chars.size; i++) {
                    Character c = chars.get(i);
                    if (c != null && isTileRevealed(fogCurrent, fogL1, c.getGridX(), c.getGridY())) {
                        Entity.EntityWorldElement wa = c.getWa();
                        if (wa != null) {
                            wa.setDrawEntityFromWa(true);
                        }
                    }
                }
            }

            Array<Robot> robots = ship.getRobots();
            if (robots != null) {
                for (int i = 0; i < robots.size; i++) {
                    Robot r = robots.get(i);
                    if (r != null && isTileRevealed(fogCurrent, fogL1, r.getGridX(), r.getGridY())) {
                        Entity.EntityWorldElement wa = r.getWa();
                        if (wa != null) {
                            wa.setDrawEntityFromWa(true);
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static byte[][] getFogGrid(Light.LightMap lm) {
        return (lm != null) ? lm.fogOfWar : null;
    }

    private static boolean isTileRevealed(byte[][] fogA, byte[][] fogB, int gx, int gy) {
        byte[][] grid = (fogA != null) ? fogA : fogB;
        if (grid == null || gy < 0 || gy >= grid.length || gx < 0 || gx >= grid[gy].length) {
            return false;
        }
        return (grid[gy][gx] & 0xFF) >= 30;
    }

    private static void revealCircle(
            byte[][] fogCurrent,
            byte[][] fogL1,
            byte[][] fogL2,
            byte[][] hullMap,
            int cx,
            int cy,
            int radius) {
        int r2 = radius * radius;
        for (int dy = -radius; dy <= radius; dy++) {
            int ty = cy + dy;
            if (hullMap != null && (ty < 0 || ty >= hullMap.length)) {
                continue;
            }
            for (int dx = -radius; dx <= radius; dx++) {
                int tx = cx + dx;
                if (hullMap != null && (tx < 0 || tx >= hullMap[ty].length)) {
                    continue;
                }
                int d2 = dx * dx + dy * dy;
                if (d2 <= r2 && (hullMap == null || hullMap[ty][tx] != 3 || d2 <= 4)) {
                    setFogByte(fogCurrent, tx, ty);
                    if (fogL1 != fogCurrent) {
                        setFogByte(fogL1, tx, ty);
                    }
                    if (fogL2 != fogCurrent && fogL2 != fogL1) {
                        setFogByte(fogL2, tx, ty);
                    }
                }
            }
        }
    }

    private static void setFogByte(byte[][] fog, int tx, int ty) {
        if (fog != null && ty >= 0 && ty < fog.length && tx >= 0 && tx < fog[ty].length) {
            fog[ty][tx] = -1;
        }
    }
}
