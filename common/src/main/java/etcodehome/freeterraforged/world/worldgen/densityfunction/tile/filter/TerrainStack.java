package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.MountainRanges;
import etcodehome.freeterraforged.world.worldgen.noise.NoiseUtil;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi.VoronoiRiverGenerator;

/**
 * A stack of terrain filters, run in a fixed order before the general droplet erosion. Every filter works on the tile's
 * heights in blocks, is positioned by world coordinates (so neighbouring tiles agree), and reaches at most about one
 * chunk sideways, which is the border a tile carries. Each filter has a strength, a size, a shape and a climate it acts in.
 */
public final class TerrainStack {
   public enum Kind {
      // general / design
      FLATTEN("General", "Flatten"),
      CURVE("Design", "Curve"),
      CUTOFF("Design", "Cutoff"),
      VORONOI("Design", "Voronoi"),
      // effect
      ANGLE_BLUR("Effect", "Angle Blur"),
      BALLOON("Effect", "Balloon"),
      BLOCKS("Effect", "Blocks"),
      CRATER("Effect", "Crater"),
      DEFLATE("Effect", "Deflate"),
      DENOISE("Effect", "Denoise"),
      DISTORTION("Effect", "Distortion"),
      HEXAGONS("Effect", "Hexagons"),
      INFLATE("Effect", "Inflate"),
      KUWAHARA("Effect", "Kuwahara"),
      RIDGED("Effect", "Ridged"),
      RUGGED("Effect", "Rugged"),
      SCATTER("Effect", "Scatter"),
      SHORE("Effect", "Shore"),
      SMOOTH("Effect", "Smooth"),
      SMOOTH_RIDGES("Effect", "Smooth Ridges"),
      SPIKE_REMOVAL("Effect", "Spike Removal"),
      SQUEEZE("Effect", "Squeeze"),
      STRATA("Effect", "Strata"),
      LEDGES("Effect", "Ledges"),
      SWIRL("Effect", "Swirl"),
      WASHED_OFF("Effect", "Washed Off"),
      // noise
      NOISE_BILLOW("Noise", "Billow"),
      NOISE_GABOR("Noise", "Gabor"),
      NOISE_PERLIN("Noise", "Perlin"),
      NOISE_PHASOR("Noise", "Phasor"),
      NOISE_RIDGED("Noise", "Ridged"),
      NOISE_SIMPLEX("Noise", "Simplex"),
      NOISE_VALUE("Noise", "Value"),
      NOISE_VORONOI("Noise", "Voronoi"),
      NOISE_WAVE("Noise", "Wave"),
      NOISE_WHITE("Noise", "White"),
      // arid
      CANYON("Arid", "Canyon"),
      CHIPPED("Arid", "Chipped"),
      CLIFFS("Arid", "Cliffs"),
      DUNES("Arid", "Dunes"),
      ROCKY_CLIFFS("Arid", "Rocky Cliffs"),
      ROCKY_HARD("Arid", "Rocky Hard"),
      ROCKY_LAYERS("Arid", "Rocky Layers"),
      ROCKY_PLATEAUS("Arid", "Rocky Plateaus"),
      ROCKY_SHARP("Arid", "Rocky Sharp"),
      ROCKY_WIDE("Arid", "Rocky Wide"),
      // terrace
      TERRACE_SIMPLE("Terrace", "Simple"),
      TERRACE_IRREGULAR("Terrace", "Irregular"),
      TERRACE_STEEP("Terrace", "Steep"),
      // drift
      ANGLE_BREAK("Drift", "Angle Break"),
      WIND("Drift", "Wind"),
      STREAKS("Drift", "Streaks"),
      // basic erosion
      HYDRAULIC("Basic Erosion", "Hydraulic"),
      RIDGED_FLOWS("Basic Erosion", "Ridged Flows"),
      ROCKY("Basic Erosion", "Rocky"),
      SOFT_FLOWS("Basic Erosion", "Soft Flows"),
      // advanced erosion
      HYDRAULIC_SEDIMENT("Advanced Erosion", "Hydraulic Sediment"),
      SEDIMENT_FLOWS("Advanced Erosion", "Sediment Flows"),
      THIN_FLOWS("Advanced Erosion", "Thin Flows"),
      WIDE_FLOWS("Advanced Erosion", "Wide Flows"),
      EROSION("Advanced Erosion", "Erosion"),
      // sediment
      FILL_SOFT("Sediment", "Fill Soft"),
      MUD("Sediment", "Mud"),
      TALUS("Sediment", "Talus"),
      ADD_SET("General", "Add / Set");

      public final String category;
      public final String label;

      Kind(String category, String label) {
         this.category = category;
         this.label = label;
      }

      public String id() {
         return this.name().toLowerCase(Locale.ROOT);
      }
   }

   /** Where a filter acts. */
   public enum Where {
      EVERYWHERE,
      COLD_DRY,
      COLD_WET,
      TEMPERATE_DRY,
      TEMPERATE_WET,
      HOT_DRY,
      HOT_WET,
      COLD,
      TEMPERATE,
      HOT,
      DRY,
      WET,
      MOUNTAINS,
      LOWLANDS,
      STEEP,
      FLAT
   }

   /** The filter groups: everywhere first, then the six climates in the order of FilterSettings.Climate. */
   public static final String[] GROUPS = {"all", "cold_dry", "cold_wet", "temperate_dry", "temperate_wet", "hot_dry", "hot_wet"};
   public static final String[] GROUP_NAMES = {"Everywhere", "Cold & Dry", "Cold & Wet", "Temperate & Dry", "Temperate & Wet", "Hot & Dry", "Hot & Wet"};
   /** Where on the land a set of filters acts; each climate has one set per zone. */
   public static final String[] ZONES = {"everywhere", "mountains", "lowlands", "steep", "flat"};
   public static final String[] ZONE_NAMES = {"Everywhere", "Mountains", "Lowlands", "Steep", "Flat"};
   public static volatile int editorZone = 0;
   /** The group the preset editor is showing; its preview treats the whole picture as that climate. Never read by a world. */
   public static volatile int editorGroup = 0;
   /** Set only on the editor's preview thread while it builds a generator. */
   public static final ThreadLocal<Integer> PREVIEW_GROUP = new ThreadLocal<>();
   /** The preset of that climate the editor is showing (0 the first), and the one its preview thread builds with. */
   public static volatile int editorSlot = 0;
   public static final ThreadLocal<Integer> PREVIEW_SLOT = new ThreadLocal<>();
   /** The land before any optional filter, at any point: what the coarser scales are worked out from. Heights as in a Cell. */
   /**
    * How long the filters may work on one tile, in nanoseconds. A chunk the player stands in waits for its tile, so a
    * tile the filters cannot finish in time keeps what they did and goes without the rest, rather than hold up the game.
    */
   static final long TILE_BUDGET = 8_000_000_000L;
   /** For tests: when set, gets a copy of the land at named steps (step, grid x0, grid z0, grid size, cell size, values). */
   public static volatile Consumer<Object[]> TRACE = null;

   static void trace(String step, int x0, int z0, int n, int cs, float[] values) {
      Consumer<Object[]> t = TRACE;
      if (t != null) {
         t.accept(new Object[]{step, x0, z0, n, cs, values.clone()});
      }
   }
   static final AtomicInteger SLOW_TILES = new AtomicInteger();

   /** Says once in a while (into the game log) where a tile ran out of time, and with which filter. */
   static void slowTile(Work w, String what, long nanos) {
      int count = SLOW_TILES.incrementAndGet();
      if (count <= 20 || count % 100 == 0) {
         FTFCommon.LOGGER.warn("Terrain filters: the tile at block {} {} took {} ms and stopped at {} (slow tile {}); the rest of its filters were left out", w.x0, w.z0, nanos / 1_000_000L, what, count);
      }
   }

   public interface HeightSource {
      float height(float x, float z);
   }

   /**
    * The climate regions around a point, up to four, each as temperature, moisture, closeness (1 inside it or on its
    * edge, 0 "reach" blocks into a neighbour) and its centre's world x and z; out[20] is free for the source's own use.
    * A source may give whole regions one climate each, which switches at their edge from one block to the next; filters that follow
    * climate are blended across the edge with this instead of stopping in a wall.
    */
   public interface ClimateSource {
      int regions(float x, float z, float reach, float[] out);
   }

   /**
    * How far, in blocks, a climate's filters carry past its region's edge when both sides stand level. The higher side
    * carries up to twice as far down into the lower one, the lower side half as far up into the higher: a mountain
    * range's character fades out down its foothills rather than the lowland's reaching up into it.
    */
   public static final float CLIMATE_BLEND = 192.0F;
   /** The climate is looked up on a grid this many blocks apart, lined up with the world. */
   static final int CSTEP = 4;
   private volatile ClimateSource climateSource;

   public TerrainStack climate(ClimateSource source) {
      this.climateSource = source;
      return this;
   }

   /** Blocks per cell and vertical compression of each scale, and how far (in cells) a scale looks past the tile. */
   public static final int[] CELL = {1, 2, 4, 8, 16};
   public static final float[] VERTICAL = {1.0F, 1.4142F, 2.0F, 2.8284F, 4.0F};
   /** Each level's own random numbers: the 1, 4 and 16 block levels keep the ones they had when there were only those three. */
   static final int[] SEED_INDEX = {0, 3, 1, 4, 2};
   /** Time spent in each filter, when profiling is switched on (for tests): filter and level, nanoseconds. */
   public static ConcurrentHashMap<String, Long> PROFILE = null;
   static final int MARGIN = 48;
   /** For tests only: when set, the drainage erosion adds up what it cut [0], what it laid down [1] and what was on offer to lay down [2]. */
   public static double[] BALANCE;
   static final ThreadLocal<Work> WORK = ThreadLocal.withInitial(Work::new);
   static final ThreadLocal<Work> COARSE = ThreadLocal.withInitial(Work::new);
   private final List<FilterSettings.StackEntry> entries = new ArrayList<>();
   private final List<Kind> kinds = new ArrayList<>();
   private final List<Integer> groups = new ArrayList<>();
   private final int forced;
   private final int forcedSlot;
   /** How many presets each climate has (1: none to choose from). */
   private final int[] slots = new int[GROUPS.length];
   /** The presets of each climate that are switched on, which the ranges draw from. */
   private final int[][] drawn = new int[GROUPS.length][];
   private final int seed;
   private final float unit;
   private final float sea;

   /** How much of a filter a cell takes: less on terrain that resists erosion and in river beds. */
   static float strength(Cell cell) {
      float strengthModifier = 1.0F;
      float erosionModifier = cell.terrain.erosionModifier();
      if (erosionModifier != 1.0F) {
         float alpha = NoiseUtil.map(cell.terrainRegionEdge, 0.0F, 0.15F, 0.15F);
         strengthModifier = NoiseUtil.lerp(1.0F, erosionModifier, alpha);
      }

      if (cell.riverMask < 0.1F) {
         strengthModifier *= NoiseUtil.map(cell.riverMask, 0.002F, 0.1F, 0.098F);
      }

      return strengthModifier;
   }

   /** The settings it runs by: in a world every climate's presets drawn up as sets (FilterSettings.forWorld). */
   public final FilterSettings settings;

