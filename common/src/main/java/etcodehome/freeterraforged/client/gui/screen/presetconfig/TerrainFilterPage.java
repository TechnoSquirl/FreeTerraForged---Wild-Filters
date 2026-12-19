package etcodehome.freeterraforged.client.gui.screen.presetconfig;

import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.IntConsumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import etcodehome.freeterraforged.client.gui.screen.page.BisectedPage;
import etcodehome.freeterraforged.client.gui.screen.page.LinkedPageScreen.Page;
import etcodehome.freeterraforged.client.gui.screen.page.LinkedPageScreen.SaveResult;
import etcodehome.freeterraforged.data.worldgen.preset.PresetManager;
import etcodehome.freeterraforged.data.worldgen.preset.settings.ErosionFilterSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.RealLand;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack;

/**
 * The Terrain Lab: the editor of the terrain filter stack (preset.filters()), with its own preview beside it. Filters
 * per climate group and zone, their strength, scale and own settings, their order, the presets and the tools.
 * It lays itself out (a list on the left, the lab preview on the right) instead of using the three columns and the two
 * previews the other preset pages share.
 */
class TerrainFilterPage extends BisectedPage<PresetConfigScreen, AbstractWidget, AbstractWidget> {
   private final PresetListPage.PresetEntry preset;
   private LabPreview preview;
   /** Set while the page builds its widgets again after a click, so the preview is kept. */
   private boolean rebuilding;

   public TerrainFilterPage(PresetConfigScreen screen) {
      super(screen);
      this.preset = PresetManager.PM.cachedPreset;
   }

   @Override
   public void init() {
      double scroll = this.left != null ? this.left.getScrollAmount() : 0.0;
      super.init();
      // the list takes the left half; the right list is not used (as on the other preset pages, it is moved away)
      int width = this.screen.width;
      int height = this.screen.height;
      int listX = this.screen.contentLeft();
      int listWidth = Math.max(160, (int)((float)(width - listX - 10) * 0.5F));
      this.left.setX(listX);
      this.left.setWidth(listWidth);
      this.right.setX(-9999);
      this.right.setWidth(0);
      this.right.setHeight(0);
      int panelX = listX + listWidth + 8;
      int panelWidth = Math.max(32, width - 10 - panelX);
      int top = 30;
      if (this.preview == null || this.preview.isClosed()) {
         this.preview = new LabPreview(this.screen, this.preset);
      }

      String[] cells = {
         LabPreview.SAMPLES[LabPreview.sampleKind] + " >", LabPreview.AREAS[LabPreview.areaIndex] + " blocks >", LabPreview.look == 1 ? "Materials" : "Height", "Rotate",
         LabPreview.showBefore ? "Before" : "After", LabPreview.view3d ? "3D" : "Flat", LabPreview.showChanges ? "Changes: on" : "Changes: off"
      };
      LabWidgets.TabGrid toolbar = new LabWidgets.TabGrid(cells, null, 2, LabPreview.showBefore ? 4 : -1, i -> {
         if (i == 0) {
            LabPreview.sampleKind = (LabPreview.sampleKind + 1) % LabPreview.SAMPLES.length;
         } else if (i == 1) {
            LabPreview.areaIndex = (LabPreview.areaIndex + 1) % LabPreview.AREAS.length;
         } else if (i == 2) {
            LabPreview.look = 1 - LabPreview.look;
         } else if (i == 3) {
            LabPreview.rotation = (LabPreview.rotation + 1) & 3;
         } else if (i == 4) {
            LabPreview.showBefore = !LabPreview.showBefore;
         } else if (i == 6) {
            LabPreview.showChanges = !LabPreview.showChanges;
         } else {
            LabPreview.view3d = !LabPreview.view3d;
         }

         this.rebuild(false);
      });
      toolbar.setX(panelX);
      toolbar.setY(top);
      toolbar.setWidth(panelWidth);
      toolbar.setHeight(24);
      this.screen.addWidgetToScreen(toolbar);
      // a square under the toolbar, with a line of text below it, above the screen's own buttons
      int size = Math.max(32, Math.min(panelWidth, height - 35 - (top + 28) - 14));
      this.preview.setX(panelX + (panelWidth - size) / 2);
      this.preview.setY(top + 28);
      this.preview.setWidth(size);
      this.preview.setHeight(size);
      this.screen.addWidgetToScreen(this.preview);
      if (this.preset != null) {
         this.buildLab(this.preset.getPreset().filters());
      }

      this.left.setScrollAmount(toTop ? 0.0 : scroll);
      toTop = false;
      this.preview.regenerate();
   }

   /** Builds the page's widgets again (what is listed depends on what was clicked); the preview and its land are kept. */
   private void rebuild(boolean top) {
      toTop |= top;
      this.rebuilding = true;
      try {
         this.screen.setPage(this);
      } finally {
         this.rebuilding = false;
      }
   }

   @Override
   public void onCancel() {
      if (!this.rebuilding && this.preview != null) {
         this.preview.close();
         this.preview = null;
      }
   }

   @Override
   public SaveResult onSave() {
      try {
         this.preset.save();
         this.screen.updateDefaultPresetIfSource(this.preset);
         return this.screen.applyPreset(this.preset);
      } catch (IOException e) {
         return this.screen.reportPresetApplyFailure(e);
      }
   }

   private record Grid(String[] labels, boolean[] dots, int lines, int selected, IntConsumer onPick) {
   }

   /**
    * A grid of cells in the list, a row of the list for every line of it, every one with the same number of cells.
    */
   private void addGrid(Grid grid) {
      this.addGrid(grid, null);
   }

   private void addGrid(Grid grid, String[] tips) {
      String[] labels = grid.labels();
      int lines = Math.max(1, grid.lines());
      // a list row for every line, so that all buttons are as high as each other
      int per = (labels.length + lines - 1) / lines;
      for (int line = 0; line < lines; line++) {
         int start = line * per;
         if (start >= labels.length) {
            break;
         }

         int count = per;
         String[] rowLabels = new String[count];
         boolean[] rowDots = grid.dots() == null ? null : new boolean[count];
         for (int i = 0; i < count; i++) {
            rowLabels[i] = start + i < labels.length ? labels[start + i] : "";
            if (rowDots != null) {
               rowDots[i] = start + i < labels.length && grid.dots()[start + i];
            }
         }

         String[] rowTips = new String[count];
         for (int i = 0; i < count; i++) {
            rowTips[i] = tips != null && start + i < tips.length ? tips[start + i] : null;
         }
         int selected = grid.selected() >= start && grid.selected() < start + count ? grid.selected() - start : -1;
         this.left.addWidget(new LabWidgets.TabGrid(rowLabels, rowDots, 1, selected, i -> {
            if (start + i < labels.length) {
               grid.onPick().accept(start + i);
            }
         }).tips(rowTips));
      }
   }

