<meta name="google-site-verification" content="vnlMkKE-A9O0y9RNmKMsYMvDradutfetAfqSfI7bpyw" />

# FreeTerraForged: Wild Filters
A fork of [FreeTerraForged](https://github.com/ETcodehome/FreeTerraForged) for Minecraft 1.21.1 that adds terrain filters, real mountain shapes, finished rivers and glaciers.
Please note that this project makes use of AI code due to various QOL and saving me headaches, TYVM. 

<img src="docs/images/mesas.jpg" alt="Mesas and a winding river in a desert" width="800">

<img src="docs/images/river.jpg" alt="A stream with waterfalls in an autumn forest" width="397"> <img src="docs/images/glacier.jpg" alt="A valley glacier with its lake and river" width="397">

<sub>Pictures taken with shaders and biome mods, which are not part of this mod.</sub>

# Additional Filters
This branch adds a set of terrain tools on top of FreeTerraForged. All of it starts switched off: a preset without these settings gives the same land as before. In the preset editor, open **Additional Filters** in the menu on the left.

**One switch for everything.** Enabled or Disabled at the top of the page. Your settings are kept while it is off. Rivers and glaciers have switches of their own.

### Shape the land
- **Terrain filters**: 65 of them, such as erosion, terraces, canyons, dunes, cliffs, noise and sediment. Set them for each of six climates or for all land, and only for mountains, lowlands, steep or flat ground. Each has its own strength, size and place in the order.
- **Presets for each climate**: ready-made looks that you load with one click. Tick several, and each mountain range takes one of them, so one continent has many kinds of mountains.
- **Real places**: mountain ranges shaped from the real elevation of 36 places, such as the Grand Canyon, the Swiss Alps, Pamir, Zhangjiajie and Iceland. There are 24 made-up lands as well. Elevation data: Copernicus DEM, see [Credits](#credits).
- **Two kinds of continents**: FreeTerraForged's own Uplift continents, or the Multi Improved ones these filters were made with. Choose on the World page.
- **Live preview**: see a change at once, in 3D or flat, before or after the filters. Rest the mouse on a preset to see it.
- **World Lab** (NeoForge only): change the filters of a world you already play. Land nobody has been near is made again with them.

### Water and ice
- **Finished rivers**: shallow beds, natural banks, side rivers that join facing downstream, and rivers that grow wider on their way. Steep slopes become waterfalls with pools and boulders below them: the steeper the slope, the taller the fall, up to about 30 blocks. The valley below a fall takes the shape and the ground of the land round it.
- **Kinds of waterfalls**: some falls are divided by rock into two or three streams, which may go over one after the other and may run on round a long island before they meet, and wider rivers may be worn back to a horseshoe, as at Niagara. Very rarely a thin stream drops over a great cliff in one fall of 50 blocks and more, as at Angel Falls. Most falls tip over their edge in a few growing steps and run out over ledges at the foot. The higher the mountains, the taller the falls. Rocks lie at the foot of the great ones, and wet stone by rivers and falls is mossy here and there, most of all in rainforest.
- **Islands**: islands of about 300 blocks and more have streams of their own, and lakes where the land holds the water.
- **River current**: FreeTerraForged's rivers already move boats. Now they carry players, animals and dropped items too. You can switch it off with **Flow Pushes Swimmers** on the River page.
- **Glaciers**: valley glaciers on the highest mountains and in arctic cold, with crevasses, ice tunnels, streams on the ice, and a lake and river where they end. Choose how many, how far down and how thick.

### Details of the land
- **Gullies**: run down the mountainsides, with gravel and bare soil where water flows.
- **Rock beds**: tilted layers of rock that suit the climate, in place of the usual strata.
- **Biome borders**: uneven instead of straight, and salt lakes only on level ground. With Still Life installed, forests also stop at the tree line.
- **Land fixes**: no deep pits far inland, lakes in low basins, beaches only by the shore, and a spawn on dry land.
- **Trees on land**: no tree grows in a river or lake, except in wetlands such as mangroves and swamps.
- **Structures**: village houses that would hang over a slope are left out, pyramids and ruins stay out of villages, and ocean monuments stay under water.
- **Faster start**: strongholds are looked for in the background, at the same places as before. With Streams Reflowing, the finished land it plans its streams on is kept packed in memory instead of being made again.

### For mod and pack makers
- **Land add-ons**: another mod can add its own land, biomes and rock through `LandAddon`. `/ftf locate biome` finds an add-on's biomes, looking only where the add-on says they can be.
- **Commands**: `/ftf info` tells the climate, terrain, biome and preset where you stand, and `/ftf glacier` finds the nearest glacier. `/ftf waterfall` finds the nearest waterfall, `/ftf waterfall tall` one over a great cliff, `/ftf waterfall split` a divided one, and `/ftf waterfall horseshoe` a horseshoe. A land add-on with a name gets a command too. Ask again and each goes on to the next one.

No other mod is needed. A few details, such as icebergs and some themed biomes, only appear with Still Life, its FreeTerraForged bridge or Wythers.

It is played and tested on NeoForge 1.21.1. It also compiles for Fabric, but has not been played there.

***

# Additional Filters: guide

Contents: [Switch it on](#switch-it-on) · [Use a ready-made preset](#use-a-ready-made-preset) · [Make your own preset](#make-your-own-preset) · [Three examples](#three-examples-to-copy) · [Share a preset](#share-a-preset) · [Settings of a filter](#the-settings-of-a-filter) · [All 65 filters](#all-65-filters) · [Real places](#real-places) · [The World tab](#the-world-tab) · [Change an existing world](#change-a-world-you-already-play)

Two things are called a preset. A **world preset** holds every setting of a world and is chosen on the first page. A **filter preset** holds the filters for one climate and one kind of ground. This guide is about filter presets.

### Switch it on
1. Create a new world, choose FreeTerraForged and open its settings (see [Getting started](#getting-started)).
2. Pick a world preset and click **Edit**.
3. Open **Additional Filters** in the menu on the left.
4. Click the button at the top until it says **Enabled**. If nothing is set yet, this also switches on gullies, rock beds, biome borders and land fixes. You can switch those off in the **World** tab.

The page works from top to bottom. The pictures of the menu in this guide are drawn by the mod's own menu code, so colours and sizes can differ a little in the game.

<img src="docs/images/menu-page.png" alt="The Additional Filters page: switch, climates, ground, filter tabs and the preview" width="800">

| Part | What you choose |
|---|---|
| **Climates** | All Land, Cold Dry, Cold Wet, Temp Dry, Temp Wet, Hot Dry or Hot Wet. Filters for All Land run together with those of the climate. |
| **Where** | Everywhere, Mountains, Lowlands, Steep or Flat ground |
| **Filters** | The filters for that climate and ground, in tabs |
| **Tools** | Save as preset, copy to another climate, randomize, clear |
| **Presets** | Ready-made presets and your own |

The preview is on the right. Its buttons choose the sample land (Map, Mountains, Lowlands, Steep, Flat, Coast), its width (100 to 2000 blocks), height or material colours, the side you look from, before or after, and 3D or flat. With **Changes** on, raised land is orange and lowered land is blue. Drag the Map to look somewhere else.

### Use a ready-made preset
<img src="docs/images/menu-presets.png" alt="The list of presets, with Swiss Alps, Norway fjords and Iceland highlands ticked" width="800">

1. Choose a climate and a kind of ground, for example **Cold Wet** and **Mountains**.
2. Scroll down to **Presets** and open the list.
3. Rest the mouse on a preset to see it in the preview.
4. **Tick** it to let worlds use it, or **click its name** to load it into the filters above, where you can change it. **Undo load** brings back what was there.

- **Several ticked**: each mountain range takes one of them. Tick Swiss Alps, Norway fjords and Iceland highlands, and a cold, wet continent has all three.
- **One ticked**: the whole climate uses it on that kind of ground.
- **None ticked**: worlds use the filters set above the list.

A ticked preset is used *instead of* the filters above it. For All Land, presets can only be loaded, not ticked.

### Make your own preset
1. Choose the climate and the kind of ground.
2. Open a filter tab, such as **Terrace**, and tick a filter. It starts at half strength, and its settings open.
3. Click one of the ready-made versions at the top of the settings, or move the sliders.

   <img src="docs/images/menu-filter.png" alt="The Irregular terrace filter opened, with its ready-made versions and sliders" width="740">

4. Add more filters. The **Active** tab lists them in the order they run. There you can move them up or down, pause them or take them out.
5. Under **Tools**, click **Save as preset**, type a name and click **Save**. The preset is now in the list and already ticked.

   <img src="docs/images/menu-save.png" alt="Three active filters, and Save as preset opened with a name typed in" width="740">

6. Finish with **Done**, so the world preset keeps it.

Your presets are offered in all your world presets. Saving under the same name for the same climate and ground replaces the old one.

### Three examples to copy
Leave every setting that is not named here as it is.

<img src="docs/images/examples.png" alt="Desert mesas and Soft green hills, before and after" width="500">

**Desert mesas**: level tops, steep walls and rubble at their feet. Choose **Hot Dry** and **Everywhere**.

| Tab | Filter | Ready-made version | Strength |
|---|---|---|---|
| Effect | Smooth | Heavy | 0.6 |
| Terrace | Irregular | Broken benches | 1 |
| Sediment | Talus | Scree aprons (WC 1) | 0.5 |

**Soft green hills**: rough ground becomes rounded slopes. Choose **Temp Wet** and **Lowlands**.

| Tab | Filter | Ready-made version | Strength |
|---|---|---|---|
| Noise | Billow | Add rolling | 0.4 |
| Effect | Smooth | Light | 0.5 |
| Erosion | Soft Flows | Soft with sediment | 0.6 |

**Dune field**: low, curved dunes over smooth ground. Choose **Hot Dry** and **Lowlands**.

| Tab | Filter | Ready-made version | Strength |
|---|---|---|---|
| Effect | Smooth | Heavy | 0.6 |
| Arid | Dunes | Sand sea | 1 |

The two strengths multiply in filters that have a Strength of their own, such as Smooth. The tables mean the one under **Base settings**.

### Share a preset
Every saved preset is a small file in `config/freeterraforged/looks`. Send the file to someone, let them put it in the same folder, and restart the game. This is the mesa example as a file:

```json
{
  "name": "Desert mesas",
  "climate": "hot_dry",
  "zone": "everywhere",
  "filters": {
    "smooth": {
      "strength": 0.6,
      "level": 1,
      "params": { "radius": 10, "strength": 1 }
    },
    "terrace_irregular": {
      "strength": 1.0,
      "level": 1,
      "params": { "irr_scale": 80, "irr_size": 120, "rot_x": 0, "rot_y": 0, "smooth_bottom": 50, "smooth_top": 50, "steepness": 85, "step": 22, "type": 0 }
    },
    "talus": {
      "strength": 0.5,
      "level": 1,
      "params": { "angle": 30, "length": 50, "max_height": 400 }
    }
  }
}
```

- `climate`: `cold_dry`, `cold_wet`, `temperate_dry`, `temperate_wet`, `hot_dry`, `hot_wet`, or empty for any
- `zone`: `everywhere`, `mountains`, `lowlands`, `steep` or `flat`
- `land` (optional): a real place, such as `swiss_alps`
- `level`: the size of the shapes. `0` works on single blocks, `1` on cells of 4 blocks, `2` on cells of 16 blocks. In the editor these are levels 5, 3 and 1.
- `params`: the filter's own settings. What you leave out keeps its usual value.

To share a whole world preset, use **Open Preset Folder** or **Export As Datapack** on the first page.

### The settings of a filter
Every filter has these, besides its own:

| Setting | What it does |
|---|---|
| **Level step strengths** | How large the shapes are. Level 1 makes the biggest forms (16-block cells), level 5 the finest detail (single blocks). A filter can act at several levels at once. |
| **Strength** | 0 is off, 1 is the full effect, and up to 3 carries the same change further |
| **Replace, Max, Min, Average** | How the result meets the land: takes its place, keeps the higher or the lower of the two, or their average |
| **Vary by region** | Lets the settings drift, so no two ranges look quite the same |
| **Invert** | Turns the effect upside down: what it would raise, it lowers |
| **Mask** | Where it acts: everywhere, or only in patches, billows, veins or cells, with their size, coverage and soft edges |
| **Bleed Into Neighbours** | How far it reaches into the next climate or kind of ground |
| **Mask effects** | 21 ways to change the mask itself, such as blur, contrast, distortion or steps |

"WC" in the name of a ready-made version means it was modelled on an example of the terrain tool World Creator. "Real:" means it was fitted to measurements of real landscapes.

### All 65 filters
Click a group to open it.

<details><summary><b>Design</b>: 5 filters that set the general shape</summary>

| Filter | What it does |
|---|---|
| Add / Set | Raises or lowers the land by a number of blocks, or sets it all to one height |
| Flatten | Pulls the land towards one height |
| Curve | Bends the heights: sharper peaks and hollow valleys, or fuller hills |
| Cutoff | Cuts off what stands above a height, which makes tablelands |
| Voronoi | Covers the land with cells that are raised, sunk or each at a height of their own |

</details>

<details><summary><b>Effect</b>: 22 filters that bend, smooth or roughen</summary>

| Filter | What it does |
|---|---|
| Angle Blur | Blurs the land along its own slopes |
| Balloon | Swells or shrinks the land along its slopes |
| Blocks | Turns the land into square tiles, each at its average height |
| Crater | Adds craters, with or without a rim |
| Deflate | Shrinks hills and ridges inwards |
| Denoise | Removes small bumps and keeps the larger steps |
| Distortion | Pushes the land about with noise, so edges fray |
| Hexagons | Like Blocks, with six-sided tiles |
| Inflate | Swells hills and ridges outwards |
| Kuwahara | Smooths like brush strokes and keeps edges crisp |
| Ridged | Sharpens crests and ridges |
| Rugged | Adds roughness that runs in one direction, mostly on slopes |
| Scatter | Scatters mounds, domes, discs or hollows |
| Shore | Shapes the coast: a gentle beach above the water and a shelf below it |
| Smooth | Smooths the land, the finest bumps first |
| Smooth Ridges | Rounds the crests and leaves the valleys alone |
| Spike Removal | Takes out lone spikes and pits |
| Squeeze | Exaggerates rises and dips across one direction, like folds |
| Strata | Draws bands of rock layers that can lie flat, lean or stand |
| Ledges | Hard layers stand out as ledges, soft ones draw back |
| Swirl | Twists the land around scattered centres |
| Washed Off | Wears the land smooth downhill and leaves scalloped slopes |

</details>

<details><summary><b>Noise</b>: 10 kinds of noise</summary>

Each can be added, subtracted, multiplied, or used to push the land about.

| Filter | What it does |
|---|---|
| Billow | Round humps |
| Gabor | Streaks along a slowly turning direction |
| Perlin | Soft, rolling ground |
| Phasor | Waves along a slowly turning direction |
| Ridged | Sharp, branching ridge lines |
| Simplex | Soft bumps, close to Perlin |
| Value | Blotchy bumps |
| Voronoi | Cells |
| Wave | Long, bending waves side by side |
| White | Random height for every block |

</details>

<details><summary><b>Arid</b>: 10 filters for dry and rocky country</summary>

| Filter | What it does |
|---|---|
| Canyon | Cuts smooth floors into low ground and leaves what is above them sharp |
| Chipped | Chips the land away in one direction, which leaves flat, sloping faces |
| Cliffs | Turns slopes into flat shelves with steep walls between them |
| Dunes | Lays sand dunes across the land, shaped by the wind |
| Rocky Cliffs | Breaks slopes into rough steps of rock |
| Rocky Hard | Adds fine, cracked rock with sharp edges |
| Rocky Layers | Adds thin layers of rock to the slopes |
| Rocky Plateaus | Makes flat tops of uneven outline with rough sides |
| Rocky Sharp | Adds sharp points of rock |
| Rocky Wide | Adds broad lumps and slabs of rock |

</details>

<details><summary><b>Terrace</b>: 3 filters that cut steps</summary>

| Filter | What it does |
|---|---|
| Simple | Even steps of one height |
| Irregular | Steps that wander and differ from place to place |
| Steep | Steps only where the ground is steep |

</details>

<details><summary><b>Drift</b>: 3 filters for wind and shifting ground</summary>

| Filter | What it does |
|---|---|
| Angle Break | Shifts the land along its slopes while the direction turns, which makes facets and blades |
| Wind | Blows ground along one direction and leaves the sheltered sides clear |
| Streaks | Fills low ground along one direction, which draws long streaks |

</details>

<details><summary><b>Erosion</b>: 4 filters for running water</summary>

| Filter | What it does |
|---|---|
| Hydraulic | Rain cuts valleys and their sides slide down |
| Ridged Flows | Narrow cuts leave ridges standing between them |
| Rocky | Bare rock: cuts evenly, lays nothing down and leaves the faces rough |
| Soft Flows | Shallow, rounded valleys with wide sides |

</details>

<details><summary><b>Erosion+</b>: 5 filters with more control over water and sediment</summary>

| Filter | What it does |
|---|---|
| Hydraulic Sediment | Hard layers stay as ledges in the valley sides, loose ground piles up below |
| Sediment Flows | Carries ground far: wide valley floors and fans at the foot of slopes |
| Thin Flows | Narrow channels close together |
| Wide Flows | Broad, shallow channels with soft sides |
| Erosion | The full treatment: large valleys with smaller ones branching off |

</details>

<details><summary><b>Sediment</b>: 3 filters for loose ground</summary>

| Filter | What it does |
|---|---|
| Fill Soft | Fills hollows and valley floors softly |
| Mud | Lets mud settle in low ground; it does not stay on steep slopes |
| Talus | Lets loose ground slide down until it rests, which makes slopes of scree |

</details>

The tab **Base Erosion** holds FreeTerraForged's own erosion. It shapes all land before any filter runs.

### Real places
These presets give mountains the shape of a real place. They are scaled to fit a Minecraft world.

| Climate | Places |
|---|---|
| Cold Dry | Mongolian Altai; Khangai, Mongolia; Mongolian steppe; Pamir; Ladakh; Brooks Range, Alaska |
| Cold Wet | Swiss Alps; Southern Alps, NZ; Alaska Range; Norway fjords; Torres del Paine; Iceland highlands |
| Temp Dry | Grand Canyon; Monument Valley; Zion; Cappadocia; Loess Plateau, China; Nevada ranges |
| Temp Wet | Great Smoky Mountains; Zhangjiajie; Scottish Highlands; Blue Mountains, Australia; Japanese Alps; North Cascades |
| Hot Dry | Australian outback; Kata Tjuta, Australia; Bungle Bungles; Hoggar, Sahara; Wadi Rum; Fish River Canyon |
| Hot Wet | Papua volcanoes; Gran Sabana tabletops; Kauai; Roraima tabletops; New Guinea highlands; Western Ghats, India |

### The World tab
Everything here is for the whole world.

<img src="docs/images/menu-world.png" alt="The World tab with gullies, rock beds, biome borders, land fixes, rivers and glaciers" width="800">

| Setting | What it does |
|---|---|
| **Gullies** | Gullies down the mountainsides, with gravel and bare soil where water runs |
| **Rock beds** | Tilted layers of rock that suit the climate |
| **Biome borders** | Uneven borders, and salt lakes only on level ground. With Still Life installed, forests stop at the tree line. |
| **Land fixes** | No pits far inland, lakes in low basins, beaches only by the shore, and a spawn on dry land |
| **Finished rivers** | Side rivers join facing downstream, steep slopes become waterfalls, rivers widen on their way to the sea, larger islands have streams and lakes, and hollows inland that rivers would end in are filled |
| **Glaciers** | At most 1 to 4 for each area of 6144 by 6144 blocks. You set how far down they come, how thick they are, how cold it must be and how many crevasses they have, and whether they have ice tunnels and a meltwater lake and river. |

Finished rivers and Glaciers are not part of the switch at the top. The preview does not draw glaciers; use `/ftf glacier` in the world to find one.

### Change a world you already play
World Lab is for single-player worlds on NeoForge that are not open to LAN.

1. Make a copy of the world first.
2. Press Esc and click **World Lab** in the top left corner.
3. Change the filters, then click **Done** and **Apply and reopen**.

Land you have explored stays as it is, and only land nobody has been near is made again. The old files of that land are kept in `freeterraforged/world-lab` inside the world folder.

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

***

# Credits
- **Built on** [FreeTerraForged](https://github.com/ETcodehome/FreeTerraForged), and on [TerraForged](https://github.com/TerraForged/TerraForged), [ReTerraForged](https://github.com/racoonman2/ReTerraForged) and [NeoTerraForged](https://github.com/equalizer32/NeoTerraForged/tree/1.21.1) before it.
- **Elevation of the real places**: produced using Copernicus WorldDEM-30 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018 provided under COPERNICUS by the European Union and ESA; all rights reserved. The data was cut, scaled and levelled to fit the game. [Places and source](common/src/main/resources/realland/CREDITS.txt)
- **Filter groups and many filter names** follow the terrain tool World Creator. None of its code or files are used, and this project is not connected with it.
- **License**: MIT, except `Erosion.java` (MPL-2.0) and the elevation data (Copernicus licence). See [LICENSE](LICENSE).