   public TerrainStack(FilterSettings given, Levels levels, int seed) {
      Integer alone = PREVIEW_GROUP.get();
      FilterSettings filters = this.settings = alone != null && alone >= 1 && alone <= 6 ? given : given.forWorld();
      this.seed = seed * 31 + 977;
      this.unit = levels.unit;
      this.sea = levels.water / levels.unit;

      Integer preview = PREVIEW_GROUP.get();
      this.forced = preview != null && preview >= 1 && preview <= 6 ? preview : 0;
      Integer previewSlot = PREVIEW_SLOT.get();
      this.forcedSlot = this.forced > 0 && previewSlot != null ? previewSlot : 0;
      for (int i = 0; i < GROUPS.length; i++) {
         this.slots[i] = filters.presetCount(GROUPS[i]);
         String name = GROUPS[i];
         this.drawn[i] = IntStream.range(0, this.slots[i]).filter(s -> filters.presetOn(name, s)).toArray();
         if (this.drawn[i].length == 0) {
            this.drawn[i] = new int[]{0};
         }
      }

      for (int g = 1; g < GROUPS.length; g++) {
         for (int s = 0; s < FilterSettings.PRESETS; s++) {
            String name = FilterSettings.presetGroup(GROUPS[g], s), land = filters.land.get(name);
            // (land cut from a world of ours keeps the climate's own filters: they were made for such land)
            this.placed[g + s * GROUPS.length] = land != null && !land.startsWith("made_");
            this.places |= land != null || filters.land.containsKey(name + "@lowlands");
         }
      }

      for (String key : filters.runOrder()) {
         String head = key.contains("/") ? key.substring(0, key.indexOf('/')) : "all";
         String id = key.substring(key.indexOf('/') + 1);
         String zone = head.contains("@") ? head.substring(head.indexOf('@') + 1) : "everywhere";
         String group = head.contains("@") ? head.substring(0, head.indexOf('@')) : head;
         int slot = 0;
         if (group.indexOf('~') > 0) {
            slot = Integer.parseInt(group.substring(group.indexOf('~') + 1)) - 1;
            group = group.substring(0, group.indexOf('~'));
         }
         int g = Arrays.asList(GROUPS).indexOf(group);
         if (g >= 0) {
            g += slot * GROUPS.length;
         }
         Kind kind = null;

         for (Kind k : Kind.values()) {
            if (k.id().equals(id)) {
               kind = k;
            }
         }

         FilterSettings.StackEntry stored = filters.stack.get(key);
         if (g < 0 || kind == null || stored == null || stored.off) {
            // a filter switched off for now (on the Active tab) keeps its settings but does nothing
            continue;
         }

         // Swirl and Strata are shapes of a set size in blocks (a spiral, a set of lines): repeating them at every scale
         // would only stack copies of different sizes into noise. They run once, at full resolution, with their strongest
         // scale's share (for a swirl the scale picks how far it reaches).
         if (kind == Kind.SWIRL || kind == Kind.STRATA) {
            int best = 0;
            float sum = 0.0F;

            for (int level = 0; level < FilterSettings.StackEntry.LEVELS; level++) {
               sum += stored.step(level);
               if (stored.step(level) > stored.step(best)) {
                  best = level;
               }
            }

            if (sum > 0.0F) {
               FilterSettings.StackEntry entry = stored.copy();
               entry.level = best;
               entry.steps = null;
               entry.strength = stored.strength * Math.min(1.0F, sum);
               if (!zone.equals("everywhere")) {
                  entry.where = zone;
               }

               this.kinds.add(kind);
               this.entries.add(entry);
               this.groups.add(g);
            }

            continue;
         }

         // a filter spread over several scales runs once at each, with that scale's share of its strength
         for (int level = FilterSettings.StackEntry.LEVELS - 1; level >= 0; level--) {
            float share = stored.step(level);
            if (share > 0.0F) {
               FilterSettings.StackEntry entry = stored.copy();
               entry.level = level;
               entry.steps = null;
               entry.strength = stored.strength * share;
               if (!zone.equals("everywhere")) {
                  entry.where = zone;
               }

               this.kinds.add(kind);
               this.entries.add(entry);
               this.groups.add(g);
            }
         }
      }
   }

   /** Erosion and sediment filters: they work the land the other filters shaped, so they always run after them. */
   public static boolean lastKind(Kind kind) {
      return erodes(kind) || kind == Kind.FILL_SOFT || kind == Kind.MUD || kind == Kind.TALUS;
   }

   /** The run order with the erosion and sediment filters moved after all the others, each group keeping its own order. */
   public static List<String> erosionLast(List<String> order) {
      List<String> first = new ArrayList<>();
      List<String> last = new ArrayList<>();
      for (String key : order) {
         String id = key.substring(key.indexOf('/') + 1);
         boolean late = false;
         for (Kind k : Kind.values()) {
            if (k.id().equals(id)) {
               late = lastKind(k);
            }
         }

         (late ? last : first).add(key);
      }

      first.addAll(last);
      return first;
   }

   public void apply(Filterable map) {
      this.apply(map, null);
   }

   /**
    * The stage a filter is worked out at. A swirl always runs with the single blocks, whatever scale it is set to: it
    * reads the land it twists from a grid of its own that reaches as far as it pushes, and its scale picks that grid.
    */
   private int at(int k) {
      return this.kinds.get(k) == Kind.SWIRL || this.kinds.get(k) == Kind.STRATA ? 0 : this.entries.get(k).level;
   }

   static boolean erodes(Kind kind) {
      return switch (kind) {
         case HYDRAULIC, RIDGED_FLOWS, ROCKY, SOFT_FLOWS, HYDRAULIC_SEDIMENT, SEDIMENT_FLOWS, THIN_FLOWS, WIDE_FLOWS, EROSION -> true;
         default -> false;
      };
   }

   public void apply(Filterable map, HeightSource source) {
      this.apply(map, source, false);
   }

   /** sparing: leaves the land as it is, without the last touches, where no filter acts at all. */
   public void apply(Filterable map, HeightSource source, boolean sparing) {
      long started = System.nanoTime(), planned = VoronoiRiverGenerator.planned();
      if (!this.kinds.isEmpty()) {
         Cell[] cells = map.getBacking();
         int n = map.getBlockSize().total();
         Work w = WORK.get().of(n * n);
         w.n = n;
         w.x0 = map.getBlockX();
         w.z0 = map.getBlockZ();
         w.cells = cells;
         w.sea = this.sea;
         w.seed = this.seed;
         w.cs = 1.0F;
         w.vs = 1.0F;
         w.src = source;
         w.unit = this.unit;
         w.raw = null;
         this.climateGrid(w);
         this.slotGrid(w);
         if (sparing) {
            float[] here = this.present(w);
            boolean any = false;
            for (int k = 0; k < this.kinds.size() && !any; k++) {
               any = this.reaches(w, here, this.entries.get(k), this.groups.get(k));
            }
            if (!any) {
               return;
            }
         }
         this.protection(w);

         for (int i = 0; i < cells.length; i++) {
            w.h[i] = cells[i].height / this.unit;
            w.sed[i] = 0.0F;
            w.ero[i] = 0.0F;
         }

         w.started = started;
         w.planned = planned;
         float[] present = this.present(w);
         boolean coarse = false;

         for (int k = 0; k < this.kinds.size(); k++) {
            coarse |= this.at(k) != 0 && this.reaches(w, present, this.entries.get(k), this.groups.get(k));
         }

         // The coarse scales sample the raw land far around the tile, which costs about as much as making the tile
         // itself. Where none of their filters' climates occur in this tile nothing they do would be laid over it.
         if (source != null && coarse) {
            this.coarse(w, source, present);
         }

         // Swirls lay down their twist first, so that Strata and the noise filters drawn at full resolution can follow it
         // (their lines and patterns curve along the spiral arms) whatever order the filters run in.
         w.warpOn = false;
         for (int k = 0; k < this.kinds.size(); k++) {
            FilterSettings.StackEntry e = this.entries.get(k);
            if (this.kinds.get(k) == Kind.SWIRL && source != null && this.reaches(w, present, e, this.groups.get(k))) {
               if (w.warpX == null || w.warpX.length != w.h.length) {
                  w.warpX = new float[w.h.length];
                  w.warpZ = new float[w.h.length];
               }

               if (!w.warpOn) {
                  Arrays.fill(w.warpX, 0.0F);
                  Arrays.fill(w.warpZ, 0.0F);
               }

               w.salt = Kind.SWIRL.ordinal() * 7919 + 13;
               this.mask(w, e, this.groups.get(k));
               w.entry = e;
               w.fieldOnly = true;
               run(Kind.SWIRL, w, Math.min(1.0F, Math.abs(e.strength)), e.size, e.shape);
               w.fieldOnly = false;
            }
         }

         for (int k = 0; k < this.kinds.size(); k++) {
            FilterSettings.StackEntry e = this.entries.get(k);
            if (this.at(k) != 0 && source != null || !this.reaches(w, present, e, this.groups.get(k))) {
               continue;
            }

            Kind kind = this.kinds.get(k);
            w.salt = kind.ordinal() * 7919 + 13;
            this.mask(w, e, this.groups.get(k));
            long tp0 = PROFILE != null ? System.nanoTime() : 0L;
            if (System.nanoTime() - started - (VoronoiRiverGenerator.planned() - planned) > TILE_BUDGET) {
               slowTile(w, kind.id() + " L5", System.nanoTime() - started);
               break;
            }

            w.started = started;
            w.planned = planned;
            runEntry(kind, w, e);
            if (PROFILE != null) PROFILE.merge(kind.id() + " L5", System.nanoTime() - tp0, Long::sum);
         }

         unspike(w);
         unlip(w, cells);

         for (int i = 0; i < cells.length; i++) {
            float v = w.h[i];
            if (Float.isFinite(v)) {
               // nothing a filter does moves the ground this far: a column past it is a fault, and would stand to the sky
               float was = cells[i].height / this.unit;
               v = Math.max(was - 160.0F, Math.min(was + 160.0F, v));
               cells[i].height = Math.max(0.0F, v * this.unit);
               cells[i].sediment = cells[i].sediment + w.sed[i] * this.unit;
               cells[i].heightErosion = cells[i].heightErosion - w.ero[i] * this.unit;
            }
         }
      }
   }

   /**
    * The last word on cliff tops, whatever filters ran and in whatever mix. A column at the top of a drop (4 blocks or
    * more within 2, where the raw land drops too) may stand above the ground 3 blocks behind it by no more than it did in the raw land; past that it
    * is lowered back. Filters lower plateaus and leave their edges, or lift edges and not plateaus, in many small ways
    * and mixes (a zone that ends short of the edge, sediment, a crest lift); every one stood the edge up as a lip along
    * the cliff's top, which nature does not make: edges wear down first. Lowering only rounds an edge, so this can
    * never raise one. It reads nothing further than 3 blocks away, so neighbouring tiles agree.
    */
   static void unlip(Work w, Cell[] cells) {
      int n = w.n;
      float[] h = w.h;
      if (w.tmp == null || w.tmp.length != h.length) {
         w.tmp = new float[h.length];
      }
      float[] was = w.tmp;
      System.arraycopy(h, 0, was, 0, h.length);
      int[] dx = {1, 0, 1, 1, -1, 0, -1, -1};
      int[] dz = {0, 1, 1, -1, 0, -1, -1, 1};
      for (int z = 3; z < n - 3; z++) {
         for (int x = 3; x < n - 3; x++) {
            int i = z * n + x;
            float c = was[i];
            if (!Float.isFinite(c)) {
               continue;
            }
            float cut = 0.0F;
            for (int k = 0; k < 8; k++) {
               int drop = i + dz[k] * 2 * n + dx[k] * 2;
               int back = i - dz[k] * 3 * n - dx[k] * 3;
               // only the tops of cliffs the raw land already has: the drops a rough texture makes are its own
               if (c - was[drop] < 4.0F || (cells[i].height - cells[drop].height) / w.unit < 3.0F) {
                  continue;
               }
               float lip = c - was[back];
               if (lip <= 0.5F) {
                  continue;
               }
               float r = cells[i].height / w.unit;
               float rawLip = Math.max(0.0F, r - cells[back].height / w.unit);
               cut = Math.max(cut, lip - rawLip - 0.5F);
            }
            if (cut > 0.0F) {
               h[i] = c - cut;
               if (w.ero != null) {
                  w.ero[i] += cut;
               }
            }
         }
      }
   }