   private static final String[] CLIMATE_TABS = {"All land", "Cold Dry", "Cold Wet", "Temp Dry", "Temp Wet", "Hot Dry", "Hot Wet"};
   private static final String[] CATEGORY_TABS = {"Active", "Base Erosion", "Design", "Effect", "Noise", "Arid", "Terrace", "Drift", "Erosion", "Erosion+", "Sediment", "World"};
   private static final String[][] CATEGORY_KINDS = {{}, {}, {"General", "Design"}, {"Effect"}, {"Noise"}, {"Arid"}, {"Terrace"}, {"Drift"}, {"Basic Erosion"}, {"Advanced Erosion"}, {"Sediment"}, {}};
   private static final String[] CLIMATE_TIPS = {
      "Filters for all land, whatever its climate. They run together with those of the climate.",
      "Cold and dry: tundra, cold steppe, high dry ranges.", "Cold and wet: snowy forest, taiga, wet cold mountains.",
      "Mild and dry: steppe, shrubland, dry hills.", "Mild and wet: forests, meadows, green mountains.",
      "Hot and dry: deserts, badlands, savanna.", "Hot and wet: jungle and rainforest."
   };
   private static final String[] ZONE_TIPS = {
      "All ground of this climate, high and low.", "High ground: from about 90 to 170 blocks above the sea on.", "Low ground: below about 60 to 130 blocks above the sea.",
      "Only where the ground is steep: cliffs and valley sides.", "Only where the ground is level: plains, plateaus, valley floors."
   };
   private static final String[] CATEGORY_TIPS = {
      "Every filter switched on here, in the order they run. Change the order, switch one off or take it out.",
      "Erosion of the whole world, before any filter: how deep and how sharp gullies are cut everywhere.",
      "General shapes: raise, lower, curve, smooth or flatten the land.",
      "Bends the land: swirls, distortion, blocks and other effects.",
      "Adds noise of many kinds: bumps, ridges, billows, cells.",
      "Dry country: dunes, canyons, rocks, wind.",
      "Steps and layers: terraces, ledges, plateaus, cliffs.",
      "Wind and drift: streaks, snow and sand blown along the ground.",
      "Simple water erosion: flows, gullies, worn ridges. Quick.",
      "Erosion by running water worked out drop by drop: the most natural, and the slowest.",
      "What water and slopes leave behind: scree, mud, filled valley floors.",
      "For the whole world: rivers, gullies, rock beds, biome borders and glaciers."
   };
   private static int category = 3;
   private static String opened = "";
   private static boolean toTop;
   private static final Map<String, Float> REMEMBERED = new HashMap<>();

   private static String key(int group, int zone, TerrainStack.Kind kind) {
      return groupName(group) + (zone == 0 ? "" : "@" + TerrainStack.ZONES[zone]) + "/" + kind.id();
   }

   /** A climate's name in the stack; for the climate being edited, that of the preset being edited (FilterSettings.presets). */
   private static String groupName(int group) {
      return FilterSettings.presetGroup(TerrainStack.GROUPS[group], group == TerrainStack.editorGroup ? TerrainStack.editorSlot : 0);
   }

   private static boolean isOn(FilterSettings filters, int group, int zone, TerrainStack.Kind kind) {
      FilterSettings.StackEntry e = filters.stack.get(key(group, zone, kind));
      return e != null && e.strength > 0.0F;
   }

   private static int activeCount(FilterSettings filters, int group, int zone) {
      int n = 0;

      for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
         if (isOn(filters, group, zone, kind)) {
            n++;
         }
      }

