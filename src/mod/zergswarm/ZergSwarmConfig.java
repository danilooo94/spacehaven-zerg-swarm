package mod.zergswarm;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runtime configuration reader for Zerg Swarm: Leviathan & Colmeia (modid=928000).
 */
public final class ZergSwarmConfig {

    private static boolean loaded = false;

    private static int convertAlienDerelictToLeviathanChance = 42;
    private static int emptyDerelictToLeviathanChance = 34;
    private static boolean sculptLeviathanHull = true;
    private static int maxZergUnitsPerHive = 10;
    private static int maxTentaclesPerShip = 5;

    private static boolean enableDroneMorphToTentacle = true;
    private static boolean enableRangedBioAttacks = true;
    private static float leviathanSporePodIntervalSec = 165.0f;
    private static boolean allowSporePodsToPlayerShip = true;
    private static int playerShipSporeWeight = 6;
    private static boolean enableZergLootDrops = true;

    private ZergSwarmConfig() {
    }

    public static synchronized void ensureLoaded() {
        if (loaded) {
            return;
        }
        loaded = true;
        try {
            File[] candidates = new File[] {
                new File("mods/ZergSwarm/info.xml"),
                new File("mods/spacehaven-zerg-swarm/info.xml")
            };
            for (int i = 0; i < candidates.length; i++) {
                File f = candidates[i];
                if (f.isFile()) {
                    parseInfoXml(f);
                    break;
                }
            }
        } catch (Throwable ignored) {
            // Keep safe defaults
        }
    }

    private static void parseInfoXml(File file) throws Exception {
        StringBuilder sb = new StringBuilder();
        BufferedReader br = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8));
        try {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } finally {
            br.close();
        }
        String xml = sb.toString();

        convertAlienDerelictToLeviathanChance = clampInt(
                Math.round(readFloatVar(xml, "{ConvertAlienDerelictToLeviathanChance}", 42.0f)), 0, 100);
        emptyDerelictToLeviathanChance = clampInt(
                Math.round(readFloatVar(xml, "{EmptyDerelictToLeviathanChance}", 34.0f)), 0, 100);
        sculptLeviathanHull =
                Math.round(readFloatVar(xml, "{SculptLeviathanHull}", 1.0f)) != 0;
        maxZergUnitsPerHive = clampInt(
                Math.round(readFloatVar(xml, "{MaxZergUnitsPerHive}", 10.0f)), 2, 28);
        maxTentaclesPerShip = clampInt(
                Math.round(readFloatVar(xml, "{MaxTentaclesPerShip}", 5.0f)), 1, 14);

        enableDroneMorphToTentacle =
                Math.round(readFloatVar(xml, "{EnableDroneMorphToTentacle}", 1.0f)) != 0;
        enableRangedBioAttacks =
                Math.round(readFloatVar(xml, "{EnableRangedBioAttacks}", 1.0f)) != 0;

        float sporeSec = readFloatVar(xml, "{LeviathanSporePodIntervalSec}", 165.0f);
        leviathanSporePodIntervalSec = (sporeSec <= 0.0f) ? 0.0f : Math.max(30.0f, Math.min(900.0f, sporeSec));

        allowSporePodsToPlayerShip =
                Math.round(readFloatVar(xml, "{AllowSporePodsToPlayerShip}", 1.0f)) != 0;
        playerShipSporeWeight = clampInt(
                Math.round(readFloatVar(xml, "{PlayerShipSporeWeight}", 6.0f)), 0, 100);
        enableZergLootDrops =
                Math.round(readFloatVar(xml, "{EnableZergLootDrops}", 1.0f)) != 0;
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float readFloatVar(String xml, String varName, float fallback) {
        Pattern p1 = Pattern.compile(
                "<var[^>]*name=\"" + Pattern.quote(varName) + "\"[^>]*value=\"([^\"]+)\"",
                Pattern.CASE_INSENSITIVE);
        Matcher m1 = p1.matcher(xml);
        if (m1.find()) {
            try {
                return Float.parseFloat(m1.group(1).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        Pattern p2 = Pattern.compile(
                "<var[^>]*value=\"([^\"]+)\"[^>]*name=\"" + Pattern.quote(varName) + "\"",
                Pattern.CASE_INSENSITIVE);
        Matcher m2 = p2.matcher(xml);
        if (m2.find()) {
            try {
                return Float.parseFloat(m2.group(1).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    public static int getConvertAlienDerelictToLeviathanChance() {
        ensureLoaded();
        return convertAlienDerelictToLeviathanChance;
    }

    public static int getEmptyDerelictToLeviathanChance() {
        ensureLoaded();
        return emptyDerelictToLeviathanChance;
    }

    public static boolean isSculptLeviathanHull() {
        ensureLoaded();
        return sculptLeviathanHull;
    }

    public static int getMaxZergUnitsPerHive() {
        ensureLoaded();
        return maxZergUnitsPerHive;
    }

    public static int getMaxTentaclesPerShip() {
        ensureLoaded();
        return maxTentaclesPerShip;
    }

    public static boolean isEnableDroneMorphToTentacle() {
        ensureLoaded();
        return enableDroneMorphToTentacle;
    }

    public static boolean isEnableRangedBioAttacks() {
        ensureLoaded();
        return enableRangedBioAttacks;
    }

    public static float getLeviathanSporePodIntervalSec() {
        ensureLoaded();
        return leviathanSporePodIntervalSec;
    }

    public static boolean isAllowSporePodsToPlayerShip() {
        ensureLoaded();
        return allowSporePodsToPlayerShip;
    }

    public static int getPlayerShipSporeWeight() {
        ensureLoaded();
        return playerShipSporeWeight;
    }

    public static boolean isEnableZergLootDrops() {
        ensureLoaded();
        return enableZergLootDrops;
    }
}