   /**
    * The filters set to a coarser scale. Each scale samples the raw land on a grid of 4 or 16 block cells that reaches
    * MARGIN cells past the tile and is lined up with the world, so neighbouring tiles work on the same cells and agree.
    * A filter runs on that grid exactly as it would on single blocks, which makes everything it does 4 or 16 times
    * wider; what it changed is then laid over the tile, smoothly, wherever the filter's climate and zone allow.
    */
   private void coarse(Work w, HeightSource source, float[] present) {
      // Each climate group works on the raw land as its own filters and those for every climate left it, never on what
      // another climate's filters did. A tile with none of a climate skips that climate's filters; the land the others
      // work on is then the same as in a neighbouring tile that runs them, so the two agree along their shared edge.
      int groupsN = GROUPS.length * FilterSettings.PRESETS;
      boolean[] runs = new boolean[groupsN];
      runs[0] = true;
      for (int k = 0; k < this.kinds.size(); k++) {
         int g = this.groups.get(k);
         if (this.at(k) != 0 && this.reaches(w, present, this.entries.get(k), g)) {
            runs[g] = true;
         }
      }

      float[][] carried = new float[groupsN][];
      int carriedN = 0;
      int carriedX0 = 0;
      int carriedZ0 = 0;
      int carriedCs = 1;

      for (int level = FilterSettings.StackEntry.LEVELS - 1; level >= 1; level--) {
         boolean needed = false;
         for (int k = 0; k < this.kinds.size(); k++) {
            needed |= this.at(k) == level && runs[this.groups.get(k)];
         }

         if (!needed) {
            // no filter of this level acts in this tile: its grid of raw land is not even sampled
            continue;
         }

         int cs = CELL[level];
         float vs = VERTICAL[level];
         int gx0 = Math.floorDiv(w.x0, cs) - MARGIN;
         int gz0 = Math.floorDiv(w.z0, cs) - MARGIN;
         int gn = (w.n + cs - 1) / cs + 2 * MARGIN + 2;
         int size = gn * gn;
         Work c = COARSE.get().of(size);
         c.n = gn;
         c.x0 = gx0;
         c.z0 = gz0;
         c.cells = null;
         c.sea = this.sea;
         c.seed = this.seed + SEED_INDEX[level] * 7717;
         c.cs = (float)cs;
         c.vs = vs;
         c.src = source;
         c.unit = this.unit;
         c.cgOn = false;
         if (c.raw == null || c.raw.length != size) {
            c.raw = new float[size];
         }
         if (c.total == null || c.total.length != size) {
            c.total = new float[size];
            c.before = new float[size];
            c.land = new float[size];
         }
         if (c.landH == null || c.landH.length != size) {
            c.landH = new float[size];
         }

         for (int z = 0; z < gn; z++) {
            for (int x = 0; x < gn; x++) {
               c.raw[z * gn + x] = rawAt(source, (gx0 + x) * cs, (gz0 + z) * cs) / this.unit;
               c.sed[z * gn + x] = 0.0F;
               c.ero[z * gn + x] = 0.0F;
            }
         }

         // each running group's change so far (blocks), carried over from the coarser levels
         float[][] tot = new float[groupsN][];
         for (int g = 0; g < groupsN; g++) {
            if (!runs[g]) {
               continue;
            }

            tot[g] = new float[size];
            if (carried[g] != null) {
               for (int z = 0; z < gn; z++) {
                  for (int x = 0; x < gn; x++) {
                     tot[g][z * gn + x] = bilinear(carried[g], carriedN, ((float)((gx0 + x) * cs) - (float)carriedX0) / (float)carriedCs, ((float)((gz0 + z) * cs) - (float)carriedZ0) / (float)carriedCs);
                  }
               }
            }
         }

         for (int k = 0; k < this.kinds.size(); k++) {
            FilterSettings.StackEntry e = this.entries.get(k);
            int g = this.groups.get(k);
            if (this.at(k) != level || !runs[g]) {
               // a filter whose climate is nowhere in this tile would be masked away to nothing here: not worked out
               continue;
            }

            float[] mine = tot[g];
            for (int z = 0; z < gn; z++) {
               for (int x = 0; x < gn; x++) {
                  int i = z * gn + x;
                  float real = c.raw[i] + mine[i];
                  c.landH[i] = real;
                  c.h[i] = this.sea + (real - this.sea) / vs;
                  boolean ring = x == 0 || z == 0 || x == gn - 1 || z == gn - 1;
                  c.land[i] = ring ? 0.0F : clamp01((real - this.sea - 1.0F) / 4.0F);
               }
            }

            Kind kind = this.kinds.get(k);
            c.salt = kind.ordinal() * 7919 + 13 + SEED_INDEX[level] * 101;
            System.arraycopy(c.land, 0, c.mask, 0, size);
            System.arraycopy(c.h, 0, c.before, 0, size);
            long tp0 = PROFILE != null ? System.nanoTime() : 0L;
            if (System.nanoTime() - w.started - (VoronoiRiverGenerator.planned() - w.planned) > TILE_BUDGET) {
               slowTile(w, kind.id() + " L" + (5 - level), System.nanoTime() - w.started);
               break;
            }

            c.started = w.started;
            c.planned = w.planned;
            runEntry(kind, c, e);
            if (PROFILE != null) PROFILE.merge(kind.id() + " L" + (5 - level), System.nanoTime() - tp0, Long::sum);

            for (int i = 0; i < size; i++) {
               float d = c.h[i] == c.h[i] && Float.isFinite(c.h[i]) ? (c.h[i] - c.before[i]) * vs : 0.0F;
               c.before[i] = d;
               if (g == 0) {
                  // a filter for every climate shapes the land all of them work on
                  for (int q = 0; q < groupsN; q++) {
                     if (tot[q] != null) {
                        tot[q][i] += d;
                     }
                  }
               } else {
                  mine[i] += d;
               }
            }

            w.salt = kind.ordinal() * 7919 + 13;
            this.mask(w, e, g);
            boolean moves = erodes(kind) || kind == Kind.TALUS || kind == Kind.FILL_SOFT || kind == Kind.MUD;
            // Smooth pulls every block toward the smoothed surface itself, not by the coarse grid's change alone: the
            // change could only shift the land, a cliff sharper than the grid kept its full height and any lip on it,
            // and the coarse smoothing near a cliff dug a trough along its foot. The smoothed surface is smooth, so the
            // grid carries it whole; each block's own detail (cliffs, lips, noise) is drawn toward it by the strength.
            float pull = kind == Kind.SMOOTH ? Math.min(1.0F, 3.0F * clamp01(c.p(kind, "strength") * Math.abs(e.strength))) : 0.0F;
            if (erodes(kind)) {
               if (w.preEro == null || w.preEro.length != w.h.length) {
                  w.preEro = new float[w.h.length];
                  w.floor = new float[w.h.length];
               }

               System.arraycopy(w.h, 0, w.preEro, 0, w.h.length);
            }

            for (int z = 0; z < w.n; z++) {
               for (int x = 0; x < w.n; x++) {
                  int i = z * w.n + x;
                  float m = w.mask[i];
                  if (m > 0.0F) {
                     float gxf = (float)(w.x0 + x) / (float)cs - (float)gx0;
                     float gzf = (float)(w.z0 + z) / (float)cs - (float)gz0;
                     float d = (pull > 0.0F
                        ? bilinear(c.before, gn, gxf, gzf) + pull * (bilinear(c.landH, gn, gxf, gzf) - w.h[i])
                        : joint(c.before, c.landH, gn, gxf, gzf, w.h[i])) * m;
                     w.h[i] += d;
                     if (moves) {
                        if (d > 0.0F) {
                           w.sed[i] += d;
                        } else {
                           w.ero[i] -= d;
                        }
                     }
                  }
               }
            }

            if (erodes(kind)) {
               // laid over the blocks smoothly, a coarse cut on a slope would spill onto the flat ground beside it:
               // block by block it too may only cut down towards the lowest ground near it
               erosionFloor(w, -1, 0.5F);
            }
         }

         carried = tot;
         carriedN = gn;
         carriedX0 = gx0 * cs;
         carriedZ0 = gz0 * cs;
         carriedCs = cs;
      }
   }

   /**
    * How far apart (blocks) a coarse cell's land and a block's may be before the cell's change stops counting there; 0 lays it on plainly.
    * Weighed so, on a steep slope cut slantwise across the grid every block took the change of a different few cells, and every coarse filter
    * of a climate added to it: ribs down the slope, a row of knobs along its top and stairs on the grid's lines. Plain, the slopes came out
    * clean, with fewer blocks standing up above them, and mountains and badlands much as before.
    */
   static final float JOINT_SIGMA = 0.0F;

   /**
    * A coarse level's change laid on one block, counting each of the 4 by 4 cells around it by the B-spline as
    * {@link #bilinear} does but also by how close that cell's land is to the block's own (joint bilateral upsampling).
    * Plain, a cell at a cliff's foot gave its change to the blocks at the cliff's top too: a filter that raised the foot
    * (sediment, a blur) raised the top edge alone, a rim standing above the ground behind it. On smooth ground every
    * cell is about as high as the block and this is the plain B-spline.
    */
   static float joint(float[] a, float[] land, int n, float x, float z, float here) {
      if (!(JOINT_SIGMA > 0.0F)) {
         return bilinear(a, n, x, z);
      }
      x = Math.max(1.0F, Math.min((float)n - 2.001F, x));
      z = Math.max(1.0F, Math.min((float)n - 2.001F, z));
      int ix = (int)x;
      int iz = (int)z;
      float fx = x - (float)ix;
      float fz = z - (float)iz;
      float[] wx = {(1.0F - fx) * (1.0F - fx) * (1.0F - fx) / 6.0F, (3.0F * fx * fx * fx - 6.0F * fx * fx + 4.0F) / 6.0F, (-3.0F * fx * fx * fx + 3.0F * fx * fx + 3.0F * fx + 1.0F) / 6.0F, fx * fx * fx / 6.0F};
      float[] wz = {(1.0F - fz) * (1.0F - fz) * (1.0F - fz) / 6.0F, (3.0F * fz * fz * fz - 6.0F * fz * fz + 4.0F) / 6.0F, (-3.0F * fz * fz * fz + 3.0F * fz * fz + 3.0F * fz + 1.0F) / 6.0F, fz * fz * fz / 6.0F};
      float inv = 1.0F / (2.0F * JOINT_SIGMA * JOINT_SIGMA);
      float sum = 0.0F;
      float wsum = 0.0F;
      for (int k = 0; k < 4; k++) {
         int r = (iz - 1 + k) * n + ix - 1;
         for (int j = 0; j < 4; j++) {
            float dh = land[r + j] - here;
            float wt = wz[k] * wx[j] * (float)Math.exp((double)(-dh * dh * inv));
            sum += wt * a[r + j];
            wsum += wt;
         }
      }
      return wsum > 1.0E-6F ? sum / wsum : bilinear(a, n, x, z);
   }

