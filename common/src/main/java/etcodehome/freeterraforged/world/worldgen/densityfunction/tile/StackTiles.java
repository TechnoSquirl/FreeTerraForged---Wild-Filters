package etcodehome.freeterraforged.world.worldgen.densityfunction.tile;

import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;
import java.util.stream.LongStream;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.settings.TerrainSettings;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.filter.Filter;
import etcodehome.freeterraforged.world.worldgen.cell.filter.FilterGrid;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Glaciers;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.MountainRanges;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.RealLand;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.WorldLookup;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.ZoneMap;
import etcodehome.freeterraforged.world.worldgen.densityfunction.CellSampler;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.Filterable;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack;
import etcodehome.freeterraforged.world.worldgen.feature.Icebergs;
import etcodehome.freeterraforged.world.worldgen.util.Seed;

/**
 * The shaped land, worked out on tiles of 256 blocks with a 16 block border and kept: FreeTerraForged's own cliff
 * relaxation and erosion, then the terrain filter stack, the gullies, the land of add-ons. The stack
 * reaches a chunk past the land it shapes (and much further on its coarse scales), which the small grids
 * FreeTerraForged filters on (a chunk or four, 12 blocks of border) cannot give it; every one of those grids reads
 * its land from these tiles instead, so they all agree whatever their size.
 */
public final class StackTiles {
   public static final int SIZE = 256;
   public static final int BORDER = 16;
   public static final int TOTAL = SIZE + 2 * BORDER;
   /** How many tiles are kept (about 1.5 MB each). */
   // about 1.5 MB a tile: 256 tiles (16 by 16, 4,096 blocks square) keep both the land being generated and what other
   // mods' planners read far ahead of it, so no tile is built twice
   private static final int KEPT = Math.max(9, Integer.getInteger("ftf.tilesKept", 256));
   private static final ThreadLocal<Cell> SAMPLE = ThreadLocal.withInitial(Cell::new);

   /** What the tile's filters leave in each column inside the border. */
   public static final class Data {
      final float[] height = new float[SIZE * SIZE];
      final float[] heightErosion = new float[SIZE * SIZE];
      final float[] sediment = new float[SIZE * SIZE];
      final float[] weirdness = new float[SIZE * SIZE];
      final float[] addon = new float[SIZE * SIZE];
      final float[] addonWater = new float[SIZE * SIZE];
      /** Cell.fall, where the tile has a waterfall. */
      float[] fall;
      /** The rocks in the water at a waterfall (Cell.rock), where the tile has any. */
      boolean[] rock;
      /** Glaciers (null where the tile has none): the rock's height under the ice, and the columns of their meltwater. */
      float[] ice;
      Cell[] wet;
   }

   private final GeneratorContext context;
   /** A test-plots world: tiles are of the plots' own land (TestPlots.land), never of the world with its plot edges. */
   private final boolean plots;
   private Glaciers glaciers;
   /** What works out the water of every river, glacier or none: there where glaciers are switched off too (no land was made without them). */
   private final Glaciers waters;
   private final MountainRanges ranges;
   private final TerrainStack stack;
   /** Real places' land in the ranges whose preset has one; null where no preset has. */
   private final RealLand real;
   private final Filter[] before;
   private final ConcurrentHashMap<Long, CompletableFuture<Data>> tiles = new ConcurrentHashMap<>();
   private final ConcurrentLinkedQueue<Long> order = new ConcurrentLinkedQueue<>();
   /** Tiles read since they last came up to be dropped: they go to the back instead (dropping the oldest built dropped tiles still being read, and they were built again). */
   private final ConcurrentHashMap<Long, Boolean> used = new ConcurrentHashMap<>();
   /** Tiles dropped (to count those built again). */
   private final java.util.Set<Long> dropped = ConcurrentHashMap.newKeySet();

   /**
    * Tiles dropped from those kept, packed (exactly: deflated, layers of only zeros left out): from a seventh to a half of a tile, packed in some 20 ms and
    * unpacked in a few, where building one again takes a second. Streams Reflowing's thirty planner threads read far more land than the tiles kept, and built
    * nearly every tile again and again (log: 311 of 313 tiles a minute). Up to a twelfth of the game's memory (1.2 GB of 15: some 1,700 tiles); the oldest go first.
    */
   private record Packed(byte[][] layers, float[] fall, boolean[] rock, float[] ice, Cell[] wet, long bytes) {
   }

   private final ConcurrentHashMap<Long, Packed> cold = new ConcurrentHashMap<>();
   private final ConcurrentLinkedQueue<Long> coldOrder = new ConcurrentLinkedQueue<>();
   private final AtomicLong coldBytes = new AtomicLong();
   private static final long COLD_BUDGET = Runtime.getRuntime().maxMemory() / 12;
   private static final LongAdder UNPACKED = new LongAdder();

   private static float[][] layers(Data d) {
      return new float[][] {d.height, d.heightErosion, d.sediment, d.weirdness, d.addon, d.addonWater};
   }

   private static Packed pack(Data d) {
      float[][] all = layers(d);
      byte[][] out = new byte[all.length][];
      long bytes = 256L;
      java.util.zip.Deflater deflater = new java.util.zip.Deflater(1);
      try {
         for (int k = 0; k < all.length; k++) {
            float[] v = all[k];
            boolean zero = true;
            for (int i = 0; i < v.length && zero; i++) {
               zero = Float.floatToRawIntBits(v[i]) == 0;
            }
            if (zero) {
               continue;
            }
            // each float's four bytes in four planes: the slowly changing high bytes lie together and pack much better
            int n = v.length;
            byte[] planes = new byte[n * 4];
            for (int i = 0; i < n; i++) {
               int bits = Float.floatToRawIntBits(v[i]);
               planes[i] = (byte)(bits >>> 24);
               planes[n + i] = (byte)(bits >>> 16);
               planes[2 * n + i] = (byte)(bits >>> 8);
               planes[3 * n + i] = (byte)bits;
            }
            deflater.reset();
            deflater.setInput(planes);
            deflater.finish();
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(v.length);
            byte[] buf = new byte[65536];
            while (!deflater.finished()) {
               o.write(buf, 0, deflater.deflate(buf));
            }
            out[k] = o.toByteArray();
            bytes += out[k].length;
         }
      } finally {
         deflater.end();
      }
      bytes += (d.fall == null ? 0 : 4L * d.fall.length) + (d.rock == null ? 0 : d.rock.length) + (d.ice == null ? 0 : 4L * d.ice.length);
      if (d.wet != null) {
         // a slot for each column, a cell where there is water
         bytes += 8L * d.wet.length;
         for (Cell c : d.wet) {
            bytes += c == null ? 0 : 160L;
         }
      }
      return new Packed(out, d.fall, d.rock, d.ice, d.wet, bytes);
   }

   private static Data unpack(Packed p) {
      Data d = new Data();
      float[][] all = layers(d);
      java.util.zip.Inflater inflater = new java.util.zip.Inflater();
      try {
         for (int k = 0; k < all.length; k++) {
            if (p.layers[k] == null) {
               continue;
            }
            byte[] back = new byte[all[k].length * 4];
            inflater.reset();
            inflater.setInput(p.layers[k]);
            int n = 0;
            while (n < back.length) {
               int got = inflater.inflate(back, n, back.length - n);
               if (got == 0 && (inflater.finished() || inflater.needsInput())) {
                  break;
               }
               n += got;
            }
            if (n != back.length) {
               return null;
            }
            float[] v = all[k];
            int m = v.length;
            for (int i = 0; i < m; i++) {
               v[i] = Float.intBitsToFloat((back[i] & 0xFF) << 24 | (back[m + i] & 0xFF) << 16 | (back[2 * m + i] & 0xFF) << 8 | back[3 * m + i] & 0xFF);
            }
         }
      } catch (java.util.zip.DataFormatException e) {
         return null;
      } finally {
         inflater.end();
      }
      d.fall = p.fall;
      d.rock = p.rock;
      d.ice = p.ice;
      d.wet = p.wet;
      return d;
   }

   /** Keeps a tile dropped from those kept, packed; the oldest packed ones go past the budget. */
   private void keepPacked(long key, CompletableFuture<Data> made) {
      if (made == null || !made.isDone() || made.isCompletedExceptionally() || COLD_BUDGET <= 0L) {
         return;
      }
      Packed p = pack(made.join());
      if (this.cold.put(key, p) == null) {
         this.coldOrder.offer(key);
      }
      this.coldBytes.addAndGet(p.bytes);
      while (this.coldBytes.get() > COLD_BUDGET) {
         Long oldest = this.coldOrder.poll();
         if (oldest == null) {
            break;
         }
         Packed gone = this.cold.remove(oldest);
         if (gone != null) {
            this.coldBytes.addAndGet(-gone.bytes);
         }
      }
   }

   /** before: FreeTerraForged's own height filters, run on the tile ahead of the stack. */
   /** Whether anything shapes a world made with this preset that FreeTerraForged's own filters do not do. */
   public static boolean needed(Preset preset) {
      FilterSettings filters = preset.filters();
      return filters.testPlots || filters.glaciers.on || filters.extras.gullies || preset.terrain().general.zones != null
         || !filters.runOrder().isEmpty() || !filters.land.isEmpty() || filters.picks.values().stream().flatMap(List::stream).anyMatch(pick -> pick.on)
         || filters.enabled && !LandAddons.all().isEmpty();
   }

   public StackTiles(GeneratorContext context, Filter... before) {
      this.context = context;
      this.plots = TestPlots.on(context);
      this.before = before;
      this.stack = new TerrainStack(context.preset.filters(), context.levels, (int)context.seed.root());
      Heightmap heightmap = context.heightmap;
      // FreeTerraForged's climate runs smoothly from point to point (no regions with one climate each), so every
      // point is its own "region": its temperature and moisture, brought from -1..1 to the 0..1 the stack reads
      // (read from a grid of points 32 blocks apart, kept: a point costs as much as a column of land, and land
      // add-ons ask for the climate of hundreds of blocks around)
      this.stack.climate((x, z, reach, out) -> {
         float gx = x / CLIMATE_STEP;
         float gz = z / CLIMATE_STEP;
         int ix = (int)Math.floor(gx);
         int iz = (int)Math.floor(gz);
         float fx = gx - ix;
         float fz = gz - iz;
         float t = 0.0F;
         float m = 0.0F;
         float above = 0.0F;
         float kt = 0.0F;
         for (int k = 0; k < 4; k++) {
            int nx = ix + (k & 1);
            int nz = iz + (k >> 1);
            float[] block = this.climate(nx >> 4, nz >> 4);
            int o = ((nz & 15) * 16 + (nx & 15)) * 4;
            float w = ((k & 1) == 0 ? 1.0F - fx : fx) * ((k >> 1) == 0 ? 1.0F - fz : fz);
            t += w * block[o];
            m += w * block[o + 1];
            above += w * block[o + 2];
            kt += w * block[o + 3];
         }

         out[0] = t;
         out[1] = m;
         out[2] = 1.0F;
         out[3] = x;
         out[4] = z;
         // how high the land stands here before any filter (blocks above the sea, below 0 in the sea)
         out[19] = above;
         // the biomes' own temperature; the filter groups read out[0], the terrain's
         out[TerrainStack.BIOME_T] = kt;
         out[20] = 1.0F;
         return 1;
      });
      this.ranges = new MountainRanges(context);
      this.stack.ranges(this.ranges);
      Map<String, String> land = this.stack.settings.land;
      int side = MountainRanges.CELL;
      this.real = land.isEmpty() ? null : new RealLand(
         this.ranges, new RealLand.Places() {
            @Override
            public String at(int x, int z) {
               String name = StackTiles.this.stack.presetNameAt(x * side + side / 2, z * side + side / 2), low = land.get(name + "@lowlands");
               return low != null && StackTiles.this.ranges.low(x, z) ? low : land.get(name);
            }

            @Override
            public boolean known() {
               return !StackTiles.this.climateUnknown();
            }
         }, (int)context.seed.root(), context.levels.unit, context.levels.water
      );
      TerrainSettings.Zones zones = context.preset.terrain().general.zones;
      this.themes = zones == null || !zones.fantasy() || this.real == null || this.plots ? null : new Themes(
         new ZoneMap(Seed.toInt(context.seed.root() + 789125L), zones),
         (x, z) -> BRIDGE_TEMPERATURE != null || TEST_EQUATOR != null ? bridgeTemperature(x, z) : 0.5F, (int)context.seed.root(), context.levels.unit, context.levels.water);
      if (this.real != null && !this.plots) {
         heightmap.shape()[0] = new Heightmap.Shape() {
            @Override
            public void apply(Cell cell, float x, float z) {
               // which place lies where follows the climate. While that is unknown (a world's first moments) nothing
               // worked out from it is kept, and every point worked out all of it again: a new world stood still for
               // minutes. The rivers are planned without places then, and again once it is known.
               if (this.known()) {
                  StackTiles.this.placed(cell, x, z);
               }
            }

            @Override
            public boolean known() {
               return !StackTiles.this.climateUnknown();
            }

            @Override
            public boolean learn() {
               Runnable ask = StackTiles.this.learner;
               if (ask != null && !this.known()) {
                  ask.run();
               }
               return this.known();
            }

            @Override
            public void prepare(int x0, int z0, int x1, int z1) {
               StackTiles.this.ranges.prepare(x0, z0, x1, z1);
            }

            @Override
            public float sunk(float x, float z) {
               return this.known() ? StackTiles.this.sunk(x, z) : 0.0F;
            }
         };
      }
      {
         this.waters = new Glaciers(context, context.preset.filters().glaciers, new Glaciers.Climate() {
            @Override
            public float temperature(int x, int z) {
               if (!StackTiles.this.plots && (BRIDGE_TEMPERATURE != null || TEST_EQUATOR != null)) {
                  return 2.0F * bridgeTemperature(x, z) - 1.0F;
               }
               Cell cell = SAMPLE.get().reset();
               heightmap.applyRaw(cell, (float)x, (float)z, true);
               return cell.temperature;
            }

            @Override
            public float scale() {
               return bridgeScale();
            }

            @Override
            public void real(Cell cell, float x, float z) {
               StackTiles.this.real(cell, x, z);
            }

            @Override
            public Glaciers.Eroded eroded(Glaciers.Glacier g, LongStream places) {
               Map<Long, float[]> made = new ConcurrentHashMap<>();
               long[] tiles = places.map(p -> key((int)(p >> 32) >> 8, (int)p >> 8)).distinct().toArray();
               Arrays.stream(tiles).parallel().forEach(k -> made.put(k, StackTiles.this.erodedTile((int)(k >> 32), (int)k, g)));
               return (x, z) -> made.get(key(x >> 8, z >> 8))[(z & 255) * SIZE + (x & 255)];
            }
         });
      }
      this.glaciers = context.preset.filters().glaciers.on ? this.waters : null;
      // (for land add-ons: the land as it is before any filter)
      this.stack.ground(this::ground);
      this.finished = new Heightmap.FinishedLand() {
         @Override
         public Heightmap heightmap() {
            return heightmap;
         }

         @Override
         public boolean wanted() {
            return !BUILDING.get() && plannerCalls();
         }

         @Override
         public void applyPoint(Cell cell, float x, float z) {
            StackTiles.this.applyPoint(cell, x, z);
         }
      };
      Heightmap.registerFinished(this.finished);
   }

