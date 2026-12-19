<meta name="google-site-verification" content="vnlMkKE-A9O0y9RNmKMsYMvDradutfetAfqSfI7bpyw" />

# FreeTerraForged
A community driven fork of the Legendary ReTerraForged project for modern minecraft providing heavily customizable overworld terrain generation.
Additional feature contributions are welcomed via forking and raising a merge PR.

### We stand on the shoulders of giants
- Original project https://github.com/TerraForged/TerraForged
- Builds on the substantial post v1.19+ work of Racoonman2 in https://github.com/racoonman2/ReTerraForged
- Finishes the Neoforge port work started by Equalizer32 in https://github.com/equalizer32/NeoTerraForged/tree/1.21.1

### Licensing 
- Continued under the permissive MIT license as per all historic contributions, with the exception of `Erosion.java` which is licensed under the Mozilla Public License 2.0 (MPL-2.0). See [LICENSE](LICENSE) for details.
- The elevation data in `common/src/main/resources/realland` is produced using Copernicus WorldDEM-30 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018 provided under COPERNICUS by the European Union and ESA; all rights reserved. It is not under the MIT license. See [CREDITS](common/src/main/resources/realland/CREDITS.txt).

### Additional Filters: credits
- Elevation of 36 real places: Copernicus DEM GLO-30, https://doi.org/10.5270/ESA-c5d3d65
- The way the filters are grouped, and many of their names, follow the terrain tool World Creator. No code or files of it are used, and this project is not connected with it.
- Works with, but contains nothing of: Still Life, Wythers, Streams Reflowing, Worldgen Accelerator.

***

# Additional Filters
This branch adds a set of terrain tools on top of FreeTerraForged. All of it starts switched off: a preset without these settings gives the same land as before. In the preset editor, open **Additional Filters** in the menu on the left.

**One switch for everything.** Enabled or Disabled at the top of the page. Your settings are kept while it is off. Rivers and glaciers have switches of their own.

### Shape the land
- **Terrain filters**: 65 of them, such as erosion, terraces, canyons, dunes, cliffs, noise and sediment. Set them for each of six climates or for all land, and only for mountains, lowlands, steep or flat ground. Each has its own strength, size and place in the order.
- **Presets for each climate**: ready-made looks that you load with one click. Tick several, and each mountain range takes one of them, so one continent has many kinds of mountains.
- **Real places**: mountain ranges shaped from the real elevation of 36 places, such as the Grand Canyon, the Swiss Alps, Pamir, Zhangjiajie and Iceland. There are 24 made-up lands as well.
- **Live preview**: see a change at once, in 3D or flat, before or after the filters. Rest the mouse on a preset to see it.
- **World Lab** (NeoForge only): change the filters of a world you already play. Land nobody has been near is made again with them.

### Water and ice
- **Finished rivers**: shallow beds, natural banks, side rivers that join facing downstream, and rivers that grow wider on their way. Steep stretches become waterfalls with pools and boulders below them. Tall falls are rare.
- **Glaciers**: valley glaciers on the highest mountains and in arctic cold, with crevasses, ice tunnels, streams on the ice, and a lake and river where they end. Choose how many, how far down and how thick.

### Details of the land
- **Gullies**: run down the mountainsides, with gravel and bare soil where water flows.
- **Rock beds**: tilted layers of rock that suit the climate, in place of the usual strata.
- **Biome borders**: uneven instead of straight, and salt lakes only on level ground. With Still Life installed, forests also stop at the tree line.
- **Land fixes**: no deep pits far inland, lakes in low basins, beaches only by the shore, and a spawn on dry land.

### For mod and pack makers
- **Land add-ons**: another mod can add its own land, biomes and rock through `LandAddon`.
- **Commands**: `/ftf info` tells the climate, terrain, biome and preset where you stand, and `/ftf glacier` finds the nearest glacier.

No other mod is needed. A few details, such as icebergs and some themed biomes, only appear with Still Life, its FreeTerraForged bridge or Wythers.

It is played and tested on NeoForge 1.21.1. It also compiles for Fabric, but has not been played there.

***

# Getting started

### Customize a new world
<img width="856" height="526" alt="image" src="https://github.com/user-attachments/assets/941bc4b1-9334-4c08-9197-9ff729876369" />

---

### Select a preset 
<img width="1579" height="743" alt="image" src="https://github.com/user-attachments/assets/fb9fc15b-dd2c-4970-bc11-b4d873fe6830" />

- Use template settings directly by clicking [Done]
- Customize the selected preset settings by clicking [Edit]
- Manage preset modifications using the right hand menu options.

---

### Customize your world
<img width="2345" height="1244" alt="image" src="https://github.com/user-attachments/assets/93e99f98-da19-4718-a283-3c9f5dee8362" />
<img width="2345" height="1244" alt="image" src="https://github.com/user-attachments/assets/3d033148-aa9c-44c0-bbdb-971aef581267" />

- There are many pages of settings accessible via paging through using [<<] and [>>]
- Click Done to save your edits.
- Click Cancel to abandon your edits.

---

# Bugs
- Any issues encountered should be raised as Github issues with as much supporting documentation as you can provide, ideally latest.log and screenshots at a minimum.
