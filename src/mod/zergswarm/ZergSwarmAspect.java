package mod.zergswarm;

import fi.bugbyte.spacehaven.HavenMusic;
import fi.bugbyte.spacehaven.ai.MonsterAI;
import fi.bugbyte.spacehaven.gui.GUI;
import fi.bugbyte.spacehaven.stuff.Entity;
import fi.bugbyte.spacehaven.stuff.Explosion;
import fi.bugbyte.spacehaven.stuff.ExplosionHelper;
import fi.bugbyte.spacehaven.stuff.Monster;
import fi.bugbyte.spacehaven.world.Environment;
import fi.bugbyte.spacehaven.world.Ship;
import fi.bugbyte.spacehaven.world.TopSpace;
import fi.bugbyte.spacehaven.world.World;
import fi.bugbyte.spacehaven.world.elements.Effect;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.After;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;

/**
 * AspectJ Load-Time Weaving hooks for Zerg Swarm: Leviathan & Colmeia (modid=928000):
 * 1) Explosion.canExplodeOn(int, int): Non-destructive arrival of Leviathan Spore Pods (id=928030).
 * 2) Ship.update(float): Leviathan conversion, Hydralisk ranged acid spines, and Drone Creep/Morph AI.
 * 3) MonsterAI$HiveAI.update(float): Custom Colmeia Zerg (928014) & Tentáculo de Ataque (928015) AI.
 * 4) MonsterAI$Monster2AI.findCocoonTarget / findCarryCocoonTarget: Prevents alien cocooning on Zerglings.
 * 5) Monster+.draw(..): Ensures shader is initialized on loaded savegames.
 * 6) Monster.died(): Spawns Zerg Biomass & Mutagen loot drops.
 */
@Aspect
public class ZergSwarmAspect {

    private static final Set<Object> ARRIVED_SPORE_PODS =
            Collections.newSetFromMap(new WeakHashMap<Object, Boolean>());

    private static Field explosionDataField;
    private static Field topSpaceField;
    private static Field levelCounterField;
    private static Field addHullAudioField;

    static {
        try {
            explosionDataField = Explosion.class.getDeclaredField("explosionData");
            explosionDataField.setAccessible(true);
            topSpaceField = Explosion.class.getDeclaredField("topSpace");
            topSpaceField.setAccessible(true);
            levelCounterField = Explosion.class.getDeclaredField("levelCounter");
            levelCounterField.setAccessible(true);
            addHullAudioField = Explosion.class.getDeclaredField("addHullAudio");
            addHullAudioField.setAccessible(true);
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Explosion reflection init warning: " + t);
        }
    }

    @Around(
        value = "execution(int fi.bugbyte.spacehaven.stuff.Explosion.canExplodeOn(int, int))",
        argNames = "pjp"
    )
    public int onSporePodCanExplodeOn(ProceedingJoinPoint pjp) throws Throwable {
        Object expInstance = pjp.getThis();
        if (expInstance == null || explosionDataField == null || topSpaceField == null) {
            return ((Integer) pjp.proceed()).intValue();
        }

        ExplosionHelper.AbsExplosion expData;
        TopSpace topSpace;
        try {
            expData = (ExplosionHelper.AbsExplosion) explosionDataField.get(expInstance);
            if (expData == null || expData.getId() != ZergSwarmManager.EXP_LEVIATHAN_SPORE_POD_ID) {
                return ((Integer) pjp.proceed()).intValue();
            }
            topSpace = (TopSpace) topSpaceField.get(expInstance);
            if (topSpace == null) {
                return ((Integer) pjp.proceed()).intValue();
            }
        } catch (Throwable ignored) {
            return ((Integer) pjp.proceed()).intValue();
        }

        try {
            Object[] args = pjp.getArgs();
            int worldGx = ((Number) args[0]).intValue();
            int worldGy = ((Number) args[1]).intValue();
            World world = topSpace.getWorld();
            if (world == null) {
                return 1;
            }
            Ship targetShip = GUI.getShip(worldGx, worldGy, world.getShips());
            if (targetShip == null) {
                return 1;
            }

            int sx = worldGx - targetShip.getShipGridX();
            int sy = worldGy - targetShip.getShipGridY();
            Environment.GasMap gasMap = targetShip.getCurrentGasMap();
            byte[][] hullMap = (gasMap != null) ? gasMap.getHullMap() : null;
            if (hullMap == null || sy < 0 || sy >= hullMap.length || sx < 0 || sx >= hullMap[sy].length) {
                return 1;
            }
            if (hullMap[sy][sx] == 3) {
                return 1;
            }

            int levelIdx = (levelCounterField != null) ? levelCounterField.getInt(expInstance) : 0;
            ExplosionHelper.AbsExplosionLevel absLevel = expData.getLevel(levelIdx);
            if (absLevel instanceof ExplosionHelper.RoofExplosionLevel) {
                ExplosionHelper.RoofExplosionLevel rl = (ExplosionHelper.RoofExplosionLevel) absLevel;
                if (rl.roofExpPackage != null && rl.roofExpPackage.getRoof() != null) {
                    ExplosionHelper.RoofExplosionPackage pkg = rl.roofExpPackage.getRoof();
                    if (pkg.hull != null && pkg.hull.getEffect() != null) {
                        Effect fx = pkg.hull.getEffect();
                        fx.add(topSpace, worldGx, worldGy);
                    }
                    if (addHullAudioField != null && addHullAudioField.getBoolean(expInstance)) {
                        addHullAudioField.setBoolean(expInstance, false);
                        if (HavenMusic.instance != null && pkg.hullAudio != null) {
                            HavenMusic.instance.playWorldAudio(pkg.hullAudio, (float) worldGx, (float) worldGy);
                        }
                    }
                }
            }

            boolean firstTrigger;
            synchronized (ARRIVED_SPORE_PODS) {
                firstTrigger = ARRIVED_SPORE_PODS.add(expInstance);
            }
            if (firstTrigger) {
                ZergSwarmManager.deliverLeviathanSporePod(targetShip, sx, sy);
            }
            return 2;
        } catch (Throwable t) {
            System.err.println("[ZergSwarm] Error delivering Leviathan Spore Pod: " + t);
            return 2;
        }
    }