   private Heightmap.FinishedLand finished;

   /**
    * Streams Reflowing lays its streams on the heights it reads from the general height lookup (Heightmap.apply). That
    * is the land before erosion and filters: its streams then hung in the air where the finished land is lower and were
    * buried where it is higher. It is given the finished land there. Who asks is told by the caller, not by the thread:
    * Worldgen Accelerator fills the raw-land cache through the same lookup, on any thread, and given finished land it
    * waited for a tile that waited for that very cache (deadlock). Its biome questions stay quick
    * (FilteredChunkCache.quick).
    */
   private static final StackWalker CALLERS = StackWalker.getInstance();

   /**
    * Whether the first code outside this mod that led here is Streams Reflowing's, and it asks for land to lay streams on:
    * not for a biome, and not for the survey it makes once as it starts in a world (StreamsWorldgen.engine), which looks
    * at places thousands of blocks apart, one after the other, while the world waits to load. A finished tile for each of
    * those took minutes; the raw land does for a survey.
    */
   private static boolean plannerCalls() {
      return CALLERS.walk(frames -> {
         Iterator<StackWalker.StackFrame> all = frames.iterator();
         while (all.hasNext()) {
            String name = all.next().getClassName();
            if (name.startsWith("etcodehome.")) {
               if (name.contains("Biome")) {
                  return false;
               }
            } else if (!name.startsWith("java.") && !name.startsWith("jdk.")) {
               if (!name.startsWith("dev.streamsreflowing.") && !name.startsWith("streamsreflowing.")) {
                  return false;
               }
               while (all.hasNext()) {
                  StackWalker.StackFrame frame = all.next();
                  if (frame.getMethodName().equals("engine") && frame.getClassName().endsWith(".StreamsWorldgen")) {
                     return false;
                  }
                  if (frame.getClassName().startsWith("net.minecraft.")) {
                     break;
                  }
               }
               return true;
            }
         }
         return false;
      });
   }

   /** Threads of mods that plan on the land ahead of generation: Streams Reflowing's (streamsreflowing-..., sr-...). */
   private static final String[] PLANNER_THREADS = "streamsreflowing,sr-".split(",");
   private static final ThreadLocal<Boolean> PLANNER = ThreadLocal.withInitial(() -> {
      String name = Thread.currentThread().getName().toLowerCase(Locale.ROOT);
      for (String prefix : PLANNER_THREADS) {
         if (!prefix.isEmpty() && name.startsWith(prefix.trim())) {
            return true;
         }
      }
      return false;
   });
   /** Whether this thread belongs to a mod that plans on the land ahead of generation (Streams Reflowing). */
   public static boolean plannerThread() {
      return PLANNER.get();
   }

   /** Set while this thread builds a tile: what the tile is built from is the raw land, never the finished. */
   private static final ThreadLocal<Boolean> BUILDING = ThreadLocal.withInitial(() -> false);
   private static final LongAdder PLANNER_READS = new LongAdder();
   private static final AtomicLong PLANNER_LOG = new AtomicLong(System.nanoTime() + 60_000_000_000L);

   /** Threads that must never wait for a tile to be built (the game's own): they get finished land only where it is built. */
   private static final ThreadLocal<Boolean> NO_BUILD = ThreadLocal.withInitial(() -> {
      String name = Thread.currentThread().getName();
      return name.equals("Server thread") || name.equals("Render thread");
   });

   /** A finished tile, or null where it is not built and this thread must not build it. */
   private Data finishedTile(int tx, int tz) {
      if (BUILDING.get()) {
         return null;
      }
      if (NO_BUILD.get()) {
         CompletableFuture<Data> made = this.tiles.get(key(tx, tz));
         return made != null && made.isDone() && !made.isCompletedExceptionally() ? made.join() : null;
      }
      return this.tile(tx, tz);
   }

   /**
    * Over a cell holding the raw land (from FreeTerraForged's cell sampler): the finished land there, where its tile is
    * built already. Never builds one: biomes are asked for all over the world (the spawn search, structures, locate), and
    * building tiles for each of those stalled world creation for minutes. The chunk being given its biomes has its tiles
    * built first (prepare, from TerraForgedChunkGenerator.createBiomes).
    */
   public void finish(Cell cell, int x, int z) {
      if (BUILDING.get()) {
         return;
      }
      if (this.plots) {
         x = TestPlots.land(x);
         z = TestPlots.land(z);
      }
      CompletableFuture<Data> made = this.tiles.get(key(x >> 8, z >> 8));
      Data data = made != null && made.isDone() && !made.isCompletedExceptionally() ? made.join() : null;
      if (data != null) {
         copy(data, cell, (z & 255) * SIZE + (x & 255));
      }
   }

   private final ConcurrentHashMap<Long, Integer> making = new ConcurrentHashMap<>();

   /** A chunk's biomes are being chosen (on), or have been (off). */
   public void making(int chunkX, int chunkZ, boolean on) {
      this.making.merge(key(chunkX, chunkZ), on ? 1 : -1, (a, b) -> a + b == 0 ? null : a + b);
   }

   /** Whether a biome asked for at a quart is for a chunk being made, which gets the finished land; others get a quick look. */
   public boolean isMaking(int quartX, int quartZ) {
      return this.making.containsKey(key(quartX >> 2, quartZ >> 2));
   }

   /** Builds the tiles a chunk's biomes read, the chunk and `margin` blocks round it, before they are chosen. */
   public void prepare(int blockX, int blockZ, int margin) {
      if (this.plots) {
         // a chunk's neighbours may be another plot's, whose land is somewhere else altogether
         for (int z = blockZ - margin; z <= blockZ + 15 + margin; z += 16) {
            for (int x = blockX - margin; x <= blockX + 15 + margin; x += 16) {
               this.tile(TestPlots.land(x) >> 8, TestPlots.land(z) >> 8);
            }
         }
         return;
      }
      for (int tz = (blockZ - margin) >> 8; tz <= (blockZ + 15 + margin) >> 8; tz++) {
         for (int tx = (blockX - margin) >> 8; tx <= (blockX + 15 + margin) >> 8; tx++) {
            this.tile(tx, tz);
         }
      }
   }

   /** The finished Cell.addon at a block where its tile is built, NaN where it is not. */
   public float addonAt(int x, int z) {
      if (this.plots) {
         x = TestPlots.land(x);
         z = TestPlots.land(z);
      }
      CompletableFuture<Data> made = this.tiles.get(key(x >> 8, z >> 8));
      if (made == null || !made.isDone() || made.isCompletedExceptionally()) {
         return Float.NaN;
      }
      return made.join().addon[(z & 255) * SIZE + (x & 255)];
   }

   private static void copy(Data data, Cell cell, int i) {
      cell.preErosionHeight = cell.height;
      cell.height = data.height[i];
      cell.heightErosion = data.heightErosion[i];
      cell.sediment = data.sediment[i];
      cell.weirdness = data.weirdness[i];
      cell.addon = data.addon[i];
      cell.addonWater = data.addonWater[i];
      cell.fall = data.fall == null ? 0.0F : data.fall[i];
      cell.rock = data.rock != null && data.rock[i];
      if (data.ice != null) {
         cell.ice = data.ice[i];
      }
      Cell wet = data.wet == null ? null : data.wet[i];
      if (wet != null) {
         // a lake or river the glacier's meltwater cut: what FreeTerraForged's own river cells carry
         cell.terrain = wet.terrain;
         cell.riverWaterLevel = wet.riverWaterLevel;
         cell.erosionMask = wet.erosionMask;
         cell.waterTable = wet.waterTable;
         cell.globalContinentScale = wet.globalContinentScale;
         cell.continentSizeModifier = wet.continentSizeModifier;
         cell.riverZone = wet.riverZone;
         cell.riverMask = wet.riverMask;
         cell.flowAngle = wet.flowAngle;
         cell.hasFlow = wet.hasFlow;
      }
   }

   /**
    * Builds the tiles round one a planner has just reached, on spare cores, before it asks for them: the newest wishes first, and only a few of them
    * waiting (the oldest are given up). With no bound, thirty planner threads moving over the land queued tiles faster than twelve threads could build
    * them, and built them long after anyone wanted them: chunks waited five minutes for one region's plan.
    */
   private static final LongAdder AHEAD_DROPPED = new LongAdder(), BUILT = new LongAdder(), BUILT_AGAIN = new LongAdder();
   private static final int AHEAD_WAITING = 24;
   private static final java.util.concurrent.LinkedBlockingDeque<Runnable> AHEAD_QUEUE = new java.util.concurrent.LinkedBlockingDeque<>(AHEAD_WAITING) {
      @Override
      public boolean offer(Runnable r) {
         return this.offerFirst(r);
      }
   };
   private static final ExecutorService AHEAD = new java.util.concurrent.ThreadPoolExecutor(
      Math.max(2, Runtime.getRuntime().availableProcessors() / 4), Math.max(2, Runtime.getRuntime().availableProcessors() / 4), 30L, java.util.concurrent.TimeUnit.SECONDS,
      AHEAD_QUEUE, r -> {
         Thread t = new Thread(r, "ftf-tiles-ahead");
         t.setDaemon(true);
         t.setPriority(Thread.NORM_PRIORITY - 1);
         return t;
      }, (r, pool) -> {
         // full: the oldest wish goes
         AHEAD_QUEUE.pollLast();
         AHEAD_DROPPED.increment();
         AHEAD_QUEUE.offerFirst(r);
      });
   /** The tiles waiting to be built ahead (not asked twice). */
   private final java.util.Set<Long> pending = ConcurrentHashMap.newKeySet();
   /** How many tiles round it: one ring (timed with six planner threads over 1,536 blocks each: none 99 s, one ring 77 s, three rings 96 s, building 54 tiles too many) (-Dftf.tilesAhead, 0: none). */
   private static final int AHEAD_REACH = Integer.getInteger("ftf.tilesAhead", 1);

