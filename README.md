# Zerg Swarm: Leviathan & Colmeia (`Enxame Zerg`)

Mod para **Space Haven (1.0.4+)** que adiciona uma raça alienígena inspirada nos **Zergs de StarCraft** (`modid=928000`), com naves orgânicas próprias baseadas no **Leviatã**, **Colmeias Zerg**, **Tentáculos de Ataque (Spine Crawlers)**, **Zangões (Drones)**, **Zergnídeos (Zerglings)** e **Hidraliscas (Hydralisks)**.

## Naves Orgânicas — Leviatã Zerg
- Derelicts inexplorados podem ser esculpidos no formato orgânico do **Leviatã Zerg**: carapaça central bulbosa, duas mandíbulas frontais curvadas, barbatanas laterais, tentáculos de cauda, pintura de teto violeta/magenta, **Sacos Dorsais Bioluminescentes (`mid=928045`)** no teto exterior e comporta de acoplagem garantida para abordagem por ônibus espaciais.
- O interior é coberto por **Creep Zerg** (`mid=928040`–`928043`) e **Nodos Bioluminescentes (Creep Tumors)** que iluminam os compartimentos em luz púrpura mesmo sem eletricidade.

## Unidades & Estruturas Básicas
1. **Colmeia Zerg (`cid=928014`)**: Núcleo orgânico (~420 HP) que espalha Creep, gera **Zangões**, **Zergnídeos** (em pares!) e **Hidraliscas**, e dispara **Sacos de Esporos do Leviatã** pelo espaço contra outras naves do setor.
2. **Tentáculo de Ataque / Spine Crawler (`cid=928015`)**: Bio-torreta enraizada no Creep (~230 HP) que empala invasores à distância com rajadas de espinhos ósseos venenosos.
3. **Zangão / Zerg Drone (`cid=928013`)**: Operário voador/rastejante (~110 HP) que espalha Creep pelos corredores e pode **se metamorfosear em novos Tentáculos de Ataque** para fortalecer a Colmeia.
4. **Zergnídeo / Zergling (`cid=928011`)**: Predador veloz de matilha (~95 HP) com salto predatório (*Dash*) e garras dilacerantes.
5. **Hidralisca / Hydralisk (`cid=928012`)**: Artilharia biológica serpentina (~195 HP) que dispara rajadas de **Espinhos Ácidos** (sem abrir brechas no casco) causando **Veneno Ácido Zerg**.

## Compilação e Instalação

```powershell
powershell -ExecutionPolicy Bypass -File .\build_and_install.ps1
```