    @After(
        value = "execution(void fi.bugbyte.spacehaven.world.Ship.update(float))",
        argNames = "jp"
    )
    public void onAfterShipUpdate(JoinPoint jp) {
        Object self = jp.getThis();
        if (!(self instanceof Ship)) {
            return;
        }
        float dt = 0.0f;
        Object[] args = jp.getArgs();
        if (args != null && args.length > 0 && args[0] instanceof Number) {
            dt = ((Number) args[0]).floatValue();
        }
        ZergSwarmManager.onAfterShipUpdate((Ship) self, dt);
    }

    @Around(
        value = "execution(void fi.bugbyte.spacehaven.ai.MonsterAI$HiveAI.update(float))",
        argNames = "pjp"
    )
    public Object onHiveAiUpdate(ProceedingJoinPoint pjp) throws Throwable {
        Object self = pjp.getThis();
        if (self instanceof MonsterAI.HiveAI) {
            MonsterAI.HiveAI hiveAi = (MonsterAI.HiveAI) self;
            Entity ent = hiveAi.getEntity();
            if (ent instanceof Monster) {
                int cid = ent.getLibraryEntityId();
                if (cid == ZergSwarmManager.ZERG_HATCHERY_ID || cid == ZergSwarmManager.ZERG_TENTACLE_ID) {
                    float dt = 0.0f;
                    Object[] args = pjp.getArgs();
                    if (args != null && args.length > 0 && args[0] instanceof Number) {
                        dt = ((Number) args[0]).floatValue();
                    }
                    if (cid == ZergSwarmManager.ZERG_HATCHERY_ID) {
                        ZergSwarmManager.updateZergHatchery(hiveAi, (Monster) ent, hiveAi.getShip(), dt);
                    } else {
                        ZergSwarmManager.updateSpineTentacle(hiveAi, (Monster) ent, hiveAi.getShip(), dt);
                    }
                    return null;
                }
            }
        }
        return pjp.proceed();
    }

    @Around(
        value = "execution(void fi.bugbyte.spacehaven.ai.MonsterAI$Monster2AI.findCocoonTarget())"
              + " || execution(void fi.bugbyte.spacehaven.ai.MonsterAI$Monster2AI.findCarryCocoonTarget())",
        argNames = "pjp"
    )
    public Object onMonster2FindCocoon(ProceedingJoinPoint pjp) throws Throwable {
        Object self = pjp.getThis();
        if (self instanceof MonsterAI.Monster2AI) {
            Entity ent = ((MonsterAI.Monster2AI) self).getEntity();
            if (ent instanceof Monster
                    && ZergSwarmManager.isZergMobileUnitId(ent.getLibraryEntityId())) {
                return null;
            }
        }
        return pjp.proceed();
    }

    @Before(
        value = "execution(void fi.bugbyte.spacehaven.stuff.Monster+.draw(..))",
        argNames = "jp"
    )
    public void onBeforeMonsterDraw(JoinPoint jp) {
        Object self = jp.getThis();
        if (self instanceof Monster) {
            ZergSwarmManager.ensureMonsterShaderReady((Monster) self);
        }
    }

    @Before(
        value = "execution(void fi.bugbyte.spacehaven.stuff.Monster.died())",
        argNames = "jp"
    )
    public void onBeforeMonsterDied(JoinPoint jp) {
        Object self = jp.getThis();
        if (self instanceof Monster) {
            ZergSwarmManager.onBeforeMonsterDied((Monster) self);
        }
    }
}