   private void ahead(int tx, int tz) {
      for (int ring = 1; ring <= AHEAD_REACH; ring++) {
         for (int dz = -ring; dz <= ring; dz++) {
            for (int dx = -ring; dx <= ring; dx++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) != ring || this.tiles.containsKey(key(tx + dx, tz + dz))) {
                  continue;
               }
               int ax = tx + dx, az = tz + dz;
               long k = key(ax, az);
               if (!this.pending.add(k)) {
                  continue;
               }
               AHEAD.execute(() -> {
                  try {
                     if (!this.tiles.containsKey(k)) {
                        this.tile(ax, az);
                     }
                  } catch (RuntimeException e) {
                     // whoever needs that tile builds it, and reports why it cannot be
                  } finally {
                     this.pending.remove(k);
                  }
               });
            }
         }
      }
   }

   /** Where a planner's thread has been reading: its last tile, and how many tiles running it had to build far from the last. */
   private static final class Trail {
      int tx = Integer.MIN_VALUE;
      int tz;
      int scattered;
   }

   private static final ThreadLocal<Trail> TRAIL = ThreadLocal.withInitial(Trail::new);
   /** After this many tiles in a row built for single far-apart places, such places get the raw land: no planner may hold the game up. */
   private static final int SCATTERED = 6;

   /** The finished land at one point, over a cell that holds the raw land there. */
   public void applyPoint(Cell cell, float x, float z) {
      int wx = (int)Math.floor(x), wz = (int)Math.floor(z);
      if (this.plots) {
         wx = TestPlots.land(wx);
         wz = TestPlots.land(wz);
      }
      int tx = wx >> 8, tz = wz >> 8;
      Trail trail = TRAIL.get();
      boolean close = trail.tx != Integer.MIN_VALUE && Math.abs(tx - trail.tx) <= 1 && Math.abs(tz - trail.tz) <= 1;
      boolean moved = tx != trail.tx || tz != trail.tz;
      trail.tx = tx;
      trail.tz = tz;
      if (close) {
         trail.scattered = 0;
      }
      boolean fresh = !this.tiles.containsKey(key(tx, tz));
      if (fresh && !close && ++trail.scattered > SCATTERED) {
         return;
      }
      if (fresh && close && moved) {
         // it is working its way over the land: what lies round here is wanted next
         this.ahead(tx, tz);
      }
      Data data = this.tile(tx, tz);
      copy(data, cell, (wz & 255) * SIZE + (wx & 255));
      PLANNER_READS.increment();
      long now = System.nanoTime(), next = PLANNER_LOG.get();
      if (now >= next && PLANNER_LOG.compareAndSet(next, now + 60_000_000_000L)) {
         FTFCommon.LOGGER.info(String.format(Locale.ROOT,
            "Finished land given to other mods' planners (Streams Reflowing) in the last minute: %,d heights; tiles built %,d (%,d of them again after being dropped), unpacked %,d (%,d MB packed), wishes to build ahead given up %,d",
            PLANNER_READS.sumThenReset(), BUILT.sumThenReset(), BUILT_AGAIN.sumThenReset(), UNPACKED.sumThenReset(), this.coldBytes.get() >> 20, AHEAD_DROPPED.sumThenReset()));
      }
   }

   private static final int CLIMATE_STEP = 32;
   private final ConcurrentHashMap<Long, float[]> climates = new ConcurrentHashMap<>();

   /**
    * The Still Life bridge's own temperature at sea level (-1..1, NaN until it knows the world), when the bridge is
    * installed: with its latitude climate the biomes follow it rather than FreeTerraForged's temperature, and what is
    * placed by climate (glaciers, zones, land add-ons) must too.
    * -Dftf.biomeClimate=ftf keeps FreeTerraForged's temperature.
    */
   private static final MethodHandle BRIDGE_TEMPERATURE = bridgeTemperature();
   private static volatile boolean bridgeLogged;

   /** Offline tests only: a stand-in for the bridge's latitude temperature, with Still Life's equator at this z. */
   private static final String TEST_EQUATOR = System.getProperty("ftf.testEquator");

   /** Whether the biomes have a climate of their own (the Still Life bridge's), given to land add-ons as TerrainStack.BIOME_T. */
   public static boolean biomeClimate() {
      return BRIDGE_TEMPERATURE != null || TEST_EQUATOR != null;
   }

   private static MethodHandle bridgeTemperature() {
      if ("ftf".equals(System.getProperty("ftf.biomeClimate"))) {
         return null;
      }
      try {
         Class<?> bridge = Class.forName("stilllife.ftfbridge.StillLifeClimateBridge", false, StackTiles.class.getClassLoader());
         Method m = bridge.getDeclaredMethod("seaLevelTemperature", int.class, int.class);
         m.setAccessible(true);
         return MethodHandles.lookup().unreflect(m);
      } catch (Throwable t) {
         return null;
      }
   }

   private static final MethodHandle BRIDGE_SCALE = bridgeScaleHandle();

   private static MethodHandle bridgeScaleHandle() {
      try {
         Method m = Class.forName("stilllife.ftfbridge.StillLifeClimateBridge", false, StackTiles.class.getClassLoader()).getDeclaredMethod("verticalScale");
         m.setAccessible(true);
         return MethodHandles.lookup().unreflect(m);
      } catch (Throwable t) {
         return null;
      }
   }

   /** How tall this world's mountains are against Still Life's own (the bridge measures it, and sets its snow line by it). */
   /** The scale where there is no bridge to ask (-Dftf.testScale: a world's own, for tests; the bridge logs it). */
   private static final float TEST_SCALE = Float.parseFloat(System.getProperty("ftf.testScale", "0.7"));

   private float bridgeScale() {
      if (BRIDGE_SCALE != null && this.bridgeIsOurs()) {
         try {
            return Math.max(0.2F, Math.min(1.5F, (float)(double)BRIDGE_SCALE.invokeExact()));
         } catch (Throwable t) {
            // the usual
         }
      }
      return BRIDGE_SCALE != null ? 1.0F : TEST_SCALE;
   }

   private static final MethodHandle BRIDGE_CONTEXT = bridgeHandle("lastContext", GeneratorContext.class), BRIDGE_SEED = bridgeHandle("lastSeed", long.class);

   private static MethodHandle bridgeHandle(String name, Class<?> gives) {
      try {
         Method m = Class.forName("stilllife.ftfbridge.StillLifeClimateBridge", false, StackTiles.class.getClassLoader()).getDeclaredMethod(name);
         m.setAccessible(true);
         return MethodHandles.lookup().unreflect(m).asType(java.lang.invoke.MethodType.methodType(gives));
      } catch (Throwable t) {
         return null;
      }
   }

   private volatile boolean ended;

   /**
    * Whether the bridge speaks of this world. It goes on with the climate of the world before until the new one has asked
    * for its first biome: rivers planned meanwhile were planned on another world's zones and places, and lay in slots.
    * (A preview, which teaches the bridge nothing, takes what there is.)
    */
   private boolean bridgeIsOurs() {
      if (BRIDGE_CONTEXT == null || BRIDGE_SEED == null || this.learner == null) {
         return true;
      }
      try {
         GeneratorContext of = (GeneratorContext)BRIDGE_CONTEXT.invokeExact();
         if (of == null || of == this.context) {
            return true;
         }
         // (the same world by another context of its own; not one left and made again from the same seed)
         return (long)BRIDGE_SEED.invokeExact() == this.context.seed.root() && !(of.filters != null && of.filters.stackTiles() != null && of.filters.stackTiles().ended);
      } catch (Throwable t) {
         return true;
      }
   }

   /** The bridge's temperature (0..1) at a point, or NaN where it has none. */
   /** For tests: so many seconds the climate is not known yet, as at the start of a real world. */
   private static final long TEST_LATE = System.nanoTime() + Long.getLong("ftf.testLate", 0L) * 1000000000L;

   private float bridgeTemperature(int x, int z) {
      if (TEST_EQUATOR != null) {
         if (System.nanoTime() < TEST_LATE) {
            return Float.NaN;
         }
         float t = 1.0F - 2.0F * Math.abs(z - Float.parseFloat(TEST_EQUATOR)) / 50000.0F;
         return 0.5F + 0.5F * Math.max(-1.0F, Math.min(1.0F, t));
      }
      if (BRIDGE_TEMPERATURE == null || !this.bridgeIsOurs()) {
         return Float.NaN;
      }
      try {
         float t = (float)BRIDGE_TEMPERATURE.invokeExact(x, z);
         if (!bridgeLogged && !Float.isNaN(t)) {
            bridgeLogged = true;
            FTFCommon.LOGGER.info("What is placed by climate follows the Still Life bridge's, as its biomes do");
         }
         return Float.isNaN(t) ? Float.NaN : 0.5F + 0.5F * Math.max(-1.0F, Math.min(1.0F, t));
      } catch (Throwable e) {
         return Float.NaN;
      }
   }

   /**
    * The temperature and moisture (0 to 1) and the land's height above the sea (blocks, before any filter) of 16 by 16
    * points CLIMATE_STEP blocks apart.
    */
   private float[] climate(int bx, int bz) {
      long key = key(bx, bz);
      float[] block = this.climates.get(key);
      if (block == null) {
         block = new float[16 * 16 * 4];
         // its own cell: this is asked for in the middle of working out a point held in SAMPLE (RealLand, by way of presetNameAt)
         Cell cell = new Cell();
         float unit = this.context.levels.unit;
         float sea = this.context.levels.water;
         // kept only when the bridge (if there is one) already knew the world, so its climate is never mixed with ours
         // (from its first point on: where it became known in the middle of a block, the first of it had ours)
         boolean keep = BRIDGE_TEMPERATURE == null && TEST_EQUATOR == null || !this.climateUnknown();
         for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
               int wx = (bx * 16 + x) * CLIMATE_STEP, wz = (bz * 16 + z) * CLIMATE_STEP;
               cell.reset();
               // without rivers: they are planned on the real places' land, and which place lies where follows this climate
               this.context.heightmap.applyDry(cell, (float)wx, (float)wz);
               // a plot's climate is its own, whatever the bridge has at that latitude
               float t = this.plots ? 0.5F + 0.5F * cell.temperature : bridgeTemperature(wx, wz);
               block[(z * 16 + x) * 4] = 0.5F + 0.5F * cell.temperature;
               block[(z * 16 + x) * 4 + 1] = 0.5F + 0.5F * cell.moisture;
               block[(z * 16 + x) * 4 + 2] = (cell.height - sea) / unit;
               block[(z * 16 + x) * 4 + 3] = Float.isNaN(t) ? 0.5F + 0.5F * cell.temperature : t;
            }
         }

         if (keep) {
            if (this.climates.size() > 4096) {
               this.climates.clear();
            }

            this.climates.put(key, block);
         }
      }

      return block;
   }

   public Glaciers glaciers() {
      return this.glaciers;
   }

   /** The glaciers near an area of land (in the tiles' own places: TestPlots.land). */
   private List<Glaciers.Glacier> glaciersNear(int x0, int z0, int n) {
      if (this.glaciers == null) {
         return List.of();
      }
      try {
         return this.glaciers.near(x0, z0, x0 + n - 1, z0 + n - 1);
      } catch (RuntimeException e) {
         FTFCommon.LOGGER.error("Could not work out the glaciers near {} {}: none there", x0, z0, e);
         return List.of();
      }
   }

   /** Whether the Still Life bridge has not been asked about this world yet, so that its climate is not known. */
   private volatile Runnable learner;

   /** What makes a world's climate known (its chunk generator does; a preview has none). */
   public void learner(Runnable ask) {
      boolean known = !this.climateUnknown();
      this.learner = ask;
      if (known && this.climateUnknown()) {
         // (it was the climate of the world before)
         this.forget();
      }
   }

   public boolean climateUnknown() {
      return (BRIDGE_TEMPERATURE != null || TEST_EQUATOR != null) && !this.plots && Float.isNaN(bridgeTemperature(0, 0));
   }

   private final Themes themes;

   private Icebergs icebergs;

   /** The icebergs at sea, or null where the climate is not known (yet). */
   public synchronized Icebergs icebergs() {
      if (this.icebergs == null && !this.plots && (BRIDGE_TEMPERATURE != null || TEST_EQUATOR != null) && !this.climateUnknown()) {
         this.icebergs = new Icebergs(this.context, (x, z) -> 2.0F * bridgeTemperature(x, z) - 1.0F, (int)this.context.seed.root() + 5501);
      }
      return this.icebergs;
   }

   /** The zones out of a story, or null where the preset has none. */
   public Themes themes() {
      return this.themes;
   }

   /** Gives a cell without rivers the land of the real place or the theme that lies there. */
   private boolean placed(Cell cell, float x, float z) {
      boolean is = this.real.apply(cell, x, z);
      return this.themes != null && this.themes.apply(cell, x, z) || is;
   }

   public TerrainStack stack() {
      return this.stack;
   }

   /** The land before any filter: the terrain's own or a real place's, with the rivers carved into it. */
   private void ground(Cell cell, float x, float z) {
      Heightmap heightmap = this.context.heightmap;
      heightmap.applyTerrain(cell, x, z);
      if (this.real != null) {
         this.placed(cell, x, z);
      }
      heightmap.applyRivers(cell, x, z, heightmap.continent().getRivermap(cell));
   }

   /**
    * The heights a structure is laid out on: the finished land. The general lookup gives the land before real places'
    * land and the filters, except where a chunk happens to be finished already: the houses of one village stood on two
    * different lands, some a hundred blocks up in the air. For one chunk's structures, on one thread.
    */
   public CellSampler.LookupOverride forStructures(WorldLookup lookup) {
      Map<Long, Cell> kept = new HashMap<>();
      return (x, z, climate) -> {
         if (climate) {
            // a biome's question: answered as ever
            return null;
         }
         long key = key(x, z);
         Cell cell = kept.get(key);
         if (cell == null) {
            int lx = this.plots ? TestPlots.land(x) : x, lz = this.plots ? TestPlots.land(z) : z;
            Data data = this.finishedTile(lx >> 8, lz >> 8);
            if (data == null) {
               return null;
            }
            cell = new Cell();
            lookup.applyCell(cell, x, z, false, false);
            copy(data, cell, (lz & 255) * SIZE + (lx & 255));
            kept.put(key, cell);
         }
         return cell;
      };
   }

   /** The land before any filter at a point, rivers and real places' land included, into a cell of the caller's. */
   public void land(Cell cell, float x, float z) {
      this.ground(cell, x, z);
   }

   /** The land before any filter and with no river in it. */
   private void dry(Cell cell, float x, float z) {
      this.context.heightmap.applyDry(cell, x, z);
      if (this.real != null) {
         this.placed(cell, x, z);
      }
      cell.uncarved = cell.height;
   }

   private final TerrainStack.HeightSource wetLand = this::source;

   private float dryHeight(float x, float z) {
      Cell cell = new Cell();
      this.context.heightmap.applyTerrain(cell, x, z);
      if (this.real != null) {
         this.placed(cell, x, z);
      }
      return cell.height;
   }

   /** Points so many blocks apart hold how far the filters sink the land at large. */
   private static final int SUNK = 8;
   /** The patches it is worked out in (blocks), the land round each, and how far apart the land itself is worked out. */
   private static final int PATCH = 128, ROUND = 12, APART = 16, FURTHER = 36, EVERY = 4;
   private final ConcurrentHashMap<Long, CompletableFuture<float[]>> sinks = new ConcurrentHashMap<>();
   /** For tests: the tiles eroded for the planning of rivers, and the time that took on all cores together (nanoseconds). */
   public static final AtomicLong SUNK_TILES = new AtomicLong(), SUNK_TIME = new AtomicLong();

   /**
    * How much higher (below 0: lower) erosion and the filters leave the land at large at a place: worked out on the land
    * without rivers, so that the rivers can be planned by it. Single bumps and gullies are not in it.
    */
   private float sunk(float x, float z) {
      float gx = x / SUNK, gz = z / SUNK;
      int ix = (int)Math.floor(gx), iz = (int)Math.floor(gz);
      float fx = gx - ix, fz = gz - iz;
      float a = this.sunkAt(ix, iz) * (1.0F - fx) + this.sunkAt(ix + 1, iz) * fx;
      float b = this.sunkAt(ix, iz + 1) * (1.0F - fx) + this.sunkAt(ix + 1, iz + 1) * fx;
      float sunk = a * (1.0F - fz) + b * fz;
      return this.themes == null ? sunk : sunk * (1.0F - this.themes.hold(this.themes.look(x, z)));
   }

   private float sunkAt(int ix, int iz) {
      int side = PATCH / SUNK;
      long key = key(Math.floorDiv(ix, side), Math.floorDiv(iz, side));
      CompletableFuture<float[]> made = this.sinks.get(key);
      if (made == null) {
         CompletableFuture<float[]> mine = new CompletableFuture<>();
         made = this.sinks.putIfAbsent(key, mine);
         if (made == null) {
            try {
               TerrainStack.apart(() -> mine.complete(this.sink(Math.floorDiv(ix, side), Math.floorDiv(iz, side))));
            } catch (Throwable t) {
               this.sinks.remove(key);
               mine.completeExceptionally(t);
               throw t;
            }
            made = mine;
         }
      }
      return made.join()[Math.floorMod(iz, side) * side + Math.floorMod(ix, side)];
   }

   private float[] sink(int tx, int tz) {
      long t = System.nanoTime();
      boolean outer = BUILDING.get();
      BUILDING.set(true);
      try {
         int x0 = tx * PATCH - ROUND, z0 = tz * PATCH - ROUND, side = PATCH / SUNK, r = 9, n = PATCH + 2 * ROUND, pn = (n + 2 * FURTHER - 1 + APART - 1) / APART + 1;
         // (the gullies look some way past a patch)
         int ox = x0 - FURTHER, oz = z0 - FURTHER;
         Cell[] points = new Cell[pn * pn];
         float highest = 0.0F;
         for (int i = 0; i < points.length; i++) {
            this.dry(points[i] = new Cell(), ox + i % pn * APART, oz + i / pn * APART);
            highest = Math.max(highest, points[i].height);
         }
         if (highest <= this.context.levels.water) {
            return new float[side * side];
         }
         Cell[] cells = new Cell[n * n];
         float[] was = new float[cells.length];
         for (int i = 0; i < cells.length; i++) {
            int x = i % n + FURTHER, z = i / n + FURTHER, px = Math.min(pn - 2, x / APART), pz = Math.min(pn - 2, z / APART);
            float fx = x / (float)APART - px, fz = z / (float)APART - pz;
            int at = pz * pn + px;
            Cell cell = cells[i] = new Cell();
            cell.copyFrom(points[at + (fx > 0.5F ? 1 : 0) + (fz > 0.5F ? pn : 0)]);
            cell.height = (points[at].height * (1.0F - fx) + points[at + 1].height * fx) * (1.0F - fz) + (points[at + pn].height * (1.0F - fx) + points[at + pn + 1].height * fx) * fz;
            cell.uncarved = was[i] = cell.height;
         }
         Grid grid = new Grid(x0, z0, cells, new Size(PATCH, ROUND, n));
         // (its own filters know of cells wider than a block, and take most of the time)
         int rn = (n - 1) / EVERY + 2;
         Cell[] rough = new Cell[rn * rn];
         for (int i = 0; i < rough.length; i++) {
            rough[i] = new Cell();
            rough[i].copyFrom(cells[Math.min(n - 1, i / rn * EVERY) * n + Math.min(n - 1, i % rn * EVERY)]);
         }
         Grid wide = new Grid(x0, z0, rough, new Size(PATCH / EVERY, ROUND / EVERY, rn), EVERY);
         for (Filter filter : this.before) {
            filter.apply(wide, x0, z0, 1);
         }
         for (int i = 0; i < cells.length; i++) {
            int x = i % n, z = i / n, at = z / EVERY * rn + x / EVERY;
            float fx = x % EVERY / (float)EVERY, fz = z % EVERY / (float)EVERY;
            float by = 0.0F;
            for (int q = 0; q < 4; q++) {
               int c = at + (q & 1) + (q >> 1) * rn, o = Math.min(n - 1, c / rn * EVERY) * n + Math.min(n - 1, c % rn * EVERY);
               by += (rough[c].height - was[o]) * ((q & 1) == 0 ? 1.0F - fx : fx) * ((q >> 1) == 0 ? 1.0F - fz : fz);
            }
            cells[i].height += by;
         }
         for (Cell cell : cells) {
            cell.temperature = 0.5F + 0.5F * cell.temperature;
            cell.moisture = 0.5F + 0.5F * cell.moisture;
         }
         // (the stack's own filters are left out: they mostly roughen the land, and on patches this small planning took minutes)
         this.stack.gullies(grid, (wx, wz) -> {
            float gx = (wx - ox) / APART, gz = (wz - oz) / APART;
            int px = (int)Math.floor(gx), pz = (int)Math.floor(gz);
            if (px < 0 || pz < 0 || px > pn - 2 || pz > pn - 2) {
               return this.dryHeight(wx, wz);
            }
            float fx = gx - px, fz = gz - pz;
            int at = pz * pn + px;
            return (points[at].height * (1.0F - fx) + points[at + 1].height * fx) * (1.0F - fz) + (points[at + pn].height * (1.0F - fx) + points[at + pn + 1].height * fx) * fz;
         });
         this.aboveSea(cells, was);
         float[] out = new float[side * side];
         for (int q = 0; q < out.length; q++) {
            int x = q % side * SUNK + ROUND, z = q / side * SUNK + ROUND;
            float sum = 0.0F, weight = 0.0F;
            for (int dz = -r; dz <= r; dz++) {
               for (int dx = -r; dx <= r; dx++) {
                  float k = (float)Math.exp(-(dx * dx + dz * dz) / (2.0F * 7.0F * 7.0F));
                  int i = (z + dz) * n + x + dx;
                  sum += k * (cells[i].height - was[i]);
                  weight += k;
               }
            }
            out[q] = sum / weight;
         }
         SUNK_TILES.incrementAndGet();
         SUNK_TIME.addAndGet(System.nanoTime() - t);
         return out;
      } finally {
         BUILDING.set(outer);
      }
   }

   /** How much of the land's own sinking is kept off a place so near water (off: waters), 1 to 0. */
   private static float byWater(float[] off, int x, int z) {
      float t = Math.max(0.0F, Math.min(1.0F, (off(off, x, z) - BY_WATER) / (OPEN - BY_WATER)));
      return 1.0F - t * t * (3.0F - 2.0F * t);
   }

   /** How far off the nearest water is (blocks), from the points it was asked at. */
   private static float off(float[] off, int x, int z) {
      int side = TOTAL / WATERS + 1, cx = Math.min(side - 2, x / WATERS), cz = Math.min(side - 2, z / WATERS);
      float tx = x / (float)WATERS - cx, tz = z / (float)WATERS - cz;
      float a0 = off[cz * side + cx] * (1.0F - tx) + off[cz * side + cx + 1] * tx;
      float a1 = off[(cz + 1) * side + cx] * (1.0F - tx) + off[(cz + 1) * side + cx + 1] * tx;
      return a0 * (1.0F - tz) + a1 * tz;
   }

   /**
    * Round water the land is lowered first to where erosion leaves it, and the rivers are carved into that: what the filters
    * sink it by is taken back there afterwards (besideRivers). Held at its raw height it stood as a bench on both sides of
    * every river, up to twenty blocks over the country behind it.
    */
   private void lower(Cell[] cells, float[] off, int x0, int z0) {
      if (off == null || this.plots || this.real == null || this.climateUnknown()) {
         return;
      }
      float shore = this.context.levels.water + this.context.levels.unit;
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         float keep = byWater(off, i % TOTAL, i / TOTAL);
         if (keep <= 0.0F || !(c.uncarved > shore)) {
            continue;
         }
         int x = x0 + i % TOTAL, z = z0 + i / TOTAL;
         float to = Math.max(shore, c.uncarved + keep * this.sunk(x, z));
         if (c.riverMask >= 1.0F && c.height == c.uncarved && !(c.riverWaterLevel > 0.0F)) {
            c.height = c.uncarved = to;
         } else {
            this.carve(c, to, x, z);
         }
      }
   }

   private float source(float x, float z) {
      Cell cell = SAMPLE.get().reset();
      this.ground(cell, x, z);
      return cell.height;
   }

   private static final Cell CLEAN = new Cell();
   private static final ThreadLocal<Cell> REAL = ThreadLocal.withInitial(Cell::new);

   /** Gives a cell of the terrain's own land, rivers and all, the height it has where the range there has a real place's. */
   private void real(Cell cell, float x, float z) {
      if (this.real == null) {
         return;
      }
      Cell land = REAL.get().reset();
      land.copyFrom(cell);
      land.height = cell.uncarved;
      if (!this.placed(land, x, z)) {
         return;
      }
      this.carve(cell, land.height, x, z);
   }

   /** Carves the rivers into a cell's land again, from this height on. */
   private void carve(Cell cell, float from, float x, float z) {
      Cell land = REAL.get().reset();
      land.copyFrom(cell);
      land.height = from;
      // a river's valley is carved again, through this land; where this land is the higher it reaches further than it did
      // through the terrain's own, so whether there was a valley here before says nothing. From a clean slate: what the
      // first carving left (whose water it was) would be taken for another river's
      land.erosion = cell.uncarvedErosion;
      land.riverMask = 1.0F;
      land.riverWaterLevel = 0.0F;
      land.rock = false;
      land.gorge = 0.0F;
      land.riverZone = CLEAN.riverZone;
      if (land.terrain.isRiver() || land.terrain.isLake()) {
         land.terrain = TerrainType.FLATS;
      }
      this.context.heightmap.applyRivers(land, x, z, this.context.heightmap.continent().getRivermap(land));
      cell.height = land.height;
      cell.rock = land.rock;
      cell.gorge = land.gorge;
      cell.riverMask = land.riverMask;
      // and its water: left as the first carving had it, a lake stayed dry wherever the terrain's own land was the higher, and the
      // rivers through it stood at its level above their valley, up to 22 blocks
      float sea = this.context.levels.water;
      if (land.terrain.isRiver() || land.terrain.isLake()) {
         cell.terrain = land.terrain;
         cell.riverWaterLevel = land.riverWaterLevel;
         cell.riverZone = land.riverZone;
         cell.erosionMask = land.erosionMask;
         cell.moisture = Math.max(cell.moisture, land.moisture);
         cell.flowAngle = land.flowAngle;
         cell.hasFlow = land.hasFlow;
      } else if ((cell.terrain.isRiver() || cell.terrain.isLake()) && (land.height > sea || cell.riverWaterLevel > sea + 0.5F * this.context.levels.unit)) {
         // (dry ground that still went by the name of a lake was left out by the erosion, and stood up to eight blocks over
         // the rest in a straight wall)
         cell.terrain = land.terrain;
         cell.riverWaterLevel = 0.0F;
         cell.riverZone = land.riverZone;
         cell.erosionMask = false;
         cell.hasFlow = false;
         cell.flowAngle = 0;
      }
      // (what a later carving starts from: Glaciers.land)
      cell.uncarved = land.uncarved;
   }

   private static long key(int tx, int tz) {
      return (long)tx << 32 ^ (long)tz & 0xFFFFFFFFL;
   }

   /** Whether tiles were built before the climate was known: they go as soon as it is. */
   private volatile boolean early;

   /** The oldest kept tile goes (packed), unless it has been read since it last came up (then it goes to the back): twice round at most. */
   private void evict() {
      for (int looked = 0; this.tiles.size() > KEPT && looked < 2 * KEPT; looked++) {
         Long oldest = this.order.poll();
         if (oldest == null) {
            break;
         }
         if (this.used.remove(oldest) != null) {
            this.order.offer(oldest);
            continue;
         }
         this.keepPacked(oldest, this.tiles.remove(oldest));
         if (this.dropped.size() < 100_000) {
            this.dropped.add(oldest);
         }
      }
   }

   public Data tile(int tx, int tz) {
      if (this.early && !this.climateUnknown()) {
         this.early = false;
         this.tiles.clear();
         this.used.clear();
         this.cold.clear();
         this.coldOrder.clear();
         this.coldBytes.set(0L);
         this.order.clear();
      }
      long key = key(tx, tz);
      CompletableFuture<Data> made = this.tiles.get(key);
      if (made != null) {
         this.used.put(key, Boolean.TRUE);
      }
      if (made == null) {
         CompletableFuture<Data> mine = new CompletableFuture<>();
         made = this.tiles.putIfAbsent(key, mine);
         if (made == null) {
            try {
               boolean outer = !BUILDING.get();
               boolean unknown = this.climateUnknown();
               BUILDING.set(true);
               try {
                  // a tile dropped before comes back unpacked, as it was
                  Packed packed = unknown ? null : this.cold.remove(key);
                  Data data = null;
                  if (packed != null) {
                     this.coldBytes.addAndGet(-packed.bytes);
                     data = unpack(packed);
                  }
                  if (data != null) {
                     UNPACKED.increment();
                     mine.complete(data);
                     this.order.offer(key);
                     this.evict();
                     return data;
                  }
                  data = this.build(tx, tz);
                  if (unknown && !this.climateUnknown()) {
                     // it became known meanwhile
                     data = this.build(tx, tz);
                  } else if (unknown) {
                     this.early = true;
                  }
                  mine.complete(data);
               } finally {
                  if (outer) {
                     BUILDING.set(false);
                  }
               }
            } catch (Throwable t) {
               this.tiles.remove(key);
               mine.completeExceptionally(t);
               throw t;
            }

            BUILT.increment();
            if (this.dropped.remove(key)) {
               BUILT_AGAIN.increment();
            }
            this.order.offer(key);
            this.evict();

            return mine.join();
         }
      }

      return made.join();
   }

   /** Time spent in each stage of building tiles, when -Dftf.stackTiming=true (for tests): nanoseconds, and tiles built. */
   public static final AtomicLongArray TIMING = Boolean.getBoolean("ftf.stackTiming") ? new AtomicLongArray(8) : null;
   public static final String[] STAGES = {"raw land", "FTF filters", "stack", "gullies", "land add-ons", "themes kept", "copy out", "tiles"};

   private static long lap(int stage, long since) {
      if (TIMING == null) {
         return 0L;
      }

      long now = System.nanoTime();
      TIMING.addAndGet(stage, now - since);
      return now;
   }

   /** A tile's land after erosion, with its lakes and rivers but without any glacier: what a glacier's water is laid out on. */
   private float[] erodedTile(int tx, int tz, Glaciers.Glacier g) {
      boolean outer = BUILDING.get();
      BUILDING.set(true);
      try {
         Cell[] cells = this.erode(tx * SIZE - BORDER, tz * SIZE - BORDER, List.of(g), new Cell[1][]);
         float[] land = new float[SIZE * SIZE];
         for (int i = 0; i < land.length; i++) {
            land[i] = cells[(i / SIZE + BORDER) * TOTAL + i % SIZE + BORDER].height / this.context.levels.unit;
         }
         return land;
      } finally {
         BUILDING.set(outer);
      }
   }

   /**
    * The land with its lakes and rivers (but for those a glacier has taken the place of) after erosion and all that shapes
    * it, and nothing of the glaciers themselves yet. Into wet[0]: the columns whose water is other than the raw land's.
    */
   private Cell[] erode(int x0, int z0, List<Glaciers.Glacier> glaciers, Cell[][] wet) {
      long t = TIMING == null ? 0L : System.nanoTime();
      Cell[] cells = new Cell[TOTAL * TOTAL];
      int c0x = x0 >> 4;
      int c0z = z0 >> 4;
      int chunks = TOTAL / 16;
      for (int cz = 0; cz < chunks; cz++) {
         for (int cx = 0; cx < chunks; cx++) {
            Cell[] raw = this.context.rawChunkCache.getRawChunk(c0x + cx, c0z + cz);
            for (int z = 0; z < 16; z++) {
               int row = (cz * 16 + z) * TOTAL + cx * 16;
               for (int x = 0; x < 16; x++) {
                  Cell cell = new Cell();
                  cell.copyFrom(raw[z * 16 + x]);
                  this.real(cell, x0 + cx * 16 + x, z0 + cz * 16 + z);
                  cells[row + x] = cell;
               }
            }
         }
      }

      float[][] lies = new float[1][];
      float[] off = this.waters.waters(glaciers, cells, x0, z0, TOTAL, WATERS, null, -1, lies);
      float[] natural = new float[cells.length];
      for (int i = 0; i < cells.length; i++) {
         natural[i] = cells[i].uncarved;
      }
      this.lower(cells, off, x0, z0);
      t = lap(0, t);
      wet[0] = glaciers.isEmpty() ? null : this.glaciers.drain(glaciers, cells, x0, z0, TOTAL);
      float[] was = new float[cells.length];
      float[] deep = new float[cells.length];
      for (int i = 0; i < cells.length; i++) {
         was[i] = cells[i].height;
         if (wet(cells[i])) {
            deep[i] = cells[i].terrain.isRiver() ? Math.min(MOST_DEEP * this.context.levels.unit, cells[i].riverWaterLevel - was[i]) : cells[i].riverWaterLevel - was[i];
         }
      }
      Grid grid = new Grid(x0, z0, cells);
      for (Filter filter : this.before) {
         filter.apply(grid, x0, z0, 1);
      }

      for (Cell cell : cells) {
         cell.temperature = 0.5F + 0.5F * cell.temperature;
         cell.moisture = 0.5F + 0.5F * cell.moisture;
      }

      t = lap(1, t);
      // (one and the same for all tiles, or what it has been asked for is forgotten with every tile)
      TerrainStack.HeightSource source = this.climateUnknown() ? this::source : this.wetLand;
      this.stack.apply(grid, source);
      t = lap(2, t);
      this.stack.gullies(grid, source);
      for (int i = 0; this.themes != null && i < cells.length; i++) {
         float hold = cells[i].erosionMask ? 0.0F : this.themes.hold(cells[i]);
         cells[i].height = was[i] + (cells[i].height - was[i]) * (1.0F - hold);
      }
      this.besideRivers(cells, was, off);
      this.aboveSea(cells, was);
      float[] carved = was.clone();
      this.aboveRivers(cells, was, off, lies[0]);
      this.evenCoast(cells, carved);
      if (this.context.heightmap.extras().rivers) {
         this.landOnSides(cells);
         this.wearSides(cells, x0, z0, source);
      }
      this.keepBeds(cells, deep);
      float[] falls = null;
      if (this.context.heightmap.extras().rivers) {
         this.unevenBeds(cells, x0, z0);
         this.rockFeet(cells, x0, z0);
         falls = this.byFalls(cells);
         this.shapeBanks(cells, x0, z0, falls);
      }
      if (falls != null) {
         this.noRims(cells, falls);
      }
      // erosion takes the shore no lower than the water (the land was lowered round it first, some of it to below a lake): what
      // is given back is land that was there, never more
      for (int i = 0; i < cells.length; i++) {
         if (wet(cells[i])) {
            natural[i] = cells[i].height;
         }
      }
      this.holdBanks(cells, natural, true, falls);
      lap(3, t);
      return cells;
   }

   private static boolean holdsWater(Cell c) {
      return c.riverWaterLevel > 0.0F && (c.terrain.isRiver() || c.terrain.isLake());
   }

   private static boolean otherWater(Cell a, Cell b) {
      boolean wet = holdsWater(a);
      return wet != holdsWater(b) || wet && (a.riverWaterLevel != b.riverWaterLevel || a.terrain != b.terrain);
   }

   private Data build(int tx, int tz) {
      int x0 = tx * SIZE - BORDER;
      int z0 = tz * SIZE - BORDER;
      List<Glaciers.Glacier> glaciers = this.glaciersNear(x0, z0, TOTAL);
      Cell[][] changed = new Cell[1][];
      Cell[] cells = this.erode(x0, z0, glaciers, changed), wet = changed[0];
      long t = TIMING == null ? 0L : System.nanoTime();
      if (!glaciers.isEmpty()) {
         float[] was = new float[cells.length];
         for (int i = 0; i < cells.length; i++) {
            was[i] = cells[i].height;
         }
         wet = this.glaciers.land(glaciers, cells, x0, z0, TOTAL, wet);
         for (int i = 0; i < cells.length; i++) {
            Cell c = cells[i];
            if (c.ice < 0.0F || c.riverWaterLevel > 0.0F && c.height < c.riverWaterLevel && (c.terrain.isRiver() || c.terrain.isLake())) {
               was[i] = c.height;
            }
         }
         this.holdBanks(cells, was, false);
      }
      this.openStrips(cells);
      this.openTeeth(cells);
      this.noStrayWater(cells);
      this.noBumps(cells);
      this.joinCorners(cells);
      this.closeSides(cells);
      Grid grid = new Grid(x0, z0, cells);
      float[] before = null;
      for (int i = 0; this.themes != null && i < cells.length; i++) {
         if (this.themes.hold(cells[i]) > 0.0F) {
            before = before == null ? new float[cells.length] : before;
            before[i] = cells[i].height;
         }
      }
      for (LandAddon.World addon : this.stack.addons()) {
         addon.shape(grid);
      }
      t = lap(4, t);
      for (int i = 0; before != null && i < cells.length; i++) {
         if (before[i] != 0.0F) {
            // no add-on's land among a theme's
            cells[i].height = before[i];
            cells[i].addon = 0.0F;
            cells[i].addonWater = 0.0F;
         }
      }
      t = lap(5, t);
      Data data = new Data();
      if (!glaciers.isEmpty()) {
         this.glaciers.ice(glaciers, cells, x0, z0, TOTAL);
         this.glaciers.loosePatches(cells, TOTAL, BORDER - 2);
         data.ice = new float[SIZE * SIZE];
         data.wet = wet == null ? null : new Cell[SIZE * SIZE];
      }
      for (int z = 0; z < SIZE; z++) {
         for (int x = 0; x < SIZE; x++) {
            Cell cell = cells[(z + BORDER) * TOTAL + x + BORDER];
            int i = z * SIZE + x;
            data.height[i] = cell.height;
            data.heightErosion[i] = cell.heightErosion;
            data.sediment[i] = cell.sediment;
            data.weirdness[i] = cell.weirdness;
            data.addon[i] = cell.addon;
            data.addonWater[i] = cell.addonWater;
            if (cell.fall > 0.0F) {
               if (data.fall == null) {
                  data.fall = new float[SIZE * SIZE];
               }
               data.fall[i] = cell.fall;
            }
            if (cell.rock && cell.fall > 0.0F && cell.gorge < 0.0F) {
               data.rock = data.rock == null ? new boolean[SIZE * SIZE] : data.rock;
               data.rock[i] = true;
            }
            if (data.ice != null) {
               data.ice[i] = cell.ice;
            }
            // the water of this land, not that of the terrain's own: without a glacier near none of it was handed on, and lakes
            // were dry and rivers stood above their valleys wherever a real place's land is another
            Cell own = this.context.rawChunkCache.getRawChunk(tx * (SIZE / 16) + (x >> 4), tz * (SIZE / 16) + (z >> 4))[(z & 15) * 16 + (x & 15)];
            if (cell != null && otherWater(cell, own)) {
               if (data.wet == null) {
                  data.wet = new Cell[SIZE * SIZE];
               }
               data.wet[i] = cell;
               if (holdsWater(cell) && !holdsWater(own)) {
                  data.sediment[i] = -0.5F;
                  data.weirdness[i] = 0.0F;
               }
            }
            if (wet != null && wet[(z + BORDER) * TOTAL + x + BORDER] != null) {
               Cell water = wet[(z + BORDER) * TOTAL + x + BORDER];
               data.wet[i] = water;
               if (water != null && cell.ice < 0.0F) {
                  // as Heightmap.applyClimate leaves river beds
                  data.sediment[i] = -0.5F;
                  data.weirdness[i] = 0.0F;
               }
            }
         }
      }

      lap(6, t);
      if (TIMING != null) {
         TIMING.incrementAndGet(7);
      }

      return data;
   }

   /**
    * What was land before erosion and the filters is still land after them. A filter that smooths or sinks a sea cliff
    * could take it far below the sea, while the strip along the shore, which no filter may touch, stayed: the sea came
    * in behind it and left it standing as a thin ring round the coast. The lower limit rises gently with the land that
    * was there, so where it holds there is a sloping shore at the cliff's foot, not a flat one.
    */
   private void aboveSea(Cell[] cells, float[] was) {
      float unit = this.context.levels.unit;
      float shore = this.context.levels.water + 1.0F * unit;
      for (int i = 0; i < cells.length; i++) {
         if (was[i] > shore) {
            float least = shore + 0.14F * (was[i] - shore);
            if (cells[i].height < least) {
               cells[i].height = least;
            }
         }
      }
   }

   /** How far from the sea (blocks) the strip reaches that no filter may touch, at most, and how far inland from a place in it the land is looked at. */
   private static final int STRAND = 9, INLAND = 7;

   /**
    * The strip of land along the sea, which the filters leave alone, sinks with the land right behind it: that had come down by some eight blocks,
    * and the strip stood before it as a wall of bare rock, five blocks wide, all along the shore.
    */
   private void evenCoast(Cell[] cells, float[] was) {
      float unit = this.context.levels.unit, shore = this.context.levels.water + unit;
      int n = TOTAL;
      float[] sea = new float[n * n];
      boolean any = false;
      for (int i = 0; i < sea.length; i++) {
         boolean is = was[i] < this.context.levels.water && !wet(cells[i]);
         sea[i] = is ? 0.0F : STRAND;
         any |= is;
      }
      if (!any) {
         return;
      }
      for (int pass = 0; pass < 2; pass++) {
         int step = pass == 0 ? 1 : -1, from = pass == 0 ? 0 : n - 1;
         for (int z = from; z >= 0 && z < n; z += step) {
            for (int x = from; x >= 0 && x < n; x += step) {
               int i = z * n + x;
               boolean side = x - step >= 0 && x - step < n, up = z - step >= 0 && z - step < n, far = x + step >= 0 && x + step < n;
               float least = Math.min(side ? sea[i - step] : STRAND, up ? sea[i - step * n] : STRAND) + 1.0F;
               least = Math.min(least, Math.min(side && up ? sea[i - step * n - step] : STRAND, far && up ? sea[i - step * n + step] : STRAND) + 1.4142F);
               sea[i] = Math.min(sea[i], least);
            }
         }
      }
      float[] level = new float[cells.length], way = toWater(cells, level), to = new float[n * n];
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            Cell c = cells[i];
            to[i] = c.height;
            if (sea[i] <= 0.0F || sea[i] >= STRAND || wet(c) || c.ice != 0.0F || c.height <= shore) {
               continue;
            }
            float sum = 0.0F, all = 0.0F;
            for (int dz = Math.max(-INLAND, -z); dz <= Math.min(INLAND, n - 1 - z); dz++) {
               for (int dx = Math.max(-INLAND, -x); dx <= Math.min(INLAND, n - 1 - x); dx++) {
                  int o = i + dz * n + dx, d = dx * dx + dz * dz;
                  if (sea[o] > 4.0F && d <= INLAND * INLAND && !wet(cells[o])) {
                     float w = (sea[o] - 4.0F) * (sea[o] - 4.0F) * (float)Math.exp(-d / 36.0F);
                     sum += w * (cells[o].height - was[o]);
                     all += w;
                  }
               }
            }
            if (all <= 0.5F) {
               // (a narrow spit has no land behind it)
               continue;
            }
            float sunk = was[i] + Math.min(0.0F, sum / all), least = Math.min(c.height, shore + 0.14F * Math.max(0.0F, was[i] - shore));
            float much = ease((way[i] - 2.0F) / 6.0F);
            to[i] = c.height + Math.min(0.0F, Math.max(least, sunk) - c.height) * much;
         }
      }
      for (int i = 0; i < to.length; i++) {
         cells[i].height = to[i];
      }
   }

   /** Up to this river mask (0 in the bed, 1 outside the valley) a valley is kept whole, and from the second on not at all. */
   private static final float VALLEY = 0.06F, VALLEY_ENDS = 0.5F;

   /** How much lower than the water beside it the ground may be, for every block away from it. */
   private static final float FALL = 0.35F;

   /** How far round a river and lake (blocks) the land keeps its height, where the filters have all of it, and the points asked (blocks). */
   private static final float BY_WATER = 40.0F, OPEN = 230.0F;
   private static final int WATERS = 8;

   /**
    * The filters sink high country by some 14 blocks on the whole, in places by 40, but not a river's valley: it stayed
    * behind as a wall with the river on top. Near water the land keeps the height the river was laid in and
    * only the shapes are taken over; the sinking comes in over some hundred blocks from it.
    */
   private void besideRivers(Cell[] cells, float[] was, float[] off) {
      if (off == null) {
         return;
      }
      int n = TOTAL, r = BORDER - 1;
      float[] sum = new float[n * n], weight = new float[n * n];
      float[] kernel = new float[r + 1];
      for (int i = 0; i <= r; i++) {
         kernel[i] = (float)Math.exp(-i * i / (2.0F * 7.0F * 7.0F));
      }
      float[] low = new float[n * n], much = new float[n * n];
      for (int i = 0; i < n * n; i++) {
         much[i] = Math.max(0.0F, Math.min(1.0F, cells[i].riverMask)) + 1.0E-4F;
         low[i] = (cells[i].height - was[i]) * much[i];
      }
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float a = 0.0F, b = 0.0F;
            for (int d = -r; d <= r; d++) {
               int q = z * n + Math.max(0, Math.min(n - 1, x + d));
               a += low[q] * kernel[Math.abs(d)];
               b += much[q] * kernel[Math.abs(d)];
            }
            sum[z * n + x] = a;
            weight[z * n + x] = b;
         }
      }
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float keep = byWater(off, x, z);
            if (keep <= 0.0F) {
               continue;
            }
            float a = 0.0F, b = 0.0F;
            for (int d = -r; d <= r; d++) {
               int q = Math.max(0, Math.min(n - 1, z + d)) * n + x;
               a += sum[q] * kernel[Math.abs(d)];
               b += weight[q] * kernel[Math.abs(d)];
            }
            Cell c = cells[z * n + x];
            float out = Math.max(0.0F, Math.min(1.0F, (c.riverMask - 0.05F) / 0.8F));
            // (what the filters heap up goes from the valley too: left there and taken back behind it, it stood as a rim along
            // both sides of every river in dune country, some twelve blocks high)
            float share = out * out * (3.0F - 2.0F * out);
            if (a < 0.0F) {
               // (in a valley they spared nothing need come back; where they took as much as all round it does, whatever the valley's mark says: by the
               // mark alone the land broke off along the line where it ends)
               share = Math.max(share, Math.max(0.0F, Math.min(1.0F, (c.height - was[z * n + x]) / (a / b))));
            }
            c.height -= keep * (a > 0.0F ? 1.0F : share) * a / b;
         }
      }
   }

   /**
    * Erosion and the filters leave the water alone and take some four blocks off the land round it: rivers then stood
    * above their own banks. The banks get back what they lost, up to the height they had, as far as the water needs it
    * and less with every block away from it.
    */
   /** From so many blocks off the water on a valley is worn as all other land is. */
   private static final float WORN = 14.0F;

   /** How far off the nearest water of a river or lake is (blocks), as far as WORN. */
   private static float[] toWater(Cell[] cells, float[] level) {
      float[] way = new float[cells.length];
      for (int i = 0; i < way.length; i++) {
         way[i] = wet(cells[i]) ? 0.0F : WORN;
         level[i] = way[i] == 0.0F ? cells[i].riverWaterLevel : 0.0F;
      }
      for (int pass = 0; pass < 2; pass++) {
         int step = pass == 0 ? 1 : -1, from = pass == 0 ? 0 : TOTAL - 1;
         for (int z = from; z >= 0 && z < TOTAL; z += step) {
            for (int x = from; x >= 0 && x < TOTAL; x += step) {
               int i = z * TOTAL + x;
               boolean side = x - step >= 0 && x - step < TOTAL, up = z - step >= 0 && z - step < TOTAL, far = x + step >= 0 && x + step < TOTAL;
               for (int k = 0; k < 4; k++) {
                  if (k == 0 ? side : k == 1 ? up : k == 2 ? side && up : far && up) {
                     int o = k == 0 ? i - step : i - step * TOTAL + (k == 1 ? 0 : k == 2 ? -step : step);
                     float w = way[o] + (k < 2 ? 1.0F : 1.4142F);
                     if (w < way[i]) {
                        way[i] = w;
                        level[i] = level[o];
                     }
                  }
               }
            }
         }
      }
      return way;
   }

   private void aboveRivers(Cell[] cells, float[] was, float[] off, float[] lies) {
      float unit = this.context.levels.unit;
      float sea = this.context.levels.water + 0.5F * unit;
      // a river's valley keeps the shape it was carved in: from the water's edge up its banks and over its floor, and
      // further up its sides less and less. (Held up at the water's edge alone, the bank was a flat ledge one block
      // high with lower ground behind it.)
      // (the valley's sides are worn by the erosion and the filters of the climate it lies in, like all the
      // land round it, from a few blocks off the water on. They had noise of their own there instead.)
      float[] level = new float[cells.length], way = toWater(cells, level);
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         if (way[i] > 0.0F && c.height != was[i] && was[i] > sea) {
            // what wears the bank down wears it right to the water, or it stood as a lip before what was dug behind it; but no
            // deeper than a floor that rises gently from the river on. What is heaped up comes in slowly.
            if (c.height > was[i]) {
               float t = Math.max(0.0F, (way[i] - 1.0F) / (WORN - 1.0F)), up = (c.height - was[i]) * t * t * (3.0F - 2.0F * t);
               if (this.context.heightmap.extras().rivers && (way[i] < WORN || lies != null)) {
                  // and is never much so near a river: heaped up by thirty blocks, the land stood along it as a wall
                  float d = way[i] < WORN ? way[i] : Math.max(WORN, off(off, i % TOTAL, i / TOTAL)), most = (0.5F + 0.2F * d) * unit;
                  float free = ease((d - 50.0F) / 70.0F);
                  up = up * free + most * (1.0F - (float)Math.exp(-up / most)) * (1.0F - free);
               }
               c.height = was[i] + up;
            } else if (way[i] < WORN || lies != null) {
               boolean by = way[i] < WORN;
               float d = by ? way[i] : Math.max(WORN, off(off, i % TOTAL, i / TOTAL)), water = lies == null ? level[i] : off(lies, i % TOTAL, i / TOTAL);
               if (d < 150.0F) {
                  float least = water + (0.5F + 0.1F * Math.min(d, 60.0F) - 0.3F * Math.max(0.0F, d - 60.0F)) * unit;
                  // (the nearer it comes to that the less: stopped short there, every bank was as high as the next)
                  float room = was[i] - least;
                  c.height = room <= 0.0F ? was[i] : was[i] - room * (1.0F - (float)Math.exp(-(was[i] - c.height) / room));
               }
            }
         }
      }
      this.keepSides(cells, was);
      // (where a lower river's valley, or that of a glacier's meltwater, has shaved the bank off a higher one, less is carved)
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         if (!(c.riverWaterLevel > 0.0F && Math.min(was[i], c.height) < c.riverWaterLevel && (c.terrain.isRiver() || c.terrain.isLake()))) {
            was[i] = Math.max(was[i], Math.min(c.uncarved, was[i] + 3.0F * unit));
         }
      }
      this.holdBanks(cells, was, true);
   }

   /** Over how many blocks to each side the land is evened out to find its smaller shapes, and how far (blocks) these may raise or lower a valley's side. */
   private static final int SHAPES = 8;
   private static final float RELIEF = 7.0F;

   /**
    * The sides of a gorge below a waterfall are cut through the land, and keep its shapes: the ridges, hollows and ledges the land had there come down them,
    * from a few blocks off the water on and the more the deeper the river has cut in. They were as even as a ramp, in any country.
    */
   private void landOnSides(Cell[] cells) {
      float unit = this.context.levels.unit;
      int n = TOTAL;
      boolean any = false;
      for (int i = 0; i < cells.length && !any; i++) {
         any = cells[i].gorge > 0.0F && !wet(cells[i]);
      }
      if (!any) {
         return;
      }
      float[] across = new float[n * n], even = new float[n * n];
      for (int pass = 0; pass < 2; pass++) {
         for (int z = 0; z < n; z++) {
            for (int x = 0; x < n; x++) {
               float sum = 0.0F, all = 0.0F;
               for (int d = -SHAPES; d <= SHAPES; d++) {
                  int q = pass == 0 ? x + d : z + d;
                  if (q >= 0 && q < n) {
                     float w = SHAPES + 1 - Math.abs(d);
                     sum += w * (pass == 0 ? cells[z * n + q].uncarved : across[q * n + x]);
                     all += w;
                  }
               }
               (pass == 0 ? across : even)[z * n + x] = sum / all;
            }
         }
      }
      float[] level = new float[cells.length], way = toWater(cells, level);
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         float cut = (c.uncarved - c.height) / unit;
         if (wet(c) || c.gorge <= 0.0F || cut <= 4.0F || c.ice != 0.0F) {
            continue;
         }
         float much = ease((way[i] - 3.0F) / (WORN - 3.0F)) * ease((cut - 4.0F) / 10.0F) * ease(c.gorge);
         float shape = (c.uncarved - even[i]) / unit;
         // (the taller the gentler taken over, and never down to the water)
         float moved = RELIEF * (float)Math.tanh(shape / RELIEF) * much;
         float least = level[i] > 0.0F ? level[i] + (0.6F + 0.15F * way[i]) * unit : 0.0F;
         c.height = Math.max(Math.min(c.height, Math.max(least, 0.0F)), c.height + moved * unit);
      }
   }

   /**
    * The sides of a valley cut below a waterfall are worn as the land round them is: every filter of their climate is run once more, on the land
    * as it lies with the valley in it. The first time they went over a riverbed's surroundings, which they spare, and the sides stayed as even as
    * the carving had left them. Only the shapes are taken over, not what the filters raise or sink the land by on the whole.
    */
   private void wearSides(Cell[] cells, int x0, int z0, TerrainStack.HeightSource source) {
      float unit = this.context.levels.unit;
      float[] much = new float[cells.length], level = new float[cells.length], way = null;
      boolean any = false;
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         if (c.gorge > 0.0F && c.ice == 0.0F && !wet(c)) {
            if (way == null) {
               way = toWater(cells, level);
            }
            much[i] = ease(1.6F * c.gorge) * ease((way[i] - 1.5F) / 7.0F);
            any |= much[i] > 0.02F;
         }
      }
      if (!any) {
         return;
      }
      fadeIn(cells, much, way);
      Cell[] again = new Cell[cells.length];
      for (int i = 0; i < cells.length; i++) {
         Cell c = again[i] = new Cell();
         c.copyFrom(cells[i]);
         c.riverMask = 1.0F;
         c.erosionMask = false;
      }
      Grid grid = new Grid(x0, z0, again);
      this.stack.apply(grid, source);
      // what they did on the whole, over a wide stretch, is left out
      float[] did = new float[cells.length];
      for (int i = 0; i < cells.length; i++) {
         did[i] = again[i].height - cells[i].height;
      }
      float[] whole = evened(evened(did, WIDE, 1), WIDE, TOTAL);
      for (int i = 0; i < cells.length; i++) {
         if (much[i] <= 0.0F) {
            continue;
         }
         Cell c = cells[i];
         // (a hollow or a ridge of a few blocks as it is, hardly more however much they did: beside a valley floor, which they leave alone, what they
         // did on the whole says little, and they dug pits of ten blocks with walls between them)
         float shape = (did[i] - whole[i]) / unit, high = Math.abs(shape);
         if (high > WEARS) {
            shape = Math.copySign(WEARS + WEARS_MORE * (float)Math.tanh((high - WEARS) / WEARS_MORE), shape);
         }
         float to = c.height + shape * unit * much[i];
         float least = level[i] > 0.0F ? Math.min(c.height, level[i] + (0.5F + 0.12F * way[i]) * unit) : 0.0F;
         c.height = Math.max(least, Math.min(Math.max(c.height, c.uncarved), to));
         c.heightErosion += (again[i].heightErosion - c.heightErosion) * much[i];
         c.sediment += (again[i].sediment - c.sediment) * much[i];
      }
   }

   /** How much (blocks) the filters shape a valley's sides by as they would, and how much more at most. */
   private static final float WEARS = 3.0F, WEARS_MORE = 2.0F;
   /** Over how many blocks from the land that is not worn again the wearing comes in. */
   private static final float WEARS_IN = 8.0F;

   /** Where a valley ends all at once the wearing of its sides comes in little by little: it began there as an upright wall. (By the water it comes in by itself.) */
   private static void fadeIn(Cell[] cells, float[] much, float[] way) {
      float[] far = new float[much.length];
      for (int i = 0; i < far.length; i++) {
         far[i] = much[i] <= 0.0F && !wet(cells[i]) && cells[i].ice == 0.0F && (way[i] <= 0.0F || way[i] > 3.0F) ? 0.0F : 99.0F;
      }
      for (int turn = 0; turn < 2; turn++) {
         for (int k = 0; k < far.length; k++) {
            int i = turn == 0 ? k : far.length - 1 - k, d = turn == 0 ? -1 : 1, x = i % TOTAL + d, z = i / TOTAL + d;
            boolean in = x >= 0 && x < TOTAL, down = z >= 0 && z < TOTAL;
            float least = far[i];
            least = in ? Math.min(least, far[i + d] + 1.0F) : least;
            least = down ? Math.min(least, far[i + d * TOTAL] + 1.0F) : least;
            least = in && down ? Math.min(least, far[i + d * TOTAL + d] + 1.4F) : least;
            least = down && x - 2 * d >= 0 && x - 2 * d < TOTAL ? Math.min(least, far[i + d * TOTAL - d] + 1.4F) : least;
            far[i] = least;
         }
      }
      for (int i = 0; i < far.length; i++) {
         much[i] = Math.min(much[i], ease(far[i] / WEARS_IN));
      }
   }

   /** Over how many blocks to each side what the filters do to a valley's side on the whole is measured. */
   private static final int WIDE = 14;

   /** The middle of what lies within so many places to both sides, along (step 1) or down (step TOTAL). */
   private static float[] evened(float[] of, int reach, int step) {
      float[] made = new float[of.length];
      for (int line = 0; line < TOTAL; line++) {
         int start = step == 1 ? line * TOTAL : line;
         float sum = 0.0F;
         int count = 0;
         for (int k = 0; k < reach; k++) {
            sum += of[start + k * step];
            count++;
         }
         for (int k = 0; k < TOTAL; k++) {
            if (k + reach < TOTAL) {
               sum += of[start + (k + reach) * step];
               count++;
            }
            if (k - reach - 1 >= 0) {
               sum -= of[start + (k - reach - 1) * step];
               count--;
            }
            made[start + k * step] = sum / count;
         }
      }
      return made;
   }

   /**
    * A lake is dug in round bowls, one beside the other, and a wide river as an even trough: their beds went down in rings, each as round as the last.
    * The bowls run into each other, and the bed is uneven as a bed is; the shallows and the water's edge stay as they are.
    */
   private void unevenBeds(Cell[] cells, int x0, int z0) {
      float unit = this.context.levels.unit;
      int n = TOTAL, round = 3;
      float[] made = new float[cells.length];
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            Cell c = cells[i];
            made[i] = c.height;
            if (!wet(c) || c.ice != 0.0F) {
               continue;
            }
            float deep = (c.riverWaterLevel - c.height) / unit, much = ease((deep - 1.4F) / 2.6F);
            if (much <= 0.0F) {
               continue;
            }
            // (looked at a few blocks to one side, here this way and there that: bumps alone left the rings round)
            int aside = Math.round(13.0F * (noise(x0 + x, z0 + z, 10.0F, 5147) - 0.5F)), on = Math.round(13.0F * (noise(x0 + x, z0 + z, 10.0F, 5153) - 0.5F)), at = i;
            if (x + aside >= 0 && x + aside < n && z + on >= 0 && z + on < n && wet(cells[i + on * n + aside]) && Math.abs(cells[i + on * n + aside].riverWaterLevel - c.riverWaterLevel) < unit) {
               at = i + on * n + aside;
            }
            int ax = at % n, az = at / n;
            float sum = 0.0F;
            int count = 0;
            for (int dz = Math.max(-round, -az); dz <= Math.min(round, n - 1 - az); dz++) {
               for (int dx = Math.max(-round, -ax); dx <= Math.min(round, n - 1 - ax); dx++) {
                  Cell o = cells[at + dz * n + dx];
                  if (dx * dx + dz * dz <= round * round + 1 && wet(o) && Math.abs(o.riverWaterLevel - c.riverWaterLevel) < unit) {
                     sum += o.height;
                     count++;
                  }
               }
            }
            float rough = 3.4F * (noise(x0 + x, z0 + z, 13.0F, 5171) - 0.5F) + 2.2F * (noise(x0 + x, z0 + z, 5.5F, 5179) - 0.5F) + 0.9F * (noise(x0 + x, z0 + z, 2.6F, 5189) - 0.5F);
            float to = c.height + (0.8F * (sum / Math.max(1, count) - c.height) + rough * unit) * much;
            // (a block of water and more over it, and hardly deeper than it was)
            made[i] = Math.max(c.height - 1.2F * unit, Math.min(c.riverWaterLevel - 1.2F * unit, to));
         }
      }
      for (int i = 0; i < made.length; i++) {
         cells[i].height = made[i];
      }
   }

   /** How far out (blocks) the foot of a rock in the water reaches. */
   private static final int FOOT = 5;

   /**
    * The rock that divides a fall and the stones in the water go down to the bed in a short slope, here steeper and there gentler: where a lake had been dug
    * beside them they stood in it as a wall.
    */
   private void rockFeet(Cell[] cells, int x0, int z0) {
      float unit = this.context.levels.unit;
      int n = TOTAL;
      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            Cell rock = cells[i];
            if (!rock.rock || rock.gorge >= 0.0F || wet(rock)) {
               continue;
            }
            for (int dz = Math.max(-FOOT, -z); dz <= Math.min(FOOT, n - 1 - z); dz++) {
               for (int dx = Math.max(-FOOT, -x); dx <= Math.min(FOOT, n - 1 - x); dx++) {
                  Cell c = cells[i + dz * n + dx];
                  float far = (float)Math.sqrt(dx * dx + dz * dz);
                  if (far > FOOT || !wet(c) || c.ice != 0.0F) {
                     continue;
                  }
                  float steep = 1.0F + 0.9F * noise(x0 + x + dx, z0 + z + dz, 6.0F, 5197), ragged = 0.9F * (noise(x0 + x + dx, z0 + z + dz, 2.8F, 5209) - 0.5F);
                  float foot = c.riverWaterLevel - (Math.max(1.2F, 0.3F + steep * far + ragged) + 0.5F * Math.max(0.0F, far - 3.0F)) * unit;
                  if (c.height < foot) {
                     c.height = foot;
                  }
               }
            }
         }
      }
   }

   /** No river is deeper than this (blocks): the widest; most are three or four, and pools under falls five. */
   private static final float MOST_DEEP = 7.0F;

   /** Rivers and lakes are as deep as they were laid out: what the filters took off the land round them they took off their beds too. */
   private void keepBeds(Cell[] cells, float[] deep) {
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         if (deep[i] > 0.0F && c.riverWaterLevel > 0.0F) {
            float bed = c.riverWaterLevel - deep[i];
            c.height = c.terrain.isRiver() ? bed : Math.max(c.height, bed);
         }
      }
   }

   /** How far from a river its banks are shaped (blocks), and over how many they are smoothed: both together less than a tile sees past its edge. */
   private static final float BANKS = 11.0F;
   private static final int EVEN = 4;

   /**
    * Banks lie level with the water or up to three blocks over it, seldom four and never more, changing along the river and from side to side,
    * and go over into the land behind them in one slope. (Worn down to one even floor, they were a shelf of the same width along
    * every river, with a step behind it.) Nothing is made higher than the land was before the river was carved.
    */
   private void shapeBanks(Cell[] cells, int x0, int z0, float[] falls) {
      float unit = this.context.levels.unit;
      float[] level = new float[cells.length], way = toWater(cells, level);
      float[] even = null;
      for (int i = 0; i < cells.length; i++) {
         if (way[i] > 0.0F && way[i] < BANKS) {
            even = smoothed(cells);
            break;
         }
      }
      for (int i = 0; even != null && i < cells.length; i++) {
         Cell c = cells[i];
         if (!(way[i] > 0.0F && way[i] < BANKS) || c.uncarved <= level[i] || c.rock) {
            continue;
         }
         int x = x0 + i % TOTAL, z = z0 + i / TOTAL;
         float out = clamp01((BANKS - way[i]) / 4.0F);
         float most = Math.max(c.uncarved, c.height), land = Math.min(most, c.height + (even[i] - c.height) * out);
         float stands = 0.65F * noise(x, z, 19.0F, 5101) + 0.35F * noise(x, z, 7.0F, 5107);
         float bank = 0.1F + 2.1F * clamp01((stands - 0.36F) / 0.42F) + ease((stands - 0.8F) / 0.1F);
         float wide = 2.5F + 7.0F * noise(x, z, 26.0F, 5113);
         // and never over the land behind it: a bank that did stood along the river as a wall
         float brink = (float)Math.floor(level[i] / unit + 0.001F);
         float water = Math.min((brink + bank) * unit, Math.max((brink + 0.1F) * unit, even[i] + 0.8F * unit));
         float rise = ease((way[i] - 1.0F) / wide);
         // (the cliff beside a waterfall is no bank of the pool below it: pits were dug into it behind the lip, and what stood between
         // them and the water was a blade of rock along the fall)
         float over = (c.height - level[i]) / unit, cliff = falls == null ? 0.0F : falls[i] * clamp01((over - 3.0F) / 4.0F);
         // (and so is all that rises over three blocks for each one out: no river's valley does, the walls of tall falls do)
         cliff = Math.max(cliff, clamp01((over / Math.max(1.0F, way[i]) - 3.0F) / 2.0F) * clamp01((over - 12.0F) / 8.0F));
         c.height += (Math.min(most, water + (land - water) * rise) - c.height) * (1.0F - cliff);
      }
   }

   /** How far from a waterfall (blocks) its surroundings are cleared of rims, and within how many wholly; how wide (blocks to each side) what stays has to be. */
   private static final float BY_FALL = BORDER - 1.0F, RIGHT_BY = 8.0F;
   private static final int BROAD = 4;

   /** How near each place is to a waterfall, 1 to 0 (Cell.fall too), or null where there is none. */
   private float[] byFalls(Cell[] cells) {
      float least = 2.5F * this.context.levels.unit;
      float[] far = new float[cells.length];
      Arrays.fill(far, 99.0F);
      boolean any = false;
      for (int i = 0; i < cells.length; i++) {
         if (!wet(cells[i]) || cells[i].ice != 0.0F) {
            continue;
         }
         for (int k = 0; k < 2; k++) {
            int o = k == 0 ? i + 1 : i + TOTAL;
            if ((k == 0 ? i % TOTAL < TOTAL - 1 : o < cells.length) && wet(cells[o]) && cells[o].ice == 0.0F && Math.abs(cells[i].riverWaterLevel - cells[o].riverWaterLevel) >= least) {
               far[i] = far[o] = 0.0F;
               any = true;
            }
         }
      }
      if (!any) {
         return null;
      }
      for (int pass = 0; pass < 2; pass++) {
         int step = pass == 0 ? 1 : -1, from = pass == 0 ? 0 : TOTAL - 1;
         for (int z = from; z >= 0 && z < TOTAL; z += step) {
            for (int x = from; x >= 0 && x < TOTAL; x += step) {
               int i = z * TOTAL + x;
               boolean side = x - step >= 0 && x - step < TOTAL, up = z - step >= 0 && z - step < TOTAL, on = x + step >= 0 && x + step < TOTAL;
               far[i] = Math.min(far[i], side ? far[i - step] + 1.0F : 99.0F);
               far[i] = Math.min(far[i], up ? far[i - step * TOTAL] + 1.0F : 99.0F);
               far[i] = Math.min(far[i], side && up ? far[i - step * TOTAL - step] + 1.4142F : 99.0F);
               far[i] = Math.min(far[i], on && up ? far[i - step * TOTAL + step] + 1.4142F : 99.0F);
            }
         }
      }
      for (int i = 0; i < far.length; i++) {
         far[i] = far[i] >= BY_FALL ? 0.0F : 1.0F - ease((far[i] - RIGHT_BY) / (BY_FALL - RIGHT_BY));
         cells[i].fall = far[i];
      }
      return far;
   }

   /**
    * No rim is left standing round a waterfall: the land behind a fall's sides had been carved away, and what stayed at its edge looked built
    * up. What is narrower than a disc of BROAD blocks goes, down to what is round it; a cliff at the edge of broad land stays. The river
    * above the fall counts as land.
    */
   private void noRims(Cell[] cells, float[] falls) {
      float[] top = new float[cells.length];
      for (int i = 0; i < cells.length; i++) {
         top[i] = wet(cells[i]) ? cells[i].riverWaterLevel : cells[i].height;
      }
      float[] broad = round(round(top, falls, BROAD, false), falls, BROAD, true);
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         // (the rocks and stones in the water itself stay; a bowl's walls go by the same rule as the land they run into)
         if (falls[i] > 0.0F && !wet(c) && !(c.rock && c.gorge < 0.0F) && c.ice == 0.0F && broad[i] < c.height) {
            c.height += (broad[i] - c.height) * falls[i];
         }
      }
   }

   /** The highest or lowest of what lies within so many blocks, at every place near a fall or near one that is. */
   private static float[] round(float[] of, float[] falls, int reach, boolean highest) {
      int n = TOTAL;
      boolean[] by = new boolean[of.length];
      for (int i = 0; i < of.length; i++) {
         if (falls[i] > 0.0F) {
            int x = i % n, z = i / n;
            for (int oz = Math.max(0, z - reach); oz <= Math.min(n - 1, z + reach); oz++) {
               Arrays.fill(by, oz * n + Math.max(0, x - reach), oz * n + Math.min(n - 1, x + reach) + 1, true);
            }
         }
      }
      float[] found = of.clone();
      for (int i = 0; i < of.length; i++) {
         if (!by[i]) {
            continue;
         }
         int x = i % n, z = i / n;
         for (int dz = Math.max(-reach, -z); dz <= Math.min(reach, n - 1 - z); dz++) {
            for (int dx = Math.max(-reach, -x); dx <= Math.min(reach, n - 1 - x); dx++) {
               if (dx * dx + dz * dz <= reach * reach + 1) {
                  float o = of[i + dz * n + dx];
                  found[i] = highest ? Math.max(found[i], o) : Math.min(found[i], o);
               }
            }
         }
      }
      return found;
   }

   /** The dry land's heights, each the middle of those round it. */
   private static float[] smoothed(Cell[] cells) {
      float[] across = new float[cells.length], weight = new float[cells.length], made = new float[cells.length];
      for (int pass = 0; pass < 2; pass++) {
         int step = pass == 0 ? 1 : TOTAL;
         for (int i = 0; i < cells.length; i++) {
            float sum = 0.0F, all = 0.0F;
            int at = pass == 0 ? i % TOTAL : i / TOTAL;
            for (int d = -EVEN; d <= EVEN; d++) {
               if (at + d < 0 || at + d >= TOTAL) {
                  continue;
               }
               int o = i + d * step;
               float w = EVEN + 1 - Math.abs(d);
               if (pass == 0 ? !wet(cells[o]) : weight[o] > 0.0F) {
                  w *= pass == 0 ? 1.0F : weight[o];
                  sum += w * (pass == 0 ? cells[o].height : across[o]);
                  all += w;
               }
            }
            if (pass == 0) {
               across[i] = all > 0.0F ? sum / all : 0.0F;
               weight[i] = all;
            } else {
               made[i] = all > 0.0F ? sum / all : cells[i].height;
            }
         }
      }
      return made;
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float ease(float v) {
      float t = clamp01(v);
      return t * t * (3.0F - 2.0F * t);
   }

   /** Smooth noise, 0 to 1. */
   private static float noise(int x, int z, float size, int salt) {
      float fx = x / size, fz = z / size;
      int ix = (int)Math.floor(fx), iz = (int)Math.floor(fz);
      fx = ease(fx - ix);
      fz = ease(fz - iz);
      float a = hash(ix, iz, salt), b = hash(ix + 1, iz, salt), c = hash(ix, iz + 1, salt), d = hash(ix + 1, iz + 1, salt);
      return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
   }

   private static float hash(int x, int z, int salt) {
      int h = x * 0x2C1B3C6D ^ z * 0x297A2D39 ^ salt * 0x9E3779B9;
      h = (h ^ h >>> 15) * 0x2C1B3C6D;
      h = (h ^ h >>> 12) * 0x297A2D39;
      return (h >>> 8 & 0xFFFF) / 65535.0F;
   }

   /** How far from the water the ground it needs is kept (blocks). */
   private static final int SIDE = Math.min(13, BORDER - 2);

   /**
    * A valley cut right up to a lake or river that lies higher takes the ground that holds it, and all that was left was a
    * wall a block thick. The land as it was before it was carved stays there, down from the water's edge in a
    * slope that grows steeper; nothing is made up, and where the water stands is left to it.
    */
   private void keepSides(Cell[] cells, float[] was) {
      float unit = this.context.levels.unit, sea = this.context.levels.water + 0.5F * unit;
      float[] least = null, falls = this.context.heightmap.extras().rivers ? this.byFalls(cells) : null;
      for (int z = 1; z < TOTAL - 1; z++) {
         for (int x = 1; x < TOTAL - 1; x++) {
            int i = z * TOTAL + x;
            Cell c = cells[i];
            if (!wet(c) || c.riverWaterLevel <= sea) {
               continue;
            }
            boolean open = false;
            for (int d = 0; d < 4; d++) {
               Cell o = cells[i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? TOTAL : -TOTAL)];
               open |= !wet(o) && o.height < c.riverWaterLevel - 1.5F * unit;
            }
            if (!open) {
               continue;
            }
            if (least == null) {
               least = new float[cells.length];
            }
            float top = ((float)Math.floor(c.riverWaterLevel / unit + 0.001F) + 0.08F) * unit;
            for (int dz = -SIDE; dz <= SIDE; dz++) {
               for (int dx = -SIDE; dx <= SIDE; dx++) {
                  int d2 = dx * dx + dz * dz, ox = x + dx, oz = z + dz;
                  if (d2 <= SIDE * SIDE && ox >= 0 && oz >= 0 && ox < TOTAL && oz < TOTAL) {
                     float d = (float)Math.sqrt(d2) - 1.0F;
                     float steep = falls == null ? 0.0F : 7.0F * falls[oz * TOTAL + ox] * Math.max(0.0F, d - 0.3F);
                     least[oz * TOTAL + ox] = Math.max(least[oz * TOTAL + ox], top - (0.4F * d + 0.1F * d * d + steep) * unit);
                  }
               }
            }
         }
      }
      for (int i = 0; least != null && i < cells.length; i++) {
         Cell c = cells[i];
         float to = Math.min(least[i], c.uncarved);
         if (!wet(c) && !c.rock && c.height < to) {
            c.height = to;
            was[i] = Math.max(was[i], to);
         }
      }
   }

   private static boolean wet(Cell c) {
      return c.riverWaterLevel > 0.0F && c.height < c.riverWaterLevel && (c.terrain.isRiver() || c.terrain.isLake());
   }

   /** How wide a strip of ground between a lake and a river may be (blocks), and how high over the lake's water. */
   private static final int STRIP = 6;

   /** A lake's outlet ran along its shore with a few blocks of ground between the two: there the water is one. */
   private void openStrips(Cell[] cells) {
      float unit = this.context.levels.unit;
      List<int[]> open = new ArrayList<>();
      for (int z = STRIP; z < TOTAL - STRIP; z++) {
         for (int x = STRIP; x < TOTAL - STRIP; x++) {
            int i = z * TOTAL + x;
            Cell c = cells[i];
            if (c.ice != 0.0F || wet(c)) {
               continue;
            }
            // (a glance first: most land has no water near)
            if (!wet(cells[i - 3]) && !wet(cells[i + 3]) && !wet(cells[i - 3 * TOTAL]) && !wet(cells[i + 3 * TOTAL]) && !wet(cells[i - 1]) && !wet(cells[i + 1]) && !wet(cells[i - TOTAL]) && !wet(cells[i + TOTAL])) {
               continue;
            }
            int lake = -1, river = -1;
            float toLake = STRIP * STRIP, toRiver = STRIP * STRIP;
            for (int dz = -STRIP; dz <= STRIP; dz++) {
               for (int dx = -STRIP; dx <= STRIP; dx++) {
                  int o = i + dz * TOTAL + dx, d = dx * dx + dz * dz;
                  if (!wet(cells[o]) || cells[o].ice != 0.0F) {
                     continue;
                  }
                  if (cells[o].terrain.isLake()) {
                     if (d < toLake) {
                        toLake = d;
                        lake = o;
                     }
                  } else if (d < toRiver) {
                     toRiver = d;
                     river = o;
                  }
               }
            }
            if (lake < 0 || river < 0 || Math.sqrt(toLake) + Math.sqrt(toRiver) > STRIP + 1.5F) {
               continue;
            }
            float a = cells[lake].riverWaterLevel, b = cells[river].riverWaterLevel;
            if (Math.abs(a - b) < 2.6F * unit && c.height < Math.max(a, b) + 2.6F * unit) {
               open.add(new int[] {i, b < a ? river : lake});
            }
         }
      }
      for (int[] o : open) {
         Cell c = cells[o[0]], from = cells[o[1]];
         c.height = Math.min(c.height, from.riverWaterLevel - 1.7F * unit);
         c.riverWaterLevel = from.riverWaterLevel;
         c.terrain = from.terrain;
         c.flowAngle = from.flowAngle;
         c.hasFlow = from.hasFlow;
      }
   }

   /** Whether at least one whole block of water stands on it. */
   private static boolean covered(Cell c, float unit) {
      return wet(c) && Math.floor(c.riverWaterLevel / unit + 0.001F) > Math.floor(c.height / unit + 0.001F);
   }

   /**
    * Where a narrow stream runs across the grid its water met at the blocks' corners only, and was no stream but a row of holes:
    * the lower one of the two blocks between them is water too.
    */
   private void joinCorners(Cell[] cells) {
      float unit = this.context.levels.unit;
      List<int[]> open = new ArrayList<>();
      // (twice: what joins two may meet a third at its corner)
      for (int pass = 0; pass < 2; pass++) {
         open.clear();
         for (int z = 0; z < TOTAL - 1; z++) {
            for (int x = 0; x < TOTAL - 1; x++) {
               int i = z * TOTAL + x;
               boolean a = covered(cells[i], unit), b = covered(cells[i + 1], unit);
               if (a == b || covered(cells[i + TOTAL], unit) != b || covered(cells[i + TOTAL + 1], unit) != a) {
                  continue;
               }
               int one = a ? i : i + 1, two = a ? i + TOTAL + 1 : i + TOTAL, left = a ? i + 1 : i, right = a ? i + TOTAL : i + TOTAL + 1;
               if (cells[left].ice != 0.0F || cells[right].ice != 0.0F || cells[one].ice != 0.0F || cells[two].ice != 0.0F) {
                  continue;
               }
               open.add(new int[] {cells[right].height < cells[left].height ? right : left, cells[two].riverWaterLevel < cells[one].riverWaterLevel ? two : one});
            }
         }
         for (int[] o : open) {
            Cell c = cells[o[0]], from = cells[o[1]];
            if (covered(c, unit) && c.riverWaterLevel <= from.riverWaterLevel) {
               continue;
            }
            c.height = Math.min(c.height, ((float)Math.floor(from.riverWaterLevel / unit + 0.001F) - 0.92F) * unit);
            c.riverWaterLevel = from.riverWaterLevel;
            c.terrain = from.terrain;
            c.riverZone = from.riverZone;
            c.riverMask = Math.min(c.riverMask, from.riverMask);
            c.flowAngle = from.flowAngle;
            c.hasFlow = from.hasFlow;
         }
      }
   }

   /**
    * A single column right in front of a waterfall's edge with the fall on both its sides is part of the fall: held up for the sake of the water above, it
    * stood there as a pillar as tall as the fall.
    */
   private void openTeeth(Cell[] cells) {
      float unit = this.context.levels.unit;
      for (int z = 1; z < TOTAL - 1; z++) {
         for (int x = 1; x < TOTAL - 1; x++) {
            int i = z * TOTAL + x;
            Cell c = cells[i], low = null;
            if (c.fall <= 0.0F || c.gorge < 0.0F || c.ice != 0.0F || wet(c)) {
               continue;
            }
            float top = 0.0F;
            int below = 0;
            for (int d = 0; d < 4; d++) {
               Cell o = cells[i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? TOTAL : -TOTAL)];
               if (!wet(o)) {
                  continue;
               }
               if (o.riverWaterLevel < c.height - 4.0F * unit) {
                  below++;
                  low = low == null || o.riverWaterLevel > low.riverWaterLevel ? o : low;
               } else {
                  top = Math.max(top, o.riverWaterLevel);
               }
            }
            if (below < 2 || top < c.height - 8.0F * unit) {
               continue;
            }
            c.height = Math.min(low.height, ((float)Math.floor(low.riverWaterLevel / unit + 0.001F) - 0.92F) * unit);
            c.riverWaterLevel = low.riverWaterLevel;
            c.terrain = low.terrain;
            c.riverZone = low.riverZone;
            c.riverMask = Math.min(c.riverMask, low.riverMask);
            c.flowAngle = low.flowAngle;
            c.hasFlow = low.hasFlow;
         }
      }
   }

   /** Water in a few blocks higher than all the water round it, at most so many, is fed by nothing. */
   private static final int BUMP = 14;

   /**
    * The steps at a fall's foot are laid by how tall it was planned: where the water above has come down since, one of them stood over the river on both
    * its sides, a spring in the middle of it with water running off all round. Such water lies as high as the highest beside it.
    */
   private void noBumps(Cell[] cells) {
      float unit = this.context.levels.unit;
      int n = TOTAL;
      int[] found = new int[BUMP + 1];
      for (int start = 0; start < cells.length; start++) {
         if (cells[start].fall <= 0.0F || cells[start].ice != 0.0F || !covered(cells[start], unit)) {
            continue;
         }
         float level = cells[start].riverWaterLevel, next = 0.0F;
         int count = 1;
         boolean fed = false;
         found[0] = start;
         for (int k = 0; k < count && !fed; k++) {
            int i = found[k], x = i % n, z = i / n;
            if (x == 0 || z == 0 || x == n - 1 || z == n - 1) {
               fed = true;
               break;
            }
            for (int d = 0; d < 4 && !fed; d++) {
               int o = i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? n : -n);
               if (!covered(cells[o], unit)) {
                  continue;
               }
               float there = cells[o].riverWaterLevel;
               if (there > level + 0.6F * unit) {
                  fed = true;
               } else if (there < level - 0.6F * unit) {
                  next = Math.max(next, there);
               } else {
                  boolean known = false;
                  for (int j = 0; j < count && !known; j++) {
                     known = found[j] == o;
                  }
                  if (!known) {
                     fed = count >= BUMP;
                     if (!fed) {
                        found[count++] = o;
                     }
                  }
               }
            }
         }
         if (fed || next <= 0.0F) {
            continue;
         }
         for (int k = 0; k < count; k++) {
            Cell c = cells[found[k]];
            c.height = Math.min(c.height, ((float)Math.floor(next / unit + 0.001F) - 0.92F) * unit);
            c.riverWaterLevel = next;
         }
      }
   }

   /** A piece of water above a fall smaller than this (blocks) that no water runs into is none of the river's. */
   private static final int STRAY = 90;

   /**
    * The winding edge of a fall may reach past the river's own bank: a patch of the water above lay there behind dry ground, and came down beside the
    * fall out of nowhere. It belongs to the pool.
    */
   private void noStrayWater(Cell[] cells) {
      float unit = this.context.levels.unit;
      int n = TOTAL;
      // (which search has been at a place)
      int[] seen = new int[n * n];
      int[] found = new int[STRAY + 4];
      for (int start = 0; start < cells.length; start++) {
         if (seen[start] != 0 || cells[start].fall < 0.5F || cells[start].ice != 0.0F || !covered(cells[start], unit)) {
            continue;
         }
         // all the water it is one with: steps of up to three blocks are one river
         int count = 1, next = 0;
         boolean whole = true;
         Cell low = null;
         float lies = cells[start].riverWaterLevel;
         found[0] = start;
         seen[start] = start + 1;
         while (next < count && whole) {
            int i = found[next++], x = i % n, z = i / n;
            if (x == 0 || z == 0 || x == n - 1 || z == n - 1) {
               whole = false;
               break;
            }
            lies = Math.max(lies, cells[i].riverWaterLevel);
            for (int d = 0; d < 4; d++) {
               int o = i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? n : -n);
               if (!covered(cells[o], unit)) {
                  continue;
               }
               float more = cells[o].riverWaterLevel - cells[i].riverWaterLevel;
               if (Math.abs(more) < 3.6F * unit) {
                  if (seen[o] != start + 1) {
                     // (what an earlier search has been at is part of something larger)
                     if (count >= STRAY || seen[o] != 0) {
                        whole = false;
                        break;
                     }
                     seen[o] = start + 1;
                     found[count++] = o;
                  }
               } else if (more > 0.0F) {
                  // (something comes down into it: a pool)
                  whole = false;
                  break;
               } else if (low == null || cells[o].riverWaterLevel < low.riverWaterLevel) {
                  low = cells[o];
               }
            }
         }
         if (!whole || low == null) {
            continue;
         }
         for (int k = 0; k < count; k++) {
            Cell c = cells[found[k]];
            c.height = Math.min(c.height, ((float)Math.floor(low.riverWaterLevel / unit + 0.001F) - 0.92F) * unit);
            c.riverWaterLevel = low.riverWaterLevel;
            c.terrain = low.terrain;
            c.flowAngle = low.flowAngle;
            c.hasFlow = low.hasFlow;
         }
      }
   }

   /** Ground right beside a river or lake is as high as its water's top block: one lower, and the water ran out over it. */
   private void closeSides(Cell[] cells) {
      float unit = this.context.levels.unit, sea = this.context.levels.water + 0.5F * unit;
      for (int z = 1; z < TOTAL - 1; z++) {
         for (int x = 1; x < TOTAL - 1; x++) {
            int i = z * TOTAL + x;
            Cell c = cells[i];
            if (c.ice != 0.0F || covered(c, unit)) {
               continue;
            }
            float water = 0.0F;
            for (int d = 0; d < 4; d++) {
               Cell o = cells[i + (d == 0 ? 1 : d == 1 ? -1 : d == 2 ? TOTAL : -TOTAL)];
               if (o.ice == 0.0F && o.riverWaterLevel > sea && covered(o, unit)) {
                  water = Math.max(water, o.riverWaterLevel);
               }
            }
            if (water > 0.0F) {
               float least = ((float)Math.floor(water / unit + 0.001F) + 0.08F) * unit;
               if (c.height < least && c.height > least - 2.1F * unit) {
                  c.height = least;
               }
            }
         }
      }
   }

   /** No ground beside water lies lower than the water holds, but it is never made higher than it was. */
   private void holdBanks(Cell[] cells, float[] was, boolean all) {
      this.holdBanks(cells, was, all, null);
   }

   /** The same; beside a waterfall (falls: byFalls) only what the water needs right at its edge. */
   private void holdBanks(Cell[] cells, float[] was, boolean all, float[] falls) {
      float unit = this.context.levels.unit;
      float sea = this.context.levels.water + 0.5F * unit;
      // the water each is held up by, and how far off that is
      float[] from = new float[cells.length];
      float[] far = new float[cells.length];
      boolean any = false;
      for (int i = 0; i < cells.length; i++) {
         Cell c = cells[i];
         // (a glacier's meltwater has its own way of it: Glaciers.carve)
         if ((all || c.ice >= 0.0F) && c.riverWaterLevel > sea && c.height < c.riverWaterLevel && (c.terrain.isRiver() || c.terrain.isLake())) {
            from[i] = c.riverWaterLevel;
            any = true;
         }
      }
      if (!any) {
         return;
      }
      for (int z = 0; z < TOTAL; z++) {
         for (int x = 0; x < TOTAL; x++) {
            hold(unit, from, far, falls, x, z, -1, 0, 1.0F);
            hold(unit, from, far, falls, x, z, 0, -1, 1.0F);
            hold(unit, from, far, falls, x, z, -1, -1, 1.41421F);
            hold(unit, from, far, falls, x, z, 1, -1, 1.41421F);
         }
      }
      for (int z = TOTAL - 1; z >= 0; z--) {
         for (int x = TOTAL - 1; x >= 0; x--) {
            hold(unit, from, far, falls, x, z, 1, 0, 1.0F);
            hold(unit, from, far, falls, x, z, 0, 1, 1.0F);
            hold(unit, from, far, falls, x, z, 1, 1, 1.41421F);
            hold(unit, from, far, falls, x, z, -1, 1, 1.41421F);
            int i = z * TOTAL + x;
            Cell c = cells[i];
            if (from[i] <= 0.0F || c.rock || c.height >= was[i] || c.riverWaterLevel > 0.0F && was[i] < c.riverWaterLevel && (c.terrain.isRiver() || c.terrain.isLake())) {
               continue;
            }
            // (level with the water: a block above it showed as a ring round every lake)
            float least = Math.min(was[i], ((float)Math.floor(from[i] / unit + 0.001F) + 0.08F - drop(far[i], falls == null ? 0.0F : falls[i])) * unit);
            if (c.height < least) {
               c.height = least;
            }
         }
      }
   }

   /** How far from the water banks are held (blocks): less than a tile sees beyond its edge. */
   private static final float HELD = BORDER - 1.0F;

   /** How far below the water the ground may lie that far from it (blocks): nothing is held where the next tile could not see the water. */
   private static float drop(float far, float fall) {
      return FALL * Math.max(0.0F, far - 2.0F) + 3.0F * Math.max(0.0F, far - 9.0F) + 30.0F * fall * Math.max(0.0F, far - 1.2F);
   }

   private static void hold(float unit, float[] from, float[] far, float[] falls, int x, int z, int dx, int dz, float d) {
      int ox = x + dx, oz = z + dz;
      if (ox < 0 || oz < 0 || ox >= TOTAL || oz >= TOTAL) {
         return;
      }
      int i = z * TOTAL + x, o = oz * TOTAL + ox;
      float there = far[o] + d, fall = falls == null ? 0.0F : falls[i];
      if (from[o] <= 0.0F || there >= HELD) {
         return;
      }
      if (from[i] <= 0.0F || from[o] - drop(there, fall) * unit > from[i] - drop(far[i], fall) * unit) {
         from[i] = from[o];
         far[i] = there;
      }
   }

   /** Gives every cell of a grid of single blocks the land of the tile it lies in. */
   public void apply(FilterGrid grid) {
      Cell[] cells = grid.getBacking();
      int n = grid.getTotalSize();
      int x0 = grid.getBlockX();
      int z0 = grid.getBlockZ();
      Data data = null;
      int atX = Integer.MIN_VALUE;
      int atZ = Integer.MIN_VALUE;
      for (int z = 0; z < n; z++) {
         int wz = this.plots ? TestPlots.land(z0 + z) : z0 + z;
         int tz = wz >> 8;
         for (int x = 0; x < n; x++) {
            int wx = this.plots ? TestPlots.land(x0 + x) : x0 + x;
            int tx = wx >> 8;
            if (tx != atX || tz != atZ || data == null) {
               data = this.tile(tx, tz);
               atX = tx;
               atZ = tz;
            }

            copy(data, cells[z * n + x], (wz & 255) * SIZE + (wx & 255));
         }
      }
   }

   public void clear() {
      this.ended = true;
      if (this.finished != null) {
         Heightmap.unregisterFinished(this.finished);
      }
      this.forget();
   }

   /** Drops all land worked out so far; it is made again when it is asked for. */
   public void forget() {
      TerrainStack.forgetLand();
      this.tiles.clear();
      this.used.clear();
      this.cold.clear();
      this.coldOrder.clear();
      this.coldBytes.set(0L);
      this.order.clear();
      this.sinks.clear();
      this.climates.clear();
      this.ranges.clear();
      if (this.themes != null) {
         this.themes.clear();
      }
      if (this.real != null) {
         this.real.clear();
      }
      this.waters.clear();
   }

   /** One tile, as both FreeTerraForged's filters and the stack see it. */
   private static final class Grid implements FilterGrid, Filterable {
      private static final Size BLOCKS = Size.of(SIZE, BORDER);
      private final Size blocks;
      private final int apart;
      private final int x0;
      private final int z0;
      private final Cell[] cells;

      Grid(int x0, int z0, Cell[] cells) {
         this(x0, z0, cells, BLOCKS, 1);
      }

      Grid(int x0, int z0, Cell[] cells, Size blocks) {
         this(x0, z0, cells, blocks, 1);
      }

      @Override
      public float getCellSpacing() {
         return this.apart;
      }

      Grid(int x0, int z0, Cell[] cells, Size blocks, int apart) {
         this.apart = apart;
         this.x0 = x0;
         this.z0 = z0;
         this.cells = cells;
         this.blocks = blocks;
      }

      @Override
      public int getBlockX() {
         return this.x0;
      }

      @Override
      public int getBlockZ() {
         return this.z0;
      }

      @Override
      public int getSize() {
         return this.blocks.size();
      }

      @Override
      public int getBorder() {
         return this.blocks.border();
      }

      @Override
      public int getTotalSize() {
         return this.blocks.total();
      }

      @Override
      public Size getBlockSize() {
         return this.blocks;
      }

      @Override
      public Cell[] getBacking() {
         return this.cells;
      }

      @Override
      public Cell getCellRaw(int x, int z) {
         int n = this.blocks.total();
         return x < 0 || x >= n || z < 0 || z >= n ? Cell.empty() : this.cells[z * n + x];
      }
   }
}
