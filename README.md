# Zerg Swarm: Leviathan & Hive — Space Haven Mod (`v1.0.0`)

![Zerg Swarm Leviathan & Hive Preview](preview.png)

Standalone alien bio-swarm faction mod (`modid=928000`) for **Space Haven (`1.0.4`)** powered by **Space Haven Mod Loader (`0.12.5+`)** and **AspectJ Load-Time Weaving**.

Introduces a StarCraft-inspired **Zerg Swarm** race into Space Haven, featuring **organically sculpted Zerg Leviathan bio-ships**, bioluminescent **Zerg Creep**, living **Hives**, rooted **Spine Crawlers**, and full swarm castes (**Drones**, **Zerglings**, and **Hydralisks**).

---

## Key Features

| Feature | Details |
|---|---|
| **Organic Leviathan Bio-Ships** | Unexplored Derelicts can be dynamically sculpted into the organic silhouette of a **Zerg Leviathan** — bulbous central carapace, twin curved frontal mandibles, lateral fins, tail tendrils, violet/magenta roof plating, **Bioluminescent Dorsal Sacs (`mid=928045`)**, and a guaranteed shuttle docking airlock for boarding. |
| **Bioluminescent Creep & Tumors** | Leviathan interiors are carpeted in living **Zerg Creep (`mid=928040`–`928043`)** and **Creep Tumors** that illuminate compartments in eerie purple bioluminescence even without electrical power. |
| **5 Swarm Structures & Castes** | • **Zerg Hive (`cid=928014`, ~420 HP):** Organic core that spreads Creep, spawns **Drones**, **Zerglings** (in pairs!), and **Hydralisks**, and launches **Leviathan Spore Pods** across space at other ships.<br>• **Spine Crawler (`cid=928015`, ~230 HP):** Rooted bio-turret on Creep impaling boarders at range with venomous bone spines.<br>• **Zerg Drone (`cid=928013`, ~110 HP):** Swarm worker spreading Creep and able to **metamorphose into new Spine Crawlers** to fortify the Hive.<br>• **Zergling (`cid=928011`, ~95 HP):** Fast pack predator with predatory **Dash** leap and rending claws.<br>• **Hydralisk (`cid=928012`, ~195 HP):** Serpentine bio-artillery firing bursts of **Acid Spines** (zero hull breaches) inflicting **Zerg Acid Venom**. |
| **Cross-Ship Spore Pod Bombardment & Loot** | Living Leviathans periodically launch visible **Spore Pods** across the sector toward other vessels to spread the Swarm. Eliminating Zerg units and Hives drops **Biomass, Monster Meat, and Mutagenic Crystals**. |

---

## Installation (Plug & Play)

1. Ensure **[Space Haven Mod Loader `v0.12.5+`](https://github.com/CyanBlob/spacehaven-modloader)** (with AspectJ weaving support) is installed for Space Haven `1.0.4`.
2. Copy the [`mod/`](mod/) folder from this repository into your Space Haven `mods` directory and rename it to `ZergSwarm`:
   ```text
   SpaceHaven/
   └── mods/
       └── ZergSwarm/
           ├── info.xml
           ├── ZergSwarm.jar
           ├── preview.png
           ├── library/
           ├── patches/
           └── textures/
   ```
3. Launch Space Haven via the Mod Loader and enable **Zerg Swarm: Leviathan & Colmeia**.

---

## Building & Installing from Source (Windows / PowerShell)

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\build_and_install.ps1
```

---

## Mod Configuration (`info.xml` / Mod Loader UI)

- `{ConvertAlienDerelictToLeviathanChance}` — % of Alien Derelicts sculpted into a Zerg Leviathan *(Default: `42`)*
- `{EmptyDerelictToLeviathanChance}` — % of unexplored empty Derelicts sculpted into a Zerg Leviathan *(Default: `34`)*
- `{SculptLeviathanHull}` — Sculpt the Derelict hull into the organic Zerg Leviathan silhouette (`1` = Yes, `0` = Keep original hull; *Default: `1`*)
- `{MaxZergUnitsPerHive}` — Maximum simultaneous Zerglings/Hydralisks/Drones per Hive *(Default: `10`)*
- `{MaxTentaclesPerShip}` — Maximum Spine Crawlers per ship *(Default: `5`)*
- `{EnableDroneMorphToTentacle}` — Allow Drones to morph into new Spine Crawlers on Creep (`1` = Yes, `0` = No; *Default: `1`*)
- `{EnableRangedBioAttacks}` — Enable ranged Acid Spine volleys for Hydralisks and Spine Crawlers (`1` = Yes, `0` = No; *Default: `1`*)
- `{LeviathanSporePodIntervalSec}` — Average interval (seconds) for a Leviathan/Hive to launch a Spore Pod at another ship (`0` = Disable; *Default: `165`*)
- `{AllowSporePodsToPlayerShip}` — Allow Leviathans to launch Spore Pods at the player's ship (`1` = Yes, `0` = No; *Default: `1`*)
- `{PlayerShipSporeWeight}` — % chance a Spore Pod targets the player's ship when allowed *(Default: `6`)*
- `{EnableZergLootDrops}` — Drop Biomass, Meat, and Mutagenic Crystals when eliminating Zerg units and Hives *(Default: `1`)*

---

## Technical Architecture

- **`src/mod/zergswarm/LeviathanShipBuilder.java`** — Procedural organic hull sculptor that reshapes Derelict grids into the Zerg Leviathan silhouette with mandibles, fins, tail tendrils, dorsal sacs, Creep carpeting, and a guaranteed boarding airlock.
- **`src/mod/zergswarm/ZergSwarmAspect.java`** — AspectJ weaving hooks integrating Zerg unit AI, Zergling leaps, ranged Acid Spines, Drone-to-Spine-Crawler metamorphosis, and Spore Pod launches.
- **`src/mod/zergswarm/ZergSwarmManager.java`** — Swarm director managing Hive spawning, Creep expansion, unit caps, and cross-ship Spore Pod bombardment.
- **`src/mod/zergswarm/ZergVisionTracker.java`** — Real-time interior vision tracker for active Leviathan bio-ships.
- **`src/mod/zergswarm/ZergSwarmConfig.java`** — Runtime configuration loader for `info.xml` Mod Loader parameters.