   /**
    * A coarse level's change read at any point between its cells: a cubic B-spline over the 4 by 4 cells around it.
    * It is smooth everywhere and never overshoots. The S-curve blend it replaces went flat at every cell, so a large
    * change (strong smoothing, say) came out as small steps on the cells' grid.
    */
   static float bilinear(float[] a, int n, float x, float z) {
      x = Math.max(1.0F, Math.min((float)n - 2.001F, x));
      z = Math.max(1.0F, Math.min((float)n - 2.001F, z));
      int ix = (int)x;
      int iz = (int)z;
      float fx = x - (float)ix;
      float fz = z - (float)iz;
      float x0 = (1.0F - fx) * (1.0F - fx) * (1.0F - fx) / 6.0F;
      float x1 = (3.0F * fx * fx * fx - 6.0F * fx * fx + 4.0F) / 6.0F;
      float x2 = (-3.0F * fx * fx * fx + 3.0F * fx * fx + 3.0F * fx + 1.0F) / 6.0F;
      float x3 = fx * fx * fx / 6.0F;
      float z0 = (1.0F - fz) * (1.0F - fz) * (1.0F - fz) / 6.0F;
      float z1 = (3.0F * fz * fz * fz - 6.0F * fz * fz + 4.0F) / 6.0F;
      float z2 = (-3.0F * fz * fz * fz + 3.0F * fz * fz + 3.0F * fz + 1.0F) / 6.0F;
      float z3 = fz * fz * fz / 6.0F;
      float sum = 0.0F;
      for (int k = 0; k < 4; k++) {
         int r = (iz - 1 + k) * n + ix - 1;
         float wz = k == 0 ? z0 : (k == 1 ? z1 : (k == 2 ? z2 : z3));
         sum += wz * (a[r] * x0 + a[r + 1] * x1 + a[r + 2] * x2 + a[r + 3] * x3);
      }

      return sum;
   }

   /**
    * Where filters may change the land at all: not in rivers and lakes or on protected ground, nor below the shore.
    * Water and the shore are judged by the land as it came, before any filter: judged after them, a filter that dips
    * scattered blocks below the waterline would leave those blocks out of every later filter, as pits beside towers.
    * The protection reaches three blocks out and fades over three more: stopping at the protected column itself, a
    * filter that raised or lowered the land around a river left the river a one-block slot in a wall.
    */
   private void protection(Work w) {
      int n = w.n;
      int len = n * n;
      if (w.prot == null || w.prot.length != len) {
         w.prot = new float[len];
         w.protB = new float[len];
         w.protC = new float[len];
      }

      float[] base = w.protB;
      for (int i = 0; i < len; i++) {
         Cell c = w.cells[i];
         float m = c.erosionMask ? 0.0F : strength(c);
         base[i] = m * clamp01((c.height / this.unit - w.sea - 1.0F) / 4.0F);
      }

      // the least protected-against value within three blocks, across and then down
      int r = 3;
      float[] across = w.protC;
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float lo = 1.0F;
            for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++) {
               lo = Math.min(lo, base[z * n + k]);
            }