      return n;
   }

   private static int activeCount(FilterSettings filters, int group) {
      int n = 0;

      for (int zone = 0; zone < TerrainStack.ZONES.length; zone++) {
         n += activeCount(filters, group, zone);
      }

      return n;
   }

   private static boolean inCategory(TerrainStack.Kind kind, int cat) {
      for (String c : CATEGORY_KINDS[cat]) {
         if (c.equals(kind.category)) {
            return true;
         }
      }

      return false;
   }

   private void buildLab(FilterSettings filters) {
      int group = Math.max(0, Math.min(6, TerrainStack.editorGroup));
      String climateId = TerrainStack.GROUPS[group];
      // presets as they were kept before become those of the mountains; the worlds they make stay the same
      filters.toPicks();
      TerrainStack.editorSlot = 0;
      category = Math.max(0, Math.min(CATEGORY_TABS.length - 1, category));
      // make sure entries saved before the filters were grouped are moved into "All land"
      for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
         filters.stackEntry("all", kind.id());
      }

      // a filter whose own "where" was set before the zones existed moves to that zone's set
      for (int g = 0; g < 7; g++) {
         for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
            FilterSettings.StackEntry e = filters.stack.get(key(g, 0, kind));
            if (e != null && e.strength > 0.0F) {
               for (int z = 1; z < TerrainStack.ZONES.length; z++) {
                  if (TerrainStack.ZONES[z].equals(e.where)) {
                     FilterSettings.StackEntry to = filters.stackEntry(groupName(g), TerrainStack.ZONES[z], kind.id());
                     to.strength = e.strength;
                     to.size = e.size;
                     to.shape = e.shape;
                     e.strength = 0.0F;
                  }
               }
            }

            if (e != null) {
               e.where = "everywhere";
            }
         }
      }

      int zone = Math.max(0, Math.min(TerrainStack.ZONES.length - 1, TerrainStack.editorZone));
      this.buildSwitch(filters);
      if (!filters.enabled) {
         this.buildRiversAndGlaciers(filters);
         this.left.addWidget(new LabWidgets.Header("Base erosion", "(FreeTerraForged's own)", "It shapes all land, with or without the additional filters."));
         this.buildBasics(filters, 0, TerrainStack.GROUP_NAMES[0]);
         return;
      }

      boolean[] climateDots = new boolean[7];
      String[] climateLabels = new String[7];

      for (int g = 0; g < 7; g++) {
         int n = activeCount(filters, g);
         climateDots[g] = n > 0;
         climateLabels[g] = CLIMATE_TABS[g] + (n > 0 ? " " + n : "");
      }

      String land = TerrainStack.ZONE_NAMES[zone];
      this.left.addWidget(new LabWidgets.Header("Climates", "(temperature zones)", "The number is how many filters a climate has switched on."));
      this.addFit(climateLabels, climateDots, group, CLIMATE_TIPS, i -> {
         TerrainStack.editorGroup = i;
         message = "";
         this.rebuild(false);
      });
      String[] zoneLabels = new String[TerrainStack.ZONES.length];
      boolean[] zoneDots = new boolean[TerrainStack.ZONES.length];

      for (int z = 0; z < zoneLabels.length; z++) {
         int n = activeCount(filters, group, z);
         zoneDots[z] = n > 0;
         zoneLabels[z] = TerrainStack.ZONE_NAMES[z] + (n > 0 ? " " + n : "");
      }

      this.left.addWidget(new LabWidgets.Header("Where", "(the kind of ground)", "The filters and presets below are for this ground."));
      this.addFit(zoneLabels, zoneDots, zone, ZONE_TIPS, i -> {
         TerrainStack.editorZone = i;
         message = "";
         this.rebuild(false);
      });
      boolean[] categoryDots = new boolean[CATEGORY_TABS.length];
      categoryDots[0] = zoneDots[zone];

      for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
         if (isOn(filters, group, zone, kind)) {
            for (int c = 2; c < CATEGORY_TABS.length; c++) {
               categoryDots[c] |= inCategory(kind, c);
            }
         }
      }

      boolean picked = group > 0 && filters.picks(climateId, TerrainStack.ZONES[zone]).stream().anyMatch(p -> p.on);
      this.left.addWidget(new LabWidgets.Header("Filters", "(for " + land + " in " + CLIMATE_TABS[group] + ")", picked ? "The defaults: worlds use the presets ticked below instead." : "Worlds use these here."));
      String landOf = ownLand(filters, group, zone);
      if (!landOf.isEmpty()) {
         this.addGrid(new Grid(new String[]{"Land: " + landTitle(landOf) + " - click to take it out"}, null, 1, -1, i -> {
            filters.land.remove(landKey(climateId, zone));
            this.rebuild(false);
         }));
      }
      this.addFit(CATEGORY_TABS, categoryDots, category, CATEGORY_TIPS, i -> {
         category = i;
         opened = "";
         this.rebuild(false);
      });
      String climate = TerrainStack.GROUP_NAMES[group] + (zone > 0 ? ", " + TerrainStack.ZONE_NAMES[zone] : "");
      if (category == 1) {
         this.buildBasics(filters, group, TerrainStack.GROUP_NAMES[group]);
      } else if (category == CATEGORY_TABS.length - 1) {
         this.buildExtras(filters.extras);
         this.buildRiversAndGlaciers(filters);
      } else {
         int shown = 0;

         List<TerrainStack.Kind> listed = new ArrayList<>(Arrays.asList(TerrainStack.Kind.values()));
         List<String> run = filters.runOrder();
         if (category == 0) {
            // the Active tab lists the filters in the order they run
            listed.sort(Comparator.comparingInt(k -> run.indexOf(key(group, zone, k))));
         }

         for (TerrainStack.Kind kind : listed) {
            if (category == 0 ? !isOn(filters, group, zone, kind) : !inCategory(kind, category)) {
               continue;
            }

            FilterSettings.StackEntry entry = filters.stackEntry(groupName(group), TerrainStack.ZONES[zone], kind.id());
            boolean on = entry.strength > 0.0F;
            // on the Active tab the box switches a filter off for now and back on; it keeps its place and settings
            boolean paused = category == 0 && entry.off;
            shown++;
            String id = key(group, zone, kind);
            // every filter starts folded, the Active tab too: click a name to open its settings
            boolean open = id.equals(opened);
            String scales = "";
            for (int lv = FilterSettings.StackEntry.LEVELS - 1; lv >= 0; lv--) {
               if (entry.step(lv) > 0.0F) {
                  scales += (scales.isEmpty() ? "" : "+") + TerrainStack.CELL[lv] + "x";
               }
            }

            String summary = paused ? "#" + shown + "  off" : (on ? (category == 0 ? "#" + (shown) + "  " : "") + (entry.invert ? "-" : "") + Math.round(entry.strength * 100.0F) + "%" + (category == 0 ? "" : "  " + scales) : "");
            // on the Active tab each row says what kind of filter it is (Simple - Terrace, Swirl - Effect)
            String rowName = category == 0 ? kind.label + " - " + kind.category : kind.label;
            this.left.addWidget(new LabWidgets.FilterRow(rowName, summary, on && !paused, open, category == 0 ? () -> {
               entry.off = !entry.off;
               this.rebuild(false);
               this.preview.regenerate();
            } : () -> {
               if (entry.strength > 0.0F) {
                  REMEMBERED.put(id, entry.strength);
                  entry.strength = 0.0F;
               } else {
                  if (!REMEMBERED.containsKey(id)) {
                     // a filter switched on for the first time starts at the middle scale, where most are easiest to see
                     entry.level = 1;
                     // an erosion filter starts with the settings fitted to real landscapes of this climate and zone
                     FilterPresets.defaults(kind, entry, TerrainStack.GROUPS[group], TerrainStack.ZONES[zone]);
                  }

                  entry.strength = REMEMBERED.containsKey(id) ? REMEMBERED.get(id) : (entry.strength > 0.0F ? entry.strength : 0.5F);
                  entry.off = false;
                  opened = id;
               }

               this.rebuild(false);
            }, () -> {
               opened = id.equals(opened) ? "" : id;
               this.rebuild(false);
            }, category != 0 ? null : () -> {
               filters.move(id, -1);
               this.rebuild(false);
               this.preview.regenerate();
            }, category != 0 ? null : () -> {
               filters.move(id, 1);
               this.rebuild(false);
               this.preview.regenerate();
            }, category != 0 ? null : () -> {
               // the remove button: out of the stack (its strength is remembered for this session, as before)
               REMEMBERED.put(id, entry.strength);
               entry.strength = 0.0F;
               entry.off = false;
               if (id.equals(opened)) {
                  opened = "";
               }

               this.rebuild(false);
               this.preview.regenerate();
            }));
            if (open) {

               Map<String, Map<String, Float>> presets = FilterPresets.presets(kind);
               if (!presets.isEmpty()) {
                  String[] names = presets.keySet().toArray(String[]::new);
                  this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Presets")));
                  this.addGrid(new Grid(names, null, (names.length + 2) / 3, -1, i -> {
                     FilterPresets.apply(presets.get(names[i]), entry);
                     this.rebuild(false);
                     this.preview.regenerate();
                  }));
               }

               this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Level step strengths")));
               // like World Creator's level step strengths: level 1 is the coarsest (the biggest forms), the last the finest
               for (int lv = FilterSettings.StackEntry.LEVELS - 1; lv >= 0; lv--) {
                  int level = lv;
                  this.left.addWidget(PresetWidgets.createFloatSlider(entry.step(lv) * 100.0F, 0.0F, 100.0F, "gui.slider.freeterraforged.stack.step" + lv, (slider, value) -> {
                     entry.step(level, (float)slider.scaleValue(value) / 100.0F);
                     this.preview.regenerate();
                     return value;
                  }));
               }

               this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Base settings")));
               this.left.addWidget(PresetWidgets.createFloatSlider(entry.strength, 0.0F, 3.0F, "gui.slider.freeterraforged.stack.strength", (slider, value) -> {
                  entry.strength = (float)slider.scaleValue(value);
                  this.preview.regenerate();
                  return value;
               }));
               this.addGrid(new Grid(TerrainStack.COMBINE_NAMES, null, 1, entry.combine, i -> {
                  entry.combine = i;
                  this.rebuild(false);
               }));
               this.addGrid(new Grid(new String[]{entry.vary ? "[x] Vary by region" : "[  ] Vary by region", entry.invert ? "[x] Invert" : "[  ] Invert"}, new boolean[]{entry.vary, entry.invert}, 1, -1, i -> {
                  if (i == 0) {
                     entry.vary = !entry.vary;
                  } else {
                     entry.invert = !entry.invert;
                  }

                  this.rebuild(false);
               }));
               this.left.addWidget(PresetWidgets.createLabel(Component.literal(kind.label + " settings")));
               if (!FilterParams.ownSettings(kind)) {
                  this.left.addWidget(PresetWidgets.createFloatSlider(shown(kind, 0, entry.size), FilterParams.shown(kind, 0)[0], FilterParams.shown(kind, 0)[1], "gui.slider.freeterraforged.stack." + kind.id() + ".size", (slider, value) -> {
                     entry.size = stored(kind, 0, (float)slider.scaleValue(value));
                     this.preview.regenerate();
                     return value;
                  }));
                  this.left.addWidget(PresetWidgets.createFloatSlider(shown(kind, 1, entry.shape), FilterParams.shown(kind, 1)[0], FilterParams.shown(kind, 1)[1], "gui.slider.freeterraforged.stack." + kind.id() + ".shape", (slider, value) -> {
                     entry.shape = stored(kind, 1, (float)slider.scaleValue(value));
                     this.preview.regenerate();
                     return value;
                  }));
                  int extras = FilterParams.extras(kind);
                  if (extras >= 1) {
                     this.left.addWidget(PresetWidgets.createFloatSlider(shown(kind, 2, entry.a), FilterParams.shown(kind, 2)[0], FilterParams.shown(kind, 2)[1], "gui.slider.freeterraforged.stack." + kind.id() + ".a", (slider, value) -> {
                        entry.a = stored(kind, 2, (float)slider.scaleValue(value));
                        this.preview.regenerate();
                        return value;
                     }));
                  }

                  if (extras >= 2) {
                     this.left.addWidget(PresetWidgets.createFloatSlider(shown(kind, 3, entry.b), FilterParams.shown(kind, 3)[0], FilterParams.shown(kind, 3)[1], "gui.slider.freeterraforged.stack." + kind.id() + ".b", (slider, value) -> {
                        entry.b = stored(kind, 3, (float)slider.scaleValue(value));
                        this.preview.regenerate();
                        return value;
                     }));
                  }

               }

               for (FilterParams.Param param : FilterParams.params(kind)) {
                  if (param.options() != null) {
                     this.left.addWidget(PresetWidgets.createLabel(Component.literal(param.label())));
                     this.addGrid(new Grid(param.options(), null, 1, Math.round(FilterParams.value(kind, entry, param)), i -> {
                        entry.params.put(param.id(), (float)i);
                        this.rebuild(false);
                        this.preview.regenerate();
                     }));
                     continue;
                  }

                  this.left.addWidget(PresetWidgets.createFloatSlider(FilterParams.value(kind, entry, param), param.min(), param.max(), "gui.slider.freeterraforged.stack.p." + (param.lang() != null ? param.lang() : param.id()), (slider, value) -> {
                     entry.params.put(param.id(), (float)slider.scaleValue(value));
                     this.preview.regenerate();
                     return value;
                  }));
               }

               this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Mask: where it acts")));
               this.addGrid(new Grid(new String[]{"Everywhere", "Patches", "Billows", "Veins", "Cells"}, null, 1, entry.place, i -> {
                  entry.place = i;
                  this.rebuild(false);
               }));
               if (entry.place > 0) {
                  this.left.addWidget(PresetWidgets.createFloatSlider(entry.placeSize, 0.0F, 1.0F, "gui.slider.freeterraforged.stack.place_size", (slider, value) -> {
                     entry.placeSize = (float)slider.scaleValue(value);
                     this.preview.regenerate();
                     return value;
                  }));
                  this.left.addWidget(PresetWidgets.createFloatSlider(entry.cover, 0.0F, 1.0F, "gui.slider.freeterraforged.stack.cover", (slider, value) -> {
                     entry.cover = (float)slider.scaleValue(value);
                     this.preview.regenerate();
                     return value;
                  }));
                  this.left.addWidget(PresetWidgets.createFloatSlider(entry.fade, 0.0F, 1.0F, "gui.slider.freeterraforged.stack.fade", (slider, value) -> {
                     entry.fade = (float)slider.scaleValue(value);
                     this.preview.regenerate();
                     return value;
                  }));
               }

               if (group > 0 || zone > 0) {
                  this.left.addWidget(PresetWidgets.createFloatSlider(entry.bleed, 0.0F, 1.0F, "gui.slider.freeterraforged.stack.bleed", (slider, value) -> {
                     entry.bleed = (float)slider.scaleValue(value);
                     this.preview.regenerate();
                     return value;
                  }));
               }

               this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text(entry.effects.isEmpty() ? "Mask effects: none yet" : "Mask effects, applied top to bottom")));
               for (int fx = 0; fx < entry.effects.size(); fx++) {
                  int at = fx;
                  FilterSettings.StackEntry.Effect effect = entry.effects.get(fx);
                  int which = Arrays.asList(TerrainStack.EFFECT_IDS).indexOf(effect.type);
                  String name = which < 0 ? effect.type : TerrainStack.EFFECT_NAMES[which];
                  this.addGrid(new Grid(new String[]{(fx + 1) + ". " + name, "\u25B2", "\u25BC", "Remove"}, null, 1, 0, i -> {
                     if (i == 3) {
                        entry.effects.remove(at);
                     } else if (i == 1 && at > 0) {
                        Collections.swap(entry.effects, at, at - 1);
                     } else if (i == 2 && at < entry.effects.size() - 1) {
                        Collections.swap(entry.effects, at, at + 1);
                     }

                     this.rebuild(false);
                     this.preview.regenerate();
                  }));
                  int settings = TerrainStack.effectSettings(effect.type);
                  if (settings >= 1) {
                     this.left.addWidget(PresetWidgets.createFloatSlider(effect.a * 100.0F, 0.0F, 100.0F, "gui.slider.freeterraforged.stack.fx." + effect.type + ".a", (slider, value) -> {
                        effect.a = (float)slider.scaleValue(value) / 100.0F;
                        this.preview.regenerate();
                        return value;
                     }));
                  }

                  if (settings >= 2) {
                     this.left.addWidget(PresetWidgets.createFloatSlider(effect.b * 100.0F, 0.0F, 100.0F, "gui.slider.freeterraforged.stack.fx." + effect.type + ".b", (slider, value) -> {
                        effect.b = (float)slider.scaleValue(value) / 100.0F;
                        this.preview.regenerate();
                        return value;
                     }));
                  }
               }

               this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Add a mask effect:")));
               this.addGrid(new Grid(TerrainStack.EFFECT_NAMES, null, 4, -1, i -> {
                  String type = TerrainStack.EFFECT_IDS[i];
                  entry.effects.add(new FilterSettings.StackEntry.Effect(type, type.equals("clamp") ? 0.25F : 0.5F, type.equals("clamp") ? 0.75F : 0.5F));
                  this.rebuild(false);
                  this.preview.regenerate();
               }));
            }
         }

         if (shown == 0) {
            this.left.addWidget(PresetWidgets.createLabel(Component.literal("No filters are on for " + climate + " yet.")));
            this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Pick a category above and tick a filter.")));
         }
      }
      this.buildTools(filters, group, zone);
      this.buildPresets(filters, group, zone);
   }

   private static void randomize(FilterSettings filters, int group, int zone, int count, Random random) {
      List<TerrainStack.Kind> pool = new ArrayList<>();

      for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
         // these two wipe the land rather than shape it
         if (!kind.id().equals("flatten") && !kind.id().equals("cutoff")) {
            pool.add(kind);
         }
      }

      Collections.shuffle(pool, random);

      for (int n = 0; n < count; n++) {
         FilterSettings.StackEntry e = filters.stackEntry(groupName(group), TerrainStack.ZONES[zone], pool.get(n).id());
         e.params.clear();
         e.strength = 0.25F + 0.65F * random.nextFloat();
         e.size = 0.15F + 0.7F * random.nextFloat();
         e.shape = 0.15F + 0.7F * random.nextFloat();
         e.level = random.nextInt(3);
         e.a = 0.2F + 0.6F * random.nextFloat();
         e.b = 0.2F + 0.6F * random.nextFloat();
         e.vary = random.nextInt(3) == 0;
         e.invert = false;
      }
   }

   private static String presetName = "";
   private static String message = "";
   /** The tool that is open: -1 none. */
   private static int tool = -1;
   private static boolean others;
   /** The filters a loaded preset took the place of, for undo: where, what they were, and their land. */
   private static String undoWhere;
   private static final Map<String, FilterSettings.StackEntry> UNDO = new LinkedHashMap<>();
   private static String undoLand;
   /** The preset deleted last, as it was in the edited settings. */
   private static String deletedWhere;
   private static FilterSettings.Pick deletedPick;

   private static float shown(TerrainStack.Kind kind, int slot, float stored) {
      float[] r = FilterParams.shown(kind, slot);
      return r[0] + Math.max(0.0F, Math.min(1.0F, stored)) * (r[1] - r[0]);
   }

   private static float stored(TerrainStack.Kind kind, int slot, float shown) {
      float[] r = FilterParams.shown(kind, slot);
      return Math.max(0.0F, Math.min(1.0F, (shown - r[0]) / (r[1] - r[0])));
   }

   private void buildBasics(FilterSettings filters, int group, String climate) {
      // FreeTerraForged's own erosion (its Filter Settings page, folded in here): it shapes the land first, then the
      // filters run on top. It is one setting for the whole world, not per climate. The lab's Map land shows it.
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Base erosion: shapes all land before the filters run.")));
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Whole world, every climate. See it with Map land.")));
      ErosionFilterSettings s = this.preset.getPreset().erosionFilters();
      PresetManager.PM.erosionFilterSettings = s;
      Runnable changed = () -> {
         if (this.preview != null) {
            this.preview.regenerate();
         }
      };
      this.left.addWidget(PresetWidgets.createFloatSlider(s.scale, ErosionFilterSettings.scaleSetting, val -> s.scale = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.strengthMultiplier, ErosionFilterSettings.strengthMultiplierSetting, val -> s.strengthMultiplier = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.gullySharpness, ErosionFilterSettings.gullySharpnessSetting, val -> s.gullySharpness = val, changed));
      this.left.addWidget(PresetWidgets.createIntSlider(s.flowOctaves, ErosionFilterSettings.flowOctavesSetting, val -> s.flowOctaves = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.lacunarity, ErosionFilterSettings.lacunaritySetting, val -> s.lacunarity = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.gain, ErosionFilterSettings.gainSetting, val -> s.gain = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.phacelleScale, ErosionFilterSettings.phacelleScaleSetting, val -> s.phacelleScale = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.phacelleOffset, ErosionFilterSettings.phacelleOffsetSetting, val -> s.phacelleOffset = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.phacelleNormalization, ErosionFilterSettings.phacelleNormalizationSetting, val -> s.phacelleNormalization = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.slopeOnsetBase, ErosionFilterSettings.slopeOnsetBaseSetting, val -> s.slopeOnsetBase = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.slopeOnsetRidge, ErosionFilterSettings.slopeOnsetRidgeSetting, val -> s.slopeOnsetRidge = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.slopeOnsetOctave, ErosionFilterSettings.slopeOnsetOctaveSetting, val -> s.slopeOnsetOctave = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.roundingMin, ErosionFilterSettings.roundingMinSetting, val -> s.roundingMin = val, changed));
      this.left.addWidget(PresetWidgets.createFloatSlider(s.roundingMax, ErosionFilterSettings.roundingMaxSetting, val -> s.roundingMax = val, changed));
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("The Erosion, Erosion+ and Sediment filters add to it, per climate.")));
   }

   /** Cells over as many lines as it takes to show every one whole. */
   private void addFit(String[] labels, boolean[] dots, int selected, String[] tips, IntConsumer onPick) {
      Font font = Minecraft.getInstance().font;
      int widest = 20;
      for (String label : labels) {
         widest = Math.max(widest, font.width(label) + 12);
      }
      int per = Math.max(1, Math.min(labels.length, Math.min(396, this.left.getRowWidth()) / widest));
      this.addGrid(new Grid(labels, dots, (labels.length + per - 1) / per, selected, onPick), tips);
   }

   /** What land the filters of a kind of ground go with: the mountains' is the whole climate's, low ground may have its own. */
   private static String landKey(String climate, int zone) {
      return zone == 2 ? climate + "@lowlands" : climate;
   }

   private static String ownLand(FilterSettings filters, int group, int zone) {
      return group == 0 || zone > 2 ? "" : filters.land.getOrDefault(landKey(TerrainStack.GROUPS[group], zone), "");
   }

   private static String landTitle(String land) {
      if (land.startsWith("made_")) {
         return land.contains("realms") ? "Realms" : "Fantasy";
      }
      return RealLand.known().stream().filter(p -> p.name().equals(land)).map(p -> p.title()).findFirst().orElse(land);
   }

   /** The presets for one kind of ground in one climate: those this preset of the world has, and all others saved or brought by the mod. */
   private void buildPresets(FilterSettings filters, int group, int zone) {
      String climate = group == 0 ? "" : TerrainStack.GROUPS[group], ground = TerrainStack.ZONES[zone];
      String where = FilterSettings.ground(TerrainStack.GROUPS[group], ground);
      String made = GROUND_NAMES[zone];
      Map<String, Looks.Entry> saved = new LinkedHashMap<>();
      for (Looks.Entry e : Looks.all()) {
         if (e.fits(climate, ground)) {
            saved.putIfAbsent(e.name(), e);
         }
      }
      List<LabWidgets.PresetCell> in = new ArrayList<>(), here = new ArrayList<>(), any = new ArrayList<>(), elsewhere = new ArrayList<>();
      List<FilterSettings.Pick> has = filters.picks(TerrainStack.GROUPS[group], ground);
      for (FilterSettings.Pick pick : has) {
         Looks.Entry entry = saved.remove(pick.name);
         (pick.on ? in : here).add(new LabWidgets.PresetCell(pick.name, pick.on, kindOf(pick.land, pick.filters.size()), tipOf(pick.land, pick.filters.size()), new LabPreview.Trial(pick.name, group, zone, pick.land, pick.filters), () -> {
            pick.on = !pick.on;
            this.rebuild(false);
         }, () -> this.load(filters, group, zone, pick.name, pick.land, pick.filters), () -> this.delete(filters, where, pick, entry)));
      }
      int on = in.size();
      saved.forEach((name, entry) -> here.add(this.offer(filters, group, zone, name, kindOf(entry.land(), entry.filters().size()), entry)));
      for (Looks.Entry e : Looks.all()) {
         boolean untagged = e.zone().isEmpty();
         if (e.climate().isEmpty() && (untagged || e.zone().equals(ground)) && !e.fits(climate, ground) && has.stream().noneMatch(p -> p.name.equals(e.name()))) {
            any.add(this.offer(filters, group, zone, e.name(), untagged ? "untagged" : kindOf(e.land(), e.filters().size()), e));
         }
      }
      for (int g = 1; g < TerrainStack.GROUPS.length; g++) {
         for (Looks.Entry e : Looks.all()) {
            String name = e.name() + " (" + CLIMATE_TABS[g] + ")";
            if (g != group && e.fits(TerrainStack.GROUPS[g], ground) && has.stream().noneMatch(p -> p.name.equals(name))) {
               elsewhere.add(this.offer(filters, group, zone, name, "", e));
            }
         }
      }
      this.left.addWidget(new LabWidgets.Header("Presets", "(premade filters for " + TerrainStack.ZONE_NAMES[zone] + " in " + (group == 0 ? "every" : CLIMATE_TABS[group]) + " climate)",
         group == 0 ? "Rest the mouse on one to see it, click to load it." : on == 0 ? "None chosen: worlds use the filters above" + (zone != 1 && filters.picks(climate, "mountains").stream().anyMatch(p -> p.on && !p.land.isEmpty() && !p.land.startsWith("made_")) ? " (not on real places)." : ".")
            : on == 1 ? "Worlds use this one." : "Worlds pick one of these " + on + " for each mountain range."));
      this.addCells(in);
      int count = here.size() + any.size() + elsewhere.size();
      if (count > 0) {
         this.addGrid(new Grid(new String[]{others ? "\u25B2  Hide the rest" : "\u25BC  " + (group == 0 ? "Show " : on == 0 ? "Choose from " : "Add from ") + count + " more " + made + " presets"}, null, 1, others ? 0 : -1, i -> {
            others = !others;
            unfolded = 0;
            this.rebuild(false);
         }), new String[]{"Rest the mouse on a preset to see it in the preview. Tick it to let worlds use it."});
      }
      if (others) {
         if (!here.isEmpty()) {
            this.left.addWidget(new LabWidgets.Header(capital(made) + " presets", group == 0 ? "" : "for " + CLIMATE_TABS[group], ""));
            this.addCells(here);
         }
         this.fold(made + " presets for any climate", any, 1);
         this.fold(made + " presets from other climates", elsewhere, 2);
      }
      List<String> labels = new ArrayList<>(), tips = new ArrayList<>();
      List<Runnable> acts = new ArrayList<>();
      if (where.equals(undoWhere)) {
         labels.add("Undo load");
         tips.add("Brings back the filters that were here before the preset was loaded.");
         acts.add(() -> this.unload(filters));
      }
      if (Looks.deletedName() != null || deletedPick != null) {
         labels.add("Undo delete");
         tips.add("Brings back " + (deletedPick != null ? deletedPick.name : Looks.deletedName()) + ".");
         acts.add(() -> {
            try {
               Looks.undelete();
            } catch (IOException e) {
               message = "Could not bring it back: " + e.getMessage();
            }
            if (deletedPick != null) {
               filters.picks.computeIfAbsent(deletedWhere, k -> new ArrayList<>()).add(deletedPick);
               deletedPick = null;
            }
            message = "";
         });
      }
      int hidden = Looks.hiddenCount();
      if (hidden > 0 && others) {
         labels.add("Restore built-in (" + hidden + ")");
         tips.add("Presets that came with the mod and were deleted come back.");
         acts.add(() -> {
            try {
               Looks.showHidden();
            } catch (IOException e) {
               message = "Could not bring them back: " + e.getMessage();
            }
         });
      }
      if (!labels.isEmpty()) {
         this.addGrid(new Grid(labels.toArray(String[]::new), null, 1, -1, i -> {
            acts.get(i).run();
            this.rebuild(false);
         }), tips.toArray(String[]::new));
      }
      if (!message.isEmpty()) {
         this.left.addWidget(PresetWidgets.createLabel(Component.literal(message)));
      }
   }

   private static final String[] GROUND_NAMES = {"all-ground", "mountain", "lowland", "steep-ground", "flat-ground"};

   private static String capital(String text) {
      return Character.toUpperCase(text.charAt(0)) + text.substring(1);
   }

   private static String kindOf(String land, int filters) {
      return land.isEmpty() ? filters == 0 ? "as it is" : "filters" : land.startsWith("made_") ? "land + filters" : "real place";
   }

   /** Which of the further parts of the list are open: 1 those for any climate, 2 those of the other climates. */
   private static int unfolded;

   /** A part of the list behind a line to click. */
   private void fold(String title, List<LabWidgets.PresetCell> cells, int part) {
      if (cells.isEmpty()) {
         return;
      }
      boolean open = (unfolded & part) != 0;
      this.addGrid(new Grid(new String[]{(open ? "\u25B2  " : "\u25BC  ") + cells.size() + " " + title}, null, 1, open ? 0 : -1, i -> {
         unfolded ^= part;
         this.rebuild(false);
      }));
      if (open) {
         this.addCells(cells);
      }
   }

   private void addCells(List<LabWidgets.PresetCell> cells) {
      for (int i = 0; i < cells.size(); i += 2) {
         this.left.addWidget(new LabWidgets.PresetRow(cells.subList(i, Math.min(cells.size(), i + 2)).toArray(LabWidgets.PresetCell[]::new), 2, trial -> {
            if (this.preview != null) {
               this.preview.hover(trial);
            }
         }));
      }
   }

   /** A preset not chosen here: ticked, it becomes one of this kind of ground's. */
   private LabWidgets.PresetCell offer(FilterSettings filters, int group, int zone, String name, String tag, Looks.Entry entry) {
      String where = FilterSettings.ground(TerrainStack.GROUPS[group], TerrainStack.ZONES[zone]), land = zone > 2 ? "" : entry.land();
      return new LabWidgets.PresetCell(name, group == 0 ? null : false, tag, tipOf(land, entry.filters().size()), new LabPreview.Trial(name, group, zone, land, entry.filters()), () -> {
         filters.picks.computeIfAbsent(where, k -> new ArrayList<>()).add(new FilterSettings.Pick(name, true, land, entry.filters()));
         this.rebuild(false);
      }, () -> this.load(filters, group, zone, name, land, entry.filters()), () -> this.delete(filters, where, null, entry));
   }

   private static String tipOf(String land, int filters) {
      String what = land.isEmpty() ? "" : land.startsWith("made_") ? "Land of " + landTitle(land) : "Land of a real place: " + landTitle(land);
      return (what.isEmpty() ? "" : what + (filters > 0 ? ", with " : ". ")) + (filters > 0 ? filters + (filters == 1 ? " filter. " : " filters. ") : "")
         + "Click to load it into the filters above, to see or change it.";
   }

   /** Puts a preset's filters and land in the place of those set here. */
   private void load(FilterSettings filters, int group, int zone, String name, String land, Map<String, FilterSettings.StackEntry> from) {
      String climate = TerrainStack.GROUPS[group], where = FilterSettings.ground(climate, TerrainStack.ZONES[zone]);
      UNDO.clear();
      undoWhere = where;
      undoLand = group == 0 || zone > 2 ? null : filters.land.getOrDefault(landKey(climate, zone), "");
      filters.stack.forEach((key, entry) -> {
         if (key.startsWith(where + "/")) {
            UNDO.put(key, entry.copy());
         }
      });
      filters.stack.keySet().removeIf(key -> key.startsWith(where + "/"));
      from.forEach((kind, entry) -> {
         FilterSettings.StackEntry mine = entry.copy();
         mine.where = TerrainStack.ZONES[zone];
         filters.stack.put(where + "/" + kind, mine);
      });
      if (undoLand != null) {
         if (land.isEmpty()) {
            filters.land.remove(landKey(climate, zone));
         } else {
            filters.land.put(landKey(climate, zone), land);
         }
      }
      presetName = name;
      message = "Loaded " + name + ".";
      category = 0;
      opened = "";
      this.rebuild(false);
   }

   private void unload(FilterSettings filters) {
      String where = undoWhere;
      filters.stack.keySet().removeIf(key -> key.startsWith(where + "/"));
      filters.stack.putAll(UNDO);
      if (undoLand != null) {
         String key = where.endsWith("@mountains") ? where.substring(0, where.indexOf('@')) : where;
         if (undoLand.isEmpty()) {
            filters.land.remove(key);
         } else {
            filters.land.put(key, undoLand);
         }
      }
      UNDO.clear();
      undoWhere = null;
      message = "";
   }

   private void delete(FilterSettings filters, String where, FilterSettings.Pick pick, Looks.Entry entry) {
      deletedWhere = where;
      deletedPick = pick;
      if (pick != null) {
         filters.picks.getOrDefault(where, new ArrayList<>()).remove(pick);
      }
      try {
         if (entry != null) {
            Looks.delete(entry);
         }
         message = "Deleted " + (pick != null ? pick.name : entry.name()) + ".";
      } catch (IOException e) {
         message = "Could not delete it: " + e.getMessage();
      }
      this.rebuild(false);
   }

   /** Saves what is set here as a preset, for this world preset too. */
   private void save(FilterSettings filters, int group, int zone) {
      String climate = TerrainStack.GROUPS[group], ground = TerrainStack.ZONES[zone], where = FilterSettings.ground(climate, ground);
      Map<String, FilterSettings.StackEntry> now = new LinkedHashMap<>();
      List<String> run = filters.runOrder();
      List<TerrainStack.Kind> kinds = new ArrayList<>(Arrays.asList(TerrainStack.Kind.values()));
      kinds.sort(Comparator.comparingInt(k -> run.indexOf(key(group, zone, k))));
      for (TerrainStack.Kind kind : kinds) {
         FilterSettings.StackEntry e = filters.stack.get(key(group, zone, kind));
         if (e != null && e.strength > 0.0F) {
            now.put(kind.id(), e.copy());
         }
      }
      String land = ownLand(filters, group, zone);
      if (now.isEmpty() && land.isEmpty()) {
         message = "Nothing is switched on here to save.";
         return;
      }
      try {
         Looks.Entry entry = Looks.save(presetName, group == 0 ? "" : climate, ground, CLIMATE_TABS[group] + " " + TerrainStack.ZONE_NAMES[zone], land, now);
         if (group > 0) {
            List<FilterSettings.Pick> list = filters.picks.computeIfAbsent(where, k -> new ArrayList<>());
            int at = 0;
            while (at < list.size() && !list.get(at).name.equals(entry.name())) {
               at++;
            }
            if (at < list.size()) {
               list.set(at, entry.pick());
            } else {
               list.add(entry.pick());
            }
         }
         message = "Saved as " + entry.name() + (group > 0 ? ", and ticked." : ".");
         presetName = "";
         tool = -1;
      } catch (IOException | RuntimeException e) {
         message = "Could not save: " + e.getMessage();
      }
   }

   private static final String[] EXTRA_TIPS = {
      "Gullies down the mountainsides, with gravel and bare soil where water runs.",
      "Tilted layers of rock that suit the climate, in place of the usual ones.",
      "Uneven biome borders, salt lakes only on level ground, no forest above the tree line.",
      "No pits far inland, lakes in low basins, beaches only by the shore, and a spawn on dry land."
   };

   /** The one switch for everything on the page but rivers, lakes and glaciers. */
   private void buildSwitch(FilterSettings filters) {
      boolean on = filters.enabled;
      Component label = LabWidgets.text("Additional Filters").append(": ")
         .append(LabWidgets.text(on ? "Enabled" : "Disabled").withStyle(on ? ChatFormatting.GREEN : ChatFormatting.RED));
      Button button = Button.builder(label, b -> {
         if (filters.enabled) {
            filters.enabled = false;
         } else {
            filters.enable();
         }
         message = "";
         this.rebuild(true);
      }).build();
      button.setTooltip(LabWidgets.tip("Additional Filters", "Switches everything on this page on or off at once: filters, presets, real land, zones, gullies, rock beds, biome borders, "
         + "land fixes and land from add-ons. What you have set is kept. Rivers, lakes and glaciers have their own switches."));
      this.left.addWidget(button);
      if (!on) {
         this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Everything here is off. Your settings are kept.")));
      }
   }

   private void buildRiversAndGlaciers(FilterSettings filters) {
      FilterSettings.Extras e = filters.extras;
      this.left.addWidget(new LabWidgets.Header("Rivers and glaciers", "(whole world)", "These are not part of the switch at the top."));
      this.addGrid(new Grid(new String[]{(e.rivers ? "[x]" : "[  ]") + " Finished rivers"}, new boolean[]{e.rivers}, 1, -1, i -> {
         e.rivers = !e.rivers;
         this.rebuild(false);
      }), new String[]{"Side rivers join facing downstream, steep runs become small waterfalls, and rivers widen on their way to the sea."});
      this.buildGlaciers(filters.glaciers);
   }

   private void buildExtras(FilterSettings.Extras e) {
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("Whole world. New land only; the preview shows the gullies.")));
      boolean[] on = {e.gullies, e.rockBeds, e.biomes, e.landFixes};
      String[] names = {"Gullies", "Rock beds", "Biome borders", "Land fixes"}, shown = new String[on.length];
      for (int i = 0; i < on.length; i++) {
         shown[i] = (on[i] ? "[x] " : "[  ] ") + names[i];
      }
      this.addGrid(new Grid(shown, on, 2, -1, i -> {
         switch (i) {
            case 0 -> e.gullies = !e.gullies;
            case 1 -> e.rockBeds = !e.rockBeds;
            case 2 -> e.biomes = !e.biomes;
            default -> e.landFixes = !e.landFixes;
         }
         this.rebuild(false);
      }), EXTRA_TIPS);
   }

   private void buildGlaciers(FilterSettings.Glaciers g) {
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("The preview does not draw glaciers.")));
      this.addGrid(new Grid(new String[]{(g.on ? "[x]" : "[  ]") + " Glaciers"}, new boolean[]{g.on}, 1, -1, i -> {
         g.on = !g.on;
         this.rebuild(false);
      }));
      if (!g.on) {
         return;
      }
      this.left.addWidget(PresetWidgets.createLabel(LabWidgets.text("At most, in each 6144 block square (about a range):")));
      this.addGrid(new Grid(new String[]{"1", "2", "3", "4"}, null, 1, g.count - 1, i -> {
         g.count = i + 1;
         this.rebuild(false);
      }));
      this.left.addWidget(PresetWidgets.createFloatSlider(g.reach, 0.0F, 1.0F, "gui.slider.freeterraforged.glacier.reach", (slider, value) -> {
         g.reach = (float)slider.scaleValue(value);
         return value;
      }));
      this.left.addWidget(PresetWidgets.createFloatSlider(g.thickness, 0.0F, 1.0F, "gui.slider.freeterraforged.glacier.thickness", (slider, value) -> {
         g.thickness = (float)slider.scaleValue(value);
         return value;
      }));
      this.left.addWidget(PresetWidgets.createFloatSlider(g.cold, 0.0F, 1.0F, "gui.slider.freeterraforged.glacier.cold", (slider, value) -> {
         g.cold = (float)slider.scaleValue(value);
         return value;
      }));
      this.left.addWidget(PresetWidgets.createFloatSlider(g.crevasses, 0.0F, 1.0F, "gui.slider.freeterraforged.glacier.crevasses", (slider, value) -> {
         g.crevasses = (float)slider.scaleValue(value);
         return value;
      }));
      this.addGrid(new Grid(new String[]{(g.tunnels ? "[x]" : "[  ]") + " Ice tunnels", (g.meltwater ? "[x]" : "[  ]") + " Meltwater lake and river"}, new boolean[]{g.tunnels, g.meltwater}, 1, -1, i -> {
         if (i == 0) {
            g.tunnels = !g.tunnels;
         } else {
            g.meltwater = !g.meltwater;
         }
         this.rebuild(false);
      }));
   }

   private static void takeAll(FilterSettings.StackEntry to, FilterSettings.StackEntry from) {
      to.strength = from.strength;
      to.size = from.size;
      to.shape = from.shape;
      to.level = from.level;
      to.a = from.a;
      to.b = from.b;
      to.vary = from.vary;
      to.invert = from.invert;
      to.place = from.place;
      to.placeSize = from.placeSize;
      to.cover = from.cover;
      to.fade = from.fade;
      to.bleed = from.bleed;
      to.takeRest(from);
   }

   private static void clear(FilterSettings filters, int group, int zone) {
      for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
         FilterSettings.StackEntry e = filters.stack.get(key(group, zone, kind));
         if (e != null) {
            e.strength = 0.0F;
         }
      }
      if (group > 0 && zone <= 2) {
         filters.land.remove(landKey(TerrainStack.GROUPS[group], zone));
      }
   }

   /** The tools: a line to pick one from, and what the one that is open needs. */
   private void buildTools(FilterSettings filters, int group, int zone) {
      String here = TerrainStack.ZONE_NAMES[zone] + " in " + CLIMATE_TABS[group];
      this.left.addWidget(new LabWidgets.Header("Tools", "(for " + here + ")", ""));
      this.addFit(new String[]{"Save as preset", "Copy to climate", "Randomize", "Clear", "Whole world..."}, null, tool, new String[]{
         "Keeps the filters and land set here as a preset, in the list below and in every other world preset.",
         "Gives another climate all filters of " + CLIMATE_TABS[group] + ", for every kind of ground.",
         "Sets a few filters at random for " + here + ".", "Switches off all filters of " + here + ".",
         "Tools for all climates at once, and the test-plots world."
      }, i -> {
         if (i == 2 || i == 3) {
            clear(filters, group, zone);
            if (i == 2) {
               randomize(filters, group, zone, 2 + new Random().nextInt(4), new Random());
            }
            category = 0;
            tool = -1;
         } else {
            tool = tool == i ? -1 : i;
         }
         this.rebuild(false);
      });
      if (tool == 0) {
         EditBox nameBox = PresetWidgets.createEditBox(Minecraft.getInstance().font, text -> presetName = text, LabWidgets.text("Name of the preset"));
         nameBox.setValue(presetName);
         this.left.addWidget(nameBox);
         this.left.addWidget(Button.builder(Component.literal("Save " + here), button -> {
            this.save(filters, group, zone);
            this.rebuild(false);
         }).build());
      } else if (tool == 1) {
         String[] targets = new String[7];
         for (int g = 0; g < 7; g++) {
            targets[g] = g == group ? "-" : CLIMATE_TABS[g];
         }
         this.addFit(targets, null, -1, null, target -> {
            if (target == group) {
               return;
            }
            for (int z = 0; z < TerrainStack.ZONES.length; z++) {
               for (TerrainStack.Kind kind : TerrainStack.Kind.values()) {
                  takeAll(filters.stackEntry(groupName(target), TerrainStack.ZONES[z], kind.id()), filters.stackEntry(groupName(group), TerrainStack.ZONES[z], kind.id()));
               }
            }
            TerrainStack.editorGroup = target;
            category = 0;
            tool = -1;
            this.rebuild(false);
         });
      } else if (tool == 4) {
         this.addFit(new String[]{(filters.testPlots ? "[x]" : "[ ]") + " Test-plots world", (filters.split ? "[x]" : "[ ]") + " Split big ranges", "Randomize EVERYTHING", "Real-world defaults", "Clear EVERYTHING"}, null, -1, new String[]{
            "Lays the world out in squares of " + TestPlots.SIZE + " blocks, each climate in its own, to try filters. Not for playing.",
            "Mountains that go on for many kilometres get another preset every 5 kilometres or so. Off: one for the whole range.",
            "Every climate and every kind of ground gets filters at random. Presets are unticked.",
            "Every climate's mountains and lowlands get filters fitted to a real region. Presets are unticked.",
            "Switches off every filter of every climate. Presets are unticked."
         }, i -> {
            if (i == 1) {
               filters.split = !filters.split;
               this.rebuild(false);
               return;
            }
            if (i == 0) {
               filters.testPlots = !filters.testPlots;
               this.rebuild(false);
               return;
            }
            filters.stack.values().forEach(e -> e.strength = 0.0F);
            filters.land.clear();
            filters.picks.values().forEach(list -> list.forEach(p -> p.on = false));
            Random random = new Random();
            for (int g = 1; g < TerrainStack.GROUPS.length; g++) {
               if (i == 2) {
                  // every climate gets its own mix: a few filters over all its land, and often some just for its mountains, steep or flat ground
                  randomize(filters, g, 0, 2 + random.nextInt(2), random);
                  randomize(filters, g, 1, 1 + random.nextInt(2), random);
                  for (int z = 2; z < TerrainStack.ZONES.length; z++) {
                     randomize(filters, g, z, random.nextInt(2), random);
                  }
               }
               for (int z = 1; z <= 2 && i == 3; z++) {
                  Map<String, FilterSettings.StackEntry> look = Looks.real(TerrainStack.GROUPS[g] + "_" + TerrainStack.ZONES[z]);
                  for (Map.Entry<String, FilterSettings.StackEntry> from : look == null ? Set.<Map.Entry<String, FilterSettings.StackEntry>>of() : look.entrySet()) {
                     takeAll(filters.stackEntry(groupName(g), TerrainStack.ZONES[z], from.getKey()), from.getValue());
                  }
               }
            }
            category = 0;
            this.rebuild(false);
         });
      }
   }

   @Override
   public Component title() {
      return Component.translatableWithFallback("freeterraforged.gui.terrainFilters.title", "Additional Filters");
   }

   @Override
   public Optional<Page> previous() {
      return Optional.of(new IslandSettingsPage(this.screen));
   }

   @Override
   public Optional<Page> next() {
      return Optional.of(new MiscellaneousPage(this.screen));
   }
}