            across[z * n + x] = lo;
         }
      }

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float lo = 1.0F;
            for (int k = Math.max(0, z - r); k <= Math.min(n - 1, z + r); k++) {
               lo = Math.min(lo, across[k * n + x]);
            }

            w.prot[z * n + x] = lo;
         }
      }

      blur(w, w.prot, across, r);
      for (int i = 0; i < len; i++) {
         w.prot[i] = Math.min(base[i], across[i]);
      }
   }

   /** Looks up the climate regions on a world-aligned grid over the tile, when the world supplies them. */
   private void climateGrid(Work w) {
      ClimateSource source = this.climateSource;
      w.cgOn = source != null && w.cells != null && this.forced == 0;
      if (!w.cgOn) {
         return;
      }

      int gx0 = Math.floorDiv(w.x0, CSTEP);
      int gz0 = Math.floorDiv(w.z0, CSTEP);
      int gn = (w.n + CSTEP - 1) / CSTEP + 2;
      w.cgN = gn;
      w.cgX0 = gx0;
      w.cgZ0 = gz0;
      if (w.cg == null || w.cg.length < gn * gn * 13) {
         w.cg = new float[gn * gn * 13];
         w.cf = new float[gn * gn];
      }

      float[] out = new float[21];
      float[] side = new float[4];
      HeightSource heights = w.src;
      for (int z = 0; z < gn; z++) {
         for (int x = 0; x < gn; x++) {
            float px = (float)((gx0 + x) * CSTEP);
            float pz = (float)((gz0 + z) * CSTEP);
            int count = source.regions(px, pz, 2.0F * CLIMATE_BLEND, out);
            int p = (z * gn + x) * 13;
            w.cg[p] = (float)count;
            if (count == 1 || heights == null) {
               for (int q = 0; q < count; q++) {
                  float c = clamp01(2.0F * out[q * 5 + 2] - 1.0F);
                  out[q * 5 + 2] = c * c * (3.0F - 2.0F * c);
               }
            } else {
               // how high each region's side of the edge stands, looked at a little way in towards its centre
               for (int q = 0; q < count; q++) {
                  float dx = out[q * 5 + 3] - px;
                  float dz = out[q * 5 + 4] - pz;
                  float len = (float)Math.sqrt((double)(dx * dx + dz * dz));
                  float go = len > 1.0F ? Math.min(CLIMATE_BLEND * 0.5F, len * 0.9F) / len : 0.0F;
                  side[q] = rawAt(heights, Math.round((px + dx * go) * 0.5F) * 2, Math.round((pz + dz * go) * 0.5F) * 2) / this.unit;
               }

               for (int q = 0; q < count; q++) {
                  float others = 0.0F;
                  for (int r = 0; r < count; r++) {
                     others = Math.max(others, r == q ? -1.0E9F : side[r]);
                  }

                  // 40 blocks higher: carries twice as far; 40 lower: half as far
                  float stretch = (float)Math.pow(2.0, (double)Math.max(-1.0F, Math.min(1.0F, (side[q] - others) / 40.0F)));
                  float c = clamp01(1.0F - 2.0F * (1.0F - out[q * 5 + 2]) / stretch);
                  out[q * 5 + 2] = c * c * (3.0F - 2.0F * c);
               }
            }

            float total = 0.0F;
            for (int q = 0; q < count; q++) {
               total += out[q * 5 + 2];
            }

            for (int q = 0; q < count; q++) {
               w.cg[p + 1 + q * 3] = out[q * 5];
               w.cg[p + 2 + q * 3] = out[q * 5 + 1];
               w.cg[p + 3 + q * 3] = total > 0.0F ? out[q * 5 + 2] / total : (q == 0 ? 1.0F : 0.0F);
            }
         }
      }
   }

   /** How far (blocks) a cell's range counts round its middle: what one preset runs into the next over, between two ranges. */
   static final float SLOT_BLEND = 160.0F;
   private volatile MountainRanges ranges;

   public TerrainStack ranges(MountainRanges ranges) {
      this.ranges = ranges;
      return this;
   }

   /** The preset (0 the first) a mountain range has drawn from those of a climate. */
   private int presetOf(long range, int climate) {
      int[] from = this.drawn[climate];
      if (from.length <= 1 || range == MountainRanges.NONE) {
         return from[0];
      }
      return from[this.ranges.draw(range, from.length, this.seed + 9107, climate)];
   }

   /** The climate and preset that shape the land at a place, as their name in the stack. */
   public String presetNameAt(int x, int z) {
      int[] drawn = this.landAt(x, z);
      return FilterSettings.presetGroup(GROUPS[drawn[0]], drawn[1]);
   }

   /** Whether any preset has a real place's land: the land then follows the climate the biomes have. */
   private boolean places;
   /** The presets that have one, by climate and preset. */
   private final boolean[] placed = new boolean[GROUPS.length * FilterSettings.PRESETS];

   /**
    * The climate and preset that shape the land at a place. A whole range has one, drawn from the climate its middle
    * has, and by the temperature its biomes go by (the Still Life bridge's): so that the Alps do not stand in a savanna.
    */
   private int[] landAt(int x, int z) {
      if (this.forced > 0) {
         return new int[]{this.forced, this.forcedSlot};
      }
      int cell = MountainRanges.CELL;
      long range = this.ranges == null ? MountainRanges.NONE : this.ranges.range(Math.floorDiv(x, cell), Math.floorDiv(z, cell));
      float[] like = this.ranges == null ? null : this.ranges.like(range);
      float[] out = new float[21];
      this.climateSource.regions(like == null ? (float)x : like[0] * cell, like == null ? (float)z : like[1] * cell, 0.0F, out);
      int g = 1 + 2 * (out[BIOME_T] < 0.36F ? 0 : out[BIOME_T] < 0.62F ? 1 : 2) + (out[1] < 0.5F ? 0 : 1);
      return new int[]{g, this.slots[g] <= 1 ? 0 : this.presetOf(range, g)};
   }

   /**
    * The preset of a climate whose filters act on a range. Where the range has a real place's land, the filters that go
    * with it: none of the climate's own, which were made for the terrain's own land.
    */
   private int filtersOf(long range, int g, int x, int z) {
      if (!this.places) {
         return this.presetOf(range, g);
      }
      int[] land = this.landAt(x, z);
      if (land[0] == g) {
         return land[1];
      }
      boolean real = this.placed[land[0] + land[1] * GROUPS.length];
      for (int s = 0; s < this.slots[g]; s++) {
         if (this.placed[g + s * GROUPS.length] == real) {
            return s;
         }
      }
      return 0;
   }

   /** The preset of a climate at a place, 1 the first, or 0 where the climate has only one. */
   public int presetAt(int x, int z, int climate) {
      int cell = MountainRanges.CELL;
      return this.ranges == null || this.slots[climate] <= 1 ? 0 : 1 + this.presetOf(this.ranges.range(Math.floorDiv(x, cell), Math.floorDiv(z, cell)), climate);
   }

   /**
    * The shares of every climate's presets over the tile, on the climate's grid. A whole mountain range has one preset
    * (see MountainRanges); only in the low ground between two ranges does one run into the next.
    */
   private void slotGrid(Work w) {
      w.slotHere = new boolean[GROUPS.length * FilterSettings.PRESETS];
      w.slotW = new float[GROUPS.length * FilterSettings.PRESETS][];
      boolean any = false;
      for (int g = 1; g < GROUPS.length; g++) {
         any |= this.slots[g] > 1;
      }
      if (!any || this.forced > 0) {
         return;
      }
      w.slotX0 = Math.floorDiv(w.x0, CSTEP);
      w.slotZ0 = Math.floorDiv(w.z0, CSTEP);
      int gn = (w.n + CSTEP - 1) / CSTEP + 2;
      w.slotN = gn;
      float[] present = this.present(w);
      int cell = MountainRanges.CELL;
      int round = (int)Math.ceil(SLOT_BLEND / cell) + 1;
      int cx0 = Math.floorDiv(w.slotX0 * CSTEP, cell) - round;
      int cz0 = Math.floorDiv(w.slotZ0 * CSTEP, cell) - round;
      int cn = Math.floorDiv((w.slotX0 + gn) * CSTEP, cell) + round - cx0 + 1;
      long[] near = null;
      for (int g = 1; g < GROUPS.length; g++) {
         int count = this.slots[g];
         if (count <= 1) {
            continue;
         }
         // as wide as any of its filters can carry (reaches): where the climate is nowhere near, no range is looked for
         float dt = 1.5F * 0.12F, dm = 1.5F * 0.14F;
         boolean heat = g <= 2 ? present[0] < 0.42F + dt : (g <= 4 ? present[1] > 0.25F - dt && present[0] < 0.75F + dt : present[1] > 0.58F - dt);
         if (!heat || !((g & 1) == 1 ? present[2] < 0.62F + dm : present[3] > 0.38F - dm)) {
            continue;
         }
         if (near == null) {
            near = new long[cn * cn];
            for (int i = 0; i < near.length; i++) {
               near[i] = this.ranges == null ? MountainRanges.NONE : this.ranges.range(cx0 + i % cn, cz0 + i / cn);
            }
         }
         for (int s = 0; s < count; s++) {
            w.slotW[g + s * GROUPS.length] = new float[gn * gn];
         }
         int[] chosen = new int[cn * cn];
         for (int i = 0; i < chosen.length; i++) {
            chosen[i] = this.filtersOf(near[i], g, (cx0 + i % cn) * cell + cell / 2, (cz0 + i / cn) * cell + cell / 2);
         }
         for (int z = 0; z < gn; z++) {
            for (int x = 0; x < gn; x++) {
               float px = (w.slotX0 + x) * CSTEP, pz = (w.slotZ0 + z) * CSTEP;
               int cx = Math.floorDiv((int)px, cell) - cx0, cz = Math.floorDiv((int)pz, cell) - cz0;
               float sum = 0.0F;
               for (int j = cz - round + 1; j <= cz + round - 1; j++) {
                  for (int i = cx - round + 1; i <= cx + round - 1; i++) {
                     float dx = (cx0 + i + 0.5F) * cell - px, dz = (cz0 + j + 0.5F) * cell - pz;
                     float d = 1.0F - (dx * dx + dz * dz) / (SLOT_BLEND * SLOT_BLEND);
                     if (d > 0.0F) {
                        int slot = chosen[Math.max(0, Math.min(cn - 1, j)) * cn + Math.max(0, Math.min(cn - 1, i))];
                        w.slotW[g + slot * GROUPS.length][z * gn + x] += d * d;
                        w.slotHere[g + slot * GROUPS.length] = true;
                        sum += d * d;
                     }
                  }
               }
               for (int s = 0; s < count; s++) {
                  w.slotW[g + s * GROUPS.length][z * gn + x] /= sum;
               }
            }
         }
      }
   }

   /** How much of a filter of this climate group and climate zone belongs in this climate, 0 to 1. */
   private float climFactor(float temperature, float moisture, int groupAndSlot, Where where, float dt, float dm) {
      int group = groupAndSlot % GROUPS.length;
      float sel = 1.0F;
      if (group > 0) {
         if (this.forced > 0) {
            sel *= group == this.forced ? 1.0F : 0.0F;
         } else {
            // each climate's edge is pushed out towards its neighbour, so its filters fade out inside the neighbour instead of at the line
            float t = group <= 2
               ? 1.0F - step(temperature, 0.25F + dt, 0.42F + dt)
               : (group <= 4 ? step(temperature, 0.25F - dt, 0.42F - dt) * (1.0F - step(temperature, 0.58F + dt, 0.75F + dt)) : step(temperature, 0.58F - dt, 0.75F - dt));
            sel *= t * ((group & 1) == 1 ? 1.0F - step(moisture, 0.38F + dm, 0.62F + dm) : step(moisture, 0.38F - dm, 0.62F - dm));
         }
      }

      if (where != Where.EVERYWHERE) {
         float warm = step(temperature, 0.25F, 0.42F);
         float hot = step(temperature, 0.58F, 0.75F);
         float wet = step(moisture, 0.38F, 0.62F);
         float cold = (1.0F - warm) * (1.0F - hot);
         float temperate = warm * (1.0F - hot);
         switch (where) {
            case COLD_DRY -> sel *= cold * (1.0F - wet);
            case COLD_WET -> sel *= cold * wet;
            case TEMPERATE_DRY -> sel *= temperate * (1.0F - wet);
            case TEMPERATE_WET -> sel *= temperate * wet;
            case HOT_DRY -> sel *= hot * (1.0F - wet);
            case HOT_WET -> sel *= hot * wet;
            case COLD -> sel *= cold;
            case TEMPERATE -> sel *= temperate;
            case HOT -> sel *= hot;
            case DRY -> sel *= 1.0F - wet;
            case WET -> sel *= wet;
            default -> {
            }
         }
      }

      return sel;
   }

   /** How much a filter may change each column: its climate, river and sea protection. */
   /** The coldest, warmest, driest and wettest this tile gets. */
   private float[] present(Work w) {
      float[] range = {1.0F, 0.0F, 1.0F, 0.0F};
      if (w.cgOn) {
         // every region that is blended in anywhere on the tile
         for (int p = 0; p < w.cgN * w.cgN; p++) {
            int count = (int)w.cg[p * 13];
            for (int q = 0; q < count; q++) {
               float t = w.cg[p * 13 + 1 + q * 3];
               float m = w.cg[p * 13 + 2 + q * 3];
               range[0] = Math.min(range[0], t);
               range[1] = Math.max(range[1], t);
               range[2] = Math.min(range[2], m);
               range[3] = Math.max(range[3], m);
            }
         }

         return range;
      }

      for (int i = 0; i < w.cells.length; i++) {
         Cell c = w.cells[i];
         range[0] = Math.min(range[0], c.temperature);
         range[1] = Math.max(range[1], c.temperature);
         range[2] = Math.min(range[2], c.moisture);
         range[3] = Math.max(range[3], c.moisture);
      }

      return range;
   }

   /** Whether a filter of this climate group can act anywhere in a tile with that range of climate, counting how far it bleeds. */
   private boolean reaches(Work w, float[] range, FilterSettings.StackEntry e, int groupAndSlot) {
      int group = groupAndSlot % GROUPS.length;
      int slot = groupAndSlot / GROUPS.length;
      if (this.forced > 0) {
         return group == 0 || group == this.forced && slot == this.forcedSlot;
      }
      if (group == 0) {
         return true;
      }
      if (this.slots[group] > 1 && !w.slotHere[groupAndSlot]) {
         // none of this tile's land took that preset
         return false;
      }

      float reach = e.bleed * Math.max(0.5F, Math.min(1.5F, 0.5F + 0.5F * e.strength));
      float dt = reach * 0.12F + 0.001F;
      float dm = reach * 0.14F + 0.001F;
      boolean heat = group <= 2 ? range[0] < 0.42F + dt : (group <= 4 ? range[1] > 0.25F - dt && range[0] < 0.75F + dt : range[1] > 0.58F - dt);
      return heat && ((group & 1) == 1 ? range[2] < 0.62F + dm : range[3] > 0.38F - dm);
   }

   private void mask(Work w, FilterSettings.StackEntry e, int group) {
      Where where = e.where();
      int n = w.n;
      // a stronger filter carries further out of its own climate or zone
      float reach = e.bleed * Math.max(0.5F, Math.min(1.5F, 0.5F + 0.5F * e.strength));
      float dt = reach * 0.12F;
      float dm = reach * 0.14F;

      boolean shaped = !e.effects.isEmpty();
      if (shaped && (w.sel == null || w.sel.length != w.h.length)) {
         w.sel = new float[w.h.length];
         w.fx = new float[w.h.length];
      }

      if (w.cgOn) {
         // the climate share on the grid, each region's own blended by its weight, then read off smoothly per column
         for (int p = 0; p < w.cgN * w.cgN; p++) {
            int count = (int)w.cg[p * 13];
            float f = 0.0F;
            for (int q = 0; q < count; q++) {
               f += w.cg[p * 13 + 3 + q * 3] * this.climFactor(w.cg[p * 13 + 1 + q * 3], w.cg[p * 13 + 2 + q * 3], group, where, dt, dm);
            }

            w.cf[p] = f;
         }
      }

      if (where == Where.STEEP || where == Where.FLAT) {
         // Steep and flat are judged from the land's shape, not from single columns: on rough ground the slope of one
         // column against the next flips from steep to flat block by block, and a filter switched on and off that way
         // leaves pits, spikes and ridges. The slope is taken from the land smoothed over a few blocks and the zone's
         // edge is softened over the same distance.
         if (w.zone == null || w.zone.length != w.h.length) {
            w.zone = new float[w.h.length];
            w.zoneH = new float[w.h.length];
         }

         int zr = Math.max(1, Math.round(3.0F / w.cs));
         blur(w, w.h, w.zoneH, zr);
         for (int i = 0; i < w.h.length; i++) {
            int x = i % n;
            int z = i / n;
            float sl = 0.0F;
            if (x >= 1 && z >= 1 && x < n - 1 && z < n - 1) {
               float gx = (w.zoneH[i + 1] - w.zoneH[i - 1]) * 0.5F;
               float gz = (w.zoneH[i + n] - w.zoneH[i - n]) * 0.5F;
               sl = (float)Math.sqrt((double)(gx * gx + gz * gz)) * w.vs / w.cs;
            }

            w.zone[i] = where == Where.STEEP ? step(sl, 0.45F - reach * 0.3F, 0.9F - reach * 0.3F) : 1.0F - step(sl, 0.2F + reach * 0.15F, 0.5F + reach * 0.3F);
         }

         if (where == Where.FLAT) {
            // Flat ground reaches right to the edge of any drop. Judged from smoothed land, the last few blocks of a
            // plateau before a cliff read as sloping and fell outside the zone: a filter lowering the flat ground left
            // them standing as a lip along the cliff's top. Widened by the distance the smoothing costs, the zone's
            // edge falls on the cliff's face instead, which takes up the difference.
            int dr = 2 * zr + 1;
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float hi = 0.0F;
                  for (int k = Math.max(0, x - dr); k <= Math.min(n - 1, x + dr); k++) {
                     hi = Math.max(hi, w.zone[z * n + k]);
                  }
                  w.zoneH[z * n + x] = hi;
               }
            }
            for (int x = 0; x < n; x++) {
               for (int z = 0; z < n; z++) {
                  float hi = 0.0F;
                  for (int k = Math.max(0, z - dr); k <= Math.min(n - 1, z + dr); k++) {
                     hi = Math.max(hi, w.zoneH[k * n + x]);
                  }
                  w.zone[z * n + x] = hi;
               }
            }
         }

         blur(w, w.zone, w.zoneH, zr);
         System.arraycopy(w.zoneH, 0, w.zone, 0, w.zone.length);
      }

      for (int i = 0; i < w.h.length; i++) {
         Cell c = w.cells[i];
         // rivers, lakes, the shore and other protected ground, faded out over a few blocks (see protection)
         float m = w.prot[i];
         float sel = 1.0F;
         if (m > 0.0F) {
            if (w.cgOn) {
               int gn = w.cgN;
               float gx = (float)(w.x0 + i % n) / (float)CSTEP - (float)w.cgX0;
               float gz = (float)(w.z0 + i / n) / (float)CSTEP - (float)w.cgZ0;
               sel *= at(w.cf, gn, gx, gz);
            } else {
               sel *= this.climFactor(c.temperature, c.moisture, group, where, dt, dm);
            }
            float[] share = this.forced > 0 ? null : w.slotW[group];
            if (share != null) {
               sel *= at(share, w.slotN, (float)(w.x0 + i % n) / (float)CSTEP - (float)w.slotX0, (float)(w.z0 + i / n) / (float)CSTEP - (float)w.slotZ0);
            } else if (this.forced > 0 && group > 0 && group / GROUPS.length != this.forcedSlot) {
               sel = 0.0F;
            }
         }

         if (m > 0.0F && where != Where.EVERYWHERE) {
            switch (where) {
               case MOUNTAINS -> sel *= step(w.h[i] - w.sea, 90.0F - reach * 70.0F, 170.0F - reach * 40.0F);
               case LOWLANDS -> sel *= 1.0F - step(w.h[i] - w.sea, 60.0F + reach * 20.0F, 130.0F + reach * 50.0F);
               case STEEP, FLAT -> sel *= w.zone[i];
               default -> {
               }
            }
         }

         if (m > 0.0F && e.place > 0) {
            sel *= placed(w, e, i % n, i / n, i);
         }

         if (shaped) {
            // the part that says where the filter acts is reshaped by its effects; what must never be touched stays out of it
            w.sel[i] = sel;
            w.mask[i] = m;
         } else {
            w.mask[i] = m * sel;
         }
      }

      if (shaped) {
         for (FilterSettings.StackEntry.Effect effect : e.effects) {
            effect(w, effect);
         }

         for (int i = 0; i < w.h.length; i++) {
            w.mask[i] *= clamp01(w.sel[i]);
         }
      }

      // the outermost ring is only context for its neighbours
      for (int i = 0; i < n; i++) {
         w.mask[i] = 0.0F;
         w.mask[(n - 1) * n + i] = 0.0F;
         w.mask[i * n] = 0.0F;
         w.mask[i * n + n - 1] = 0.0F;
      }
   }

   public static final String[] EFFECT_IDS = {"blur", "directional_blur", "angle_blur", "clamp", "contrast", "curve", "denoise", "distortion", "edge", "invert", "noise_offset", "smoothstep", "steps", "operation", "remap", "repeat_value", "smear", "splatter", "voronoi", "simple_flow", "small_flow"};
   public static final String[] EFFECT_NAMES = {"Blur", "Directional Blur", "Angle Blur", "Clamp", "Contrast", "Curve", "Denoise", "Distortion", "Edge", "Invert", "Noise Offset", "Smoothstep", "Steps", "Operation", "Remap", "Repeat Value", "Smear", "Splatter", "Voronoi", "Simple Flow", "Small Flow"};

   /** How many of its two settings an effect uses. */
   public static int effectSettings(String type) {
      return switch (type) {
         case "invert", "smoothstep" -> 0;
         case "blur", "angle_blur", "contrast", "curve", "denoise", "edge", "steps", "simple_flow" -> 1;
         default -> 2;
      };
   }

   static float at(float[] m, int n, int x, int z) {
      return m[Math.max(0, Math.min(n - 1, z)) * n + Math.max(0, Math.min(n - 1, x))];
   }

   static float at(float[] m, int n, float x, float z) {
      int ix = (int)Math.floor((double)x);
      int iz = (int)Math.floor((double)z);
      float u = x - (float)ix;
      float v = z - (float)iz;
      float top = at(m, n, ix, iz) + (at(m, n, ix + 1, iz) - at(m, n, ix, iz)) * u;
      float bottom = at(m, n, ix, iz + 1) + (at(m, n, ix + 1, iz + 1) - at(m, n, ix, iz + 1)) * u;
      return top + (bottom - top) * v;
   }

   /** One step of a filter's mask effects, applied to w.sel in place. */
   static void effect(Work w, FilterSettings.StackEntry.Effect effect) {
      int n = w.n;
      float[] m = w.sel;
      float[] out = w.fx;
      float a = clamp01(effect.a);
      float b = clamp01(effect.b);
      boolean swapped = true;
      switch (effect.type) {
         case "blur" -> {
            // two passes of a box blur, across then down
            int r = 1 + Math.round(a * 5.0F);
            for (int pass = 0; pass < 2; pass++) {
               for (int z = 0; z < n; z++) {
                  for (int x = 0; x < n; x++) {
                     float sum = 0.0F;
                     for (int k = -r; k <= r; k++) {
                        sum += pass == 0 ? at(m, n, x + k, z) : at(out, n, x, z + k);
                     }

                     (pass == 0 ? out : m)[z * n + x] = sum / (float)(2 * r + 1);
                  }
               }
            }

            swapped = false;
         }
         case "directional_blur", "angle_blur" -> {
            int reach = 1 + Math.round(a * 7.0F);
            float dx = (float)Math.cos((double)b * 6.2832);
            float dz = (float)Math.sin((double)b * 6.2832);
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  if (effect.type.equals("angle_blur")) {
                     // along the way the ground falls at this spot
                     float gx = at(w.h, n, x + 1, z) - at(w.h, n, x - 1, z);
                     float gz = at(w.h, n, x, z + 1) - at(w.h, n, x, z - 1);
                     float len = (float)Math.sqrt((double)(gx * gx + gz * gz));
                     dx = len < 1.0E-4F ? 0.0F : gx / len;
                     dz = len < 1.0E-4F ? 0.0F : gz / len;
                  }

                  float sum = 0.0F;
                  for (int k = -reach; k <= reach; k++) {
                     sum += at(m, n, (float)x + dx * (float)k, (float)z + dz * (float)k);
                  }

                  out[z * n + x] = sum / (float)(2 * reach + 1);
               }
            }
         }
         case "denoise" -> {
            // towards the middle value of each cell's nine neighbours: lone specks go, edges stay
            float[] nine = new float[9];
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  for (int k = 0; k < 9; k++) {
                     nine[k] = at(m, n, x + k % 3 - 1, z + k / 3 - 1);
                  }

                  Arrays.sort(nine);
                  out[z * n + x] = m[z * n + x] + (nine[4] - m[z * n + x]) * a;
               }
            }
         }
         case "distortion" -> {
            float reach = a * 10.0F;
            float scale = (6.0F + b * b * 120.0F);
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float ox = (perlin(w, x, z, scale, 311) - 0.5F) * 2.0F * reach;
                  float oz = (perlin(w, x, z, scale, 312) - 0.5F) * 2.0F * reach;
                  out[z * n + x] = at(m, n, (float)x + ox, (float)z + oz);
               }
            }
         }
         case "smear" -> {
            // particles run downhill over the mask and carry it downstream
            int reach = 2 + Math.round(a * 10.0F);
            float spawn = (float)Math.tan(Math.toRadians((double)(5.0F + b * 60.0F))) * w.cs / w.vs;
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float gx = at(w.h, n, x + 1, z) - at(w.h, n, x - 1, z);
                  float gz = at(w.h, n, x, z + 1) - at(w.h, n, x, z - 1);
                  float len = (float)Math.sqrt((double)(gx * gx + gz * gz));
                  float v = m[z * n + x];
                  if (len * 0.5F > spawn * 0.2F) {
                     float dx = gx / len;
                     float dz = gz / len;
                     for (int k = 1; k <= reach; k++) {
                        v = Math.max(v, at(m, n, (float)x + dx * (float)k, (float)z + dz * (float)k) * (1.0F - (float)k / (float)(reach + 1)));
                     }
                  }

                  out[z * n + x] = v;
               }
            }
         }
         case "splatter" -> {
            // round splats scattered over the world, laid over the mask
            float spacing = 6.0F + a * 60.0F;
            w.spCx = Integer.MIN_VALUE;
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int count = spots(w, x, z, spacing, 470, 0.2F + 0.8F * b);
                  float v = m[z * n + x];
                  for (int k = 0; k < count; k++) {
                     float r = spacing * 0.5F * (0.4F + 0.6F * w.spA[k]);
                     float d = (float)Math.sqrt((double)(w.spDx[k] * w.spDx[k] + w.spDz[k] * w.spDz[k])) / r;
                     if (d < 1.0F) {
                        v = Math.max(v, (1.0F - d * d) * (0.5F + 0.5F * w.spB[k]));
                     }
                  }

                  out[z * n + x] = v;
               }
            }
         }
         case "voronoi" -> {
            // the mask is pulled towards the centres of Voronoi cells, breaking it into cells
            float scale = 6.0F + a * 60.0F;
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  worley(w, z * n + x, scale);
                  out[z * n + x] = at(m, n, (float)x - w.px * b, (float)z - w.pz * b);
               }
            }
         }
         case "simple_flow", "small_flow" -> {
            // the mask is shifted along a flow: downhill (simple) or a set direction wobbled by noise (small)
            float reach = 1.0F + a * 8.0F;
            float fdx = (float)Math.cos((double)b * 6.2832);
            float fdz = (float)Math.sin((double)b * 6.2832);
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float dx = fdx;
                  float dz = fdz;
                  if (effect.type.equals("simple_flow")) {
                     float gx = at(w.h, n, x + 1, z) - at(w.h, n, x - 1, z);
                     float gz = at(w.h, n, x, z + 1) - at(w.h, n, x, z - 1);
                     float len = (float)Math.sqrt((double)(gx * gx + gz * gz));
                     dx = len < 1.0E-4F ? 0.0F : gx / len;
                     dz = len < 1.0E-4F ? 0.0F : gz / len;
                  }

                  float k = reach * (effect.type.equals("small_flow") ? perlin(w, x, z, 9.0F, 471) * 2.0F : 1.0F);
                  out[z * n + x] = at(m, n, (float)x - dx * k, (float)z - dz * k);
               }
            }
         }
         case "edge" -> {
            // only where the mask changes: its rims
            float gainUp = 1.0F + a * 9.0F;
            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float gx = at(m, n, x + 1, z) - at(m, n, x - 1, z);
                  float gz = at(m, n, x, z + 1) - at(m, n, x, z - 1);
                  out[z * n + x] = clamp01((float)Math.sqrt((double)(gx * gx + gz * gz)) * gainUp);
               }
            }
         }
         default -> {
            swapped = false;
            float lo = Math.min(a, b);
            float hi = Math.max(a, b);
            float power = (float)Math.pow(2.0, (double)((a - 0.5F) * 5.0F));
            float scale = 6.0F + b * b * 160.0F;
            int count = 2 + Math.round(a * 8.0F);
            for (int i = 0; i < m.length; i++) {
               float v = clamp01(m[i]);
               m[i] = switch (effect.type) {
                  case "clamp" -> hi - lo < 1.0E-4F ? (v >= hi ? 1.0F : 0.0F) : clamp01((v - lo) / (hi - lo));
                  case "contrast" -> clamp01(0.5F + (v - 0.5F) * (1.0F + a * 9.0F));
                  case "curve" -> (float)Math.pow((double)v, (double)power);
                  case "invert" -> 1.0F - v;
                  case "noise_offset" -> clamp01(v + (perlin(w, i % n, i / n, scale, 313) - 0.5F) * 4.0F * a);
                  case "smoothstep" -> v * v * (3.0F - 2.0F * v);
                  case "steps" -> (float)Math.round(v * (float)(count - 1)) / (float)(count - 1);
                  case "operation" -> v > a ? b : v;
                  case "remap" -> a + v * (b - a);
                  case "repeat_value" -> {
                     float reps = 1.0F + Math.round(a * 15.0F);
                     float f = v * reps;
                     int k = (int)Math.floor((double)f);
                     float frac = f - (float)k;
                     yield b > 0.5F && (k & 1) == 1 ? 1.0F - frac : frac;
                  }
                  default -> v;
               };
            }
         }
      }

      if (swapped) {
         w.sel = out;
         w.fx = m;
      }
   }

   static float stretch(float p) {
      return clamp01((p - 0.5F) * 3.0F + 0.5F);
   }

   /**
    * Runs one filter. With "vary" on it is run twice, once with its controls turned down and once turned up, and the
    * two results are mixed by a slow pattern that follows world position: each region lands somewhere between the two,
    * and a second slow pattern makes the filter stronger in some regions than others. Position decides everything, so
    * neighbouring tiles agree.
    */
   public static final String[] COMBINE_NAMES = {"Replace", "Max", "Min", "Average"};

   static void runEntry(Kind kind, Work w, FilterSettings.StackEntry e) {
      if (!erodes(kind)) {
         runEntry0(kind, w, e);
         return;
      }

      int len = w.h.length;
      if (w.preEro == null || w.preEro.length != len) {
         w.preEro = new float[len];
         w.floor = new float[len];
      }

      System.arraycopy(w.h, 0, w.preEro, 0, len);
      trace("entry in", w.x0, w.z0, w.n, 1, w.h);
      runEntry0(kind, w, e);
      trace("entry out", w.x0, w.z0, w.n, 1, w.h);
      // the water model cuts no lower than the ground its water runs on to, so only the pit check is needed for it
      erosionFloor(w, w.cs > 1.0F || w.src != null ? -1 : 3, w.cs > 1.0F ? 0.35F : 1.0F);
   }

   /**
    * Water runs off; it does not dig holes. Erosion may cut a column down only as far as the lowest ground near it was
    * before (a little below, for the bed of a run-off channel): on a slope that leaves room for gullies and channels
    * down to the ground below, on level meadow only shallow channels. Nothing it cuts may end lower than every
    * column around it, so it never leaves a pit or a lake where there was none.
    */
   static void erosionFloor(Work w, int r, float bed) {
      int n = w.n;
      float[] h = w.h;
      float[] pre = w.preEro;
      float[] fl = w.floor;
      float[] row = w.tmp3;

      // the lowest ground within r columns, across and then down (r below 0: only the pit check)
      for (int z = 0; z < n && r >= 0; z++) {
         for (int x = 0; x < n; x++) {
            float m = Float.MAX_VALUE;
            for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++) {
               m = Math.min(m, pre[z * n + k]);
            }

            row[z * n + x] = m;
         }
      }

      for (int z = 0; z < n && r >= 0; z++) {
         for (int x = 0; x < n; x++) {
            float m = Float.MAX_VALUE;
            for (int k = Math.max(0, z - r); k <= Math.min(n - 1, z + r); k++) {
               m = Math.min(m, row[k * n + x]);
            }

            fl[z * n + x] = m - bed;
         }
      }

      for (int i = 0; i < h.length && r >= 0; i++) {
         float v = h[i];
         if (v == v && v < fl[i] && v < pre[i]) {
            float up = Math.min(fl[i], pre[i]) - v;
            h[i] = v + up;
            w.ero[i] = Math.max(0.0F, w.ero[i] - up);
         }
      }

      // a cut column left below all eight around it is filled to the lowest of them
      for (int z = 1; z < n - 1; z++) {
         for (int x = 1; x < n - 1; x++) {
            int i = z * n + x;
            if (h[i] < pre[i]) {
               float lo = Math.min(Math.min(Math.min(h[i - 1], h[i + 1]), Math.min(h[i - n], h[i + n])), Math.min(Math.min(h[i - n - 1], h[i - n + 1]), Math.min(h[i + n - 1], h[i + n + 1])));
               if (h[i] < lo) {
                  float up = Math.min(lo, pre[i]) - h[i];
                  h[i] += up;
                  w.ero[i] = Math.max(0.0F, w.ero[i] - up);
               }
            }
         }
      }
   }

   static void runEntry0(Kind kind, Work w, FilterSettings.StackEntry e) {
      if (e.combine == 0) {
         runVaried(kind, w, e);
         return;
      }

      int len = w.h.length;
      if (w.kept == null || w.kept.length != len) {
         w.kept = new float[len];
      }

      System.arraycopy(w.h, 0, w.kept, 0, len);
      runVaried(kind, w, e);

      for (int i = 0; i < len; i++) {
         float was = w.kept[i];
         float now = w.h[i];
         if (now == now) {
            w.h[i] = e.combine == 1 ? Math.max(was, now) : (e.combine == 2 ? Math.min(was, now) : (was + now) * 0.5F);
         }
      }
   }

   static float sinkIn(Work w, float[] h, int i, int r) {
      return standOut(w, h, i, r, true);
   }

   /** Deepest a gully cuts, in blocks. */
   static final float GULLY_DEPTH = 14.0F;
   /** Spacing of the biggest gullies, in blocks; each finer set is about half as far apart. */
   static final float GULLY_SCALE = 64.0F;
   static final int GULLY_OCTAVES = 3;

   /**
    * Mountain gullies, where the preset has them (FilterSettings.Extras). Real slopes are cut by gullies that run straight down
    * them, branching as they go, with sharp ridges between. Here a noise of stripes is laid along the downhill
    * direction of the land (the raw land, smoothed over about a dozen blocks, so the direction is the same for every
    * tile that sees a spot): at each spot the stripes of a few scattered points around it are added, each turned to
    * run downhill and faded with distance, so they meet and fork like gullies rather than lying in rows. Finer sets
    * follow the coarser ones (their direction bent along the bigger gullies' sides), which makes the small gullies
    * branch off the big ones. The troughs are cut into the finished land (after every filter), the more the steeper
    * the slope, none on gentle ground and never below sea level; the ridges stay. A spot depends only on the land a
    * few blocks around it, so tiles join without seams. The cut goes to the cells' erosion, which the surfaces read.
    */
   public void gullies(Filterable map, HeightSource source) {
      if (source == null || !this.settings.extras.gullies) {
         return;
      }
      Cell[] cells = map.getBacking();
      int n = map.getBlockSize().total();
      int x0 = map.getBlockX();
      int z0 = map.getBlockZ();
      // the raw land on a world-aligned grid four blocks apart, a little past the tile, smoothed
      final int gs = 4;
      final int mb = 24;
      int fx0 = Math.floorDiv(x0 - mb, gs);
      int fz0 = Math.floorDiv(z0 - mb, gs);
      int fn = (n + 2 * mb) / gs + 3;
      float[] g = new float[fn * fn];
      for (int i = 0; i < g.length; i++) {
         int bx = (fx0 + i % fn) * gs, bz = (fz0 + i / fn) * gs;
         g[i] = (n < 200 ? source.height(bx, bz) : rawAt(source, bx, bz)) / this.unit;
      }
      float[] t = new float[g.length];
      float[] k = {0.0545F, 0.2442F, 0.4026F, 0.2442F, 0.0545F};
      for (int pass = 0; pass < 2; pass++) {
         float[] src = pass == 0 ? g : t;
         float[] dst = pass == 0 ? t : g;
         for (int z = 0; z < fn; z++) {
            for (int x = 0; x < fn; x++) {
               float sm = 0.0F;
               for (int d = -2; d <= 2; d++) {
                  int xx = pass == 0 ? Math.max(0, Math.min(fn - 1, x + d)) : x;
                  int zz = pass == 0 ? z : Math.max(0, Math.min(fn - 1, z + d));
                  sm += src[zz * fn + xx] * k[d + 2];
               }
               dst[z * fn + x] = sm;
            }
         }
      }
      // the gully noise every two blocks, laid between
      int hn = n / 2 + 2;
      float[] cut = new float[hn * hn];
      for (int hz = 0; hz < hn; hz++) {
         for (int hx = 0; hx < hn; hx++) {
            int bx = x0 + hx * 2;
            int bz = z0 + hz * 2;
            float gx = (float)bx / gs - fx0;
            float gz = (float)bz / gs - fz0;
            float dx = (bilinear(g, fn, gx + 0.5F, gz) - bilinear(g, fn, gx - 0.5F, gz)) / gs;
            float dz = (bilinear(g, fn, gx, gz + 0.5F) - bilinear(g, fn, gx, gz - 0.5F)) / gs;
            float slope = (float)Math.sqrt(dx * dx + dz * dz);
            float steep = step(slope, 0.15F, 0.6F);
            if (steep <= 0.0F) {
               continue;
            }
            // along the slope: the stripes run downhill
            float ux = -dz / slope;
            float uz = dx / slope;
            float h = 0.0F, ax = 0.0F, az = 0.0F, amp = 1.0F, freq = 1.0F, total = 0.0F;
            float[] out = new float[3];
            for (int o = 0; o < GULLY_OCTAVES; o++) {
               float vx = ux, vz = uz;
               if (o > 0) {
                  vx = ux - az * 1.5F;
                  vz = uz + ax * 1.5F;
                  float l = (float)Math.sqrt(vx * vx + vz * vz);
                  if (l > 1.0E-6F) {
                     vx /= l;
                     vz /= l;
                  }
               }
               gullyNoise((float)bx / GULLY_SCALE * freq, (float)bz / GULLY_SCALE * freq, vx, vz, this.seed + o * 7919, out);
               h += out[0] * amp;
               ax += out[1] * amp * freq;
               az += out[2] * amp * freq;
               total += amp;
               amp *= 0.45F;
               freq *= 2.1F;
            }
            h /= total;
            // the finished land must slope here too, over a broad stretch: ground a filter levelled keeps its flat
            int cx = Math.min(n - 1, hx * 2), cz = Math.min(n - 1, hz * 2);
            int xa = Math.max(0, cx - 8), xb = Math.min(n - 1, cx + 8), za = Math.max(0, cz - 8), zb = Math.min(n - 1, cz + 8);
            float fsx = (cells[cz * n + xb].height - cells[cz * n + xa].height) / this.unit / Math.max(1, xb - xa);
            float fsz = (cells[zb * n + cx].height - cells[za * n + cx].height) / this.unit / Math.max(1, zb - za);
            steep *= step((float)Math.sqrt(fsx * fsx + fsz * fsz), 0.1F, 0.35F);
            float trough = 0.5F - 0.5F * h;
            cut[hz * hn + hx] = GULLY_DEPTH * steep * (float)Math.pow(Math.max(0.0F, trough), 1.3);
         }
      }
      for (int i = 0; i < n * n; i++) {
         Cell cell = cells[i];
         if (cell.terrain.isRiver() || cell.terrain.isLake() || cell.terrain.isWetland()) {
            continue;
         }
         float d = bilinear(cut, hn, (float)(i % n) / 2.0F, (float)(i / n) / 2.0F);
         if (!(d > 0.0F)) {
            continue;
         }
         float h = cell.height / this.unit;
         float to = Math.max(Math.min(h, this.sea + 1.0F), h - d);
         if (to < h) {
            cell.height = to * this.unit;
            cell.heightErosion -= (h - to) * this.unit;
         }
      }
   }

   /**
    * Stripes along a direction round the scattered points of a grid (a point in each cell, jittered): their value at
    * (px, pz), -1 in a trough to 1 on a crest, and how it changes across x and z (for the finer sets to follow).
    */
   static void gullyNoise(float px, float pz, float dx, float dz, int seed, float[] out) {
      int ix = (int)Math.floor(px), iz = (int)Math.floor(pz);
      float fx = px - ix, fz = pz - iz;
      float v = 0.0F, vx = 0.0F, vz = 0.0F, wt = 0.0F;
      for (int j = -2; j <= 1; j++) {
         for (int i = -2; i <= 1; i++) {
            int h = (ix - i) * 73856093 ^ (iz - j) * 19349663 ^ seed * 83492791;
            h *= 0x9E3779B1;
            h ^= h >>> 15;
            h *= 0x85EBCA6B;
            h ^= h >>> 13;
            float ha = (h & 0xFFFF) / 65535.0F, hb = ((h >>> 16) & 0xFFFF) / 65535.0F;
            float ppx = fx + i - ha * 0.5F, ppz = fz + j - hb * 0.5F;
            float w = (float)Math.exp(-(ppx * ppx + ppz * ppz) * 2.0F);
            float mag = (ppx * dx + ppz * dz) * 6.2831855F;
            float c = (float)Math.cos(mag), sn = -(float)Math.sin(mag);
            v += c * w;
            vx += sn * (ppx + dx) * w;
            vz += sn * (ppz + dz) * w;
            wt += w;
         }
      }
      out[0] = v / wt;
      out[1] = vx / wt;
      out[2] = vz / wt;
   }

   /**
    * Where a climate source puts the biomes' own temperature (0 to 1) where it differs from the one the filter groups read
    * (out[0]): with the Still Life bridge the biomes follow its latitudes. NaN or untouched: out[0] for both.
    */
   public static final int BIOME_T = 18;

   private volatile List<LandAddon.World> addons;
   private volatile LandAddon.Ground groundSource;

   /** Where land add-ons read the land from as it is before any filter. */
   public void ground(LandAddon.Ground source) {
      this.groundSource = source;
   }

   /** The land add-ons of this world, made when first asked for (once the climate and the ground are set). */
   public List<LandAddon.World> addons() {
      List<LandAddon.World> is = this.addons;
      if (is == null) {
         synchronized (this) {
            is = this.addons;
            if (is == null) {
               is = this.addons = !this.settings.enabled ? List.of() : LandAddons.open(new LandAddon.Land(this.seed, this.climateSource, this.groundSource, this.unit, this.sea));
            }
         }
      }
      return is;
   }

   /**
    * Raw terrain heights, shared by every tile of a world. The coarser levels read the raw land far past each tile, so
    * neighbouring tiles look up mostly the same points: each point (on even block coordinates) is worked out once and
    * kept, in patches of 32 by 32 points. The store is dropped when the world (its height source) changes, and cleared
    * if it grows past about 100 MB. The source is held weakly: it leads to the whole world, which has to go when it is closed.
    */
   record Kept(WeakReference<HeightSource> from, ConcurrentHashMap<Long, float[]> patches) {
      Kept(HeightSource source) {
         this(new WeakReference<>(source), new ConcurrentHashMap<>());
      }

      HeightSource source() {
         return this.from.get();
      }
   }

   /** Two of them: the land with its rivers, and without (for the planning of the rivers). */
   static volatile Kept kept = new Kept(null), keptToo = kept;

   /** Drops the raw heights of every world; one that is still open works its own out again. */
   public static void forgetLand() {
      synchronized (TerrainStack.class) {
         kept = keptToo = new Kept(null);
      }
   }

   /** Runs the filters inside a run of the filters: planning rivers may be asked for from anywhere. */
   public static void apart(Runnable work) {
      Work mine = WORK.get(), coarse = COARSE.get();
      Work[] own = APART.get();
      WORK.set(own[0]);
      COARSE.set(own[1]);
      try {
         work.run();
      } finally {
         WORK.set(mine);
         COARSE.set(coarse);
      }
   }

   static final ThreadLocal<Work[]> APART = ThreadLocal.withInitial(() -> new Work[] {new Work(), new Work()});

   static float rawAt(HeightSource source, int bx, int bz) {
      if ((bx & 1) != 0 || (bz & 1) != 0) {
         return source.height((float)bx, (float)bz);
      }

      Kept of = kept;
      if (of.source() != source) {
         of = keptToo;
         if (of.source() != source) {
            synchronized (TerrainStack.class) {
               of = kept.source() == source ? kept : keptToo.source() == source ? keptToo : null;
               if (of == null) {
                  of = new Kept(source);
                  keptToo = kept;
                  kept = of;
               }
            }
         }
      }
      ConcurrentHashMap<Long, float[]> patches = of.patches;

      int px = bx >> 1;
      int pz = bz >> 1;
      long key = ((long)(px >> 5) << 32) ^ ((long)(pz >> 5) & 0xFFFFFFFFL);
      float[] patch = patches.get(key);
      if (patch == null) {
         if (patches.size() > 24000) {
            patches.clear();
         }

         float[] fresh = new float[1024];
         Arrays.fill(fresh, Float.NaN);
         patch = patches.putIfAbsent(key, fresh);
         if (patch == null) {
            patch = fresh;
         }
      }

      int i = (pz & 31) * 32 + (px & 31);
      float v = patch[i];
      if (v != v) {
         v = source.height((float)bx, (float)bz);
         patch[i] = v;
      }

      return v;
   }

   static float clamp01(float v) {
      return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
   }

   static float step(float v, float lo, float hi) {
      float t = clamp01((v - lo) / (hi - lo));
      return t * t * (3.0F - 2.0F * t);
   }

   static final class Work {
      /** The shares of the climates' presets (climate + 7 x preset; null where a climate has one), and which occur. */
      float[][] slotW;
      boolean[] slotHere;
      int slotN;
      int slotX0;
      int slotZ0;
      /** The filter being run, for its own named settings. */
      FilterSettings.StackEntry entry;
      /** How each further layer of a layered noise compares with the one before: how much finer, and how much weaker. */
      float lac = 2.0F;
      float gain = 0.5F;
      float[] sel;
      float[] fx;
      /** The twist laid down by this tile's swirls (blocks), followed by Strata and the noise filters; warpOn when any. */
      float[] warpX;
      float[] warpZ;
      boolean warpOn;
      boolean fieldOnly;
      /** The swirl's grid of raw terrain (see swirlGrid). */
      float[] swGrid;
      HeightSource swSrc;
      int swCell;
      int swX0;
      int swZ0;
      int swN;
      /** The downhill direction of each column, filled by downhill(). */
      float[] gx;
      float[] gz;
      HeightSource src;
      float unit;
      float[] raw;

      /** -1 and +1 while a filter set to vary by region is run at its two extremes, else 0. */
      float vary;
      float size;
      float shape;

      float p(Kind kind, String id) {
         for (Param param : params(kind)) {
            if (param.id().equals(id)) {
               Float set = this.entry == null ? null : this.entry.params.get(id);
               // not set: what the general sliders stood for (these are already shifted when varying by region)
               float v = set != null ? set : fallback(kind, param, this.size, this.shape, this.a, this.b);
               if (set != null && this.vary != 0.0F && param.options() == null && !id.equals("direction") && !id.equals("rot_y") && !id.equals("octaves") && !id.equals("iterations")) {
                  v += this.vary * 0.2F * (param.max() - param.min());
               }

               return Math.max(param.min(), Math.min(param.max(), v));
            }
         }

         return 0.0F;
      }

      boolean has(String id) {
         return this.entry != null && this.entry.params.containsKey(id);
      }
      float[] kept;
      final float[] spX = new float[18];
      final float[] spZ = new float[18];
      final float[] spA = new float[18];
      final float[] spB = new float[18];
      final float[] spDx = new float[18];
      final float[] spDz = new float[18];
      int spCount;
      int spCx = Integer.MIN_VALUE;
      int spCz;
      int spSeed;
      float spSpacing;
      float spDensity;
      float[] h = new float[0];
      float[] tmp;
      /** What the rain drops laid down in this run, for settling it. */
      float[] dropDep;
      /** The water model's grid (see drainage): heights, water, load, change, total, scratch, and the run order. */
      float[] flowH;
      float[] flowA;
      float[] flowQ;
      float[] flowD;
      float[] flowT;
      float[] flowB;
      long[] flowOrder;
      /** How much filters may change each column (see protection), and scratch for working it out. */
      float[] prot;
      float[] protB;
      float[] protC;
      /** The steep or flat zone of the filter being masked, judged from the smoothed land (see mask). */
      float[] zone;
      float[] zoneH;
      /** The filter being run (for settings read by shared helpers such as stepWobble). */
      Kind kind;
      /** When the filters started on this tile (System.nanoTime), for its time budget. */
      long started;
      /** For how long rivers had been planned by then (VoronoiRiverGenerator.planned): waiting for them is no slowness of the filters. */
      long planned;
      /** The raw land under the tile on the full-resolution water grid, kept for the tile's other erosion filters. */
      float[] flowRaw;
      int flowRawX;
      int flowRawZ;
      HeightSource flowRawSrc;
      /** The land before an erosion filter ran, and the lowest it may cut to (see erosionFloor). */
      float[] preEro;
      float[] floor;
      /** The tile's climate grid (see ClimateSource): per point a count and four temperature, moisture, weight. */
      float[] cg;
      float[] cf;
      int cgN;
      int cgX0;
      int cgZ0;
      boolean cgOn;
      float[] tmp2;
      float[] tmp3;
      /** The water model's spill surface: the land with every hollow filled to its rim, flats tilted to their outlet. */
      float[] flowF;
      float[] flowG;
      float[] flowF2;
      /** Smooth's copy of the land blurred over one block (its finest scale). */
      float[] fine;
      float[] mask;
      float[] sed;
      float[] ero;
      Cell[] cells;
      float[] total;
      float[] before;
      float[] land;
      /** A coarse level's land (blocks) as each filter found it, so its change is laid only on blocks like it. */
      float[] landH;
      float cs = 1.0F;
      float vs = 1.0F;
      float a = 0.5F;
      float b = 0.5F;
      float[] v0;
      float[] v1;
      float[] vs0;
      float[] vs1;
      float[] ve0;
      float[] ve1;
      float[] g0;
      float[] gs0;
      float[] ge0;
      int n;
      int x0;
      int z0;
      int seed;
      int salt;
      float sea;
      float f1;
      float px;
      float pz;
      float cellHash;
      float cellHash2;

      Work of(int length) {
         if (this.h.length != length) {
            this.h = new float[length];
            this.tmp = new float[length];
            this.tmp2 = new float[length];
            this.tmp3 = new float[length];
            this.mask = new float[length];
            this.sed = new float[length];
            this.ero = new float[length];
         }

         return this;
      }
   }
}
