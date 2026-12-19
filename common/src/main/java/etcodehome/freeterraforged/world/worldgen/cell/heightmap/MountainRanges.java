package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi.VoronoiRiverGenerator;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.ZoneMap;

/**
 * Which mountain range a place belongs to, so that a whole range can be given one thing (a preset of its climate's
 * filters). The land is looked at in cells of 64 blocks, before any filter: cells well above the sea that lie next to
 * one another, or no more than a pass apart, are one range, traced to its ends the first time anything asks about it.
 * Low ground belongs to the range nearest to it, so what changes from range to range changes in the low ground between.
 */
public final class MountainRanges {
   /** Blocks a cell. */
   public static final int CELL = 64;
   /** No range near. */
   public static final long NONE = Long.MIN_VALUE;
   /** Mountains from this far above the sea (blocks): a little under where the filters' mountain zone begins. */
   private static final float HIGH = 70.0F;
   /** Mountains this many cells apart are still one range. */
   private static final int PASS = 4;
   /** How far off (cells) low ground looks for its range. */
   private static final int FAR = 24;
   /** A range is not traced past this many cells (800 square kilometres of mountains). */
   private static final int MOST = 200000;
   private static final int SIDE = 32;

   private final GeneratorContext context;
   private final boolean plots;
   /** Where the land lies in zones each zone counts as a range: the walls would join all mountains into one. */
   ZoneMap zones() {
      return this.context.heightmap != null && this.context.heightmap.region() instanceof ZoneMap z ? z : null;
   }

   private final ConcurrentHashMap<Long, float[]> heights = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, boolean[]> highs = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, Long> ranges = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, Long> nearest = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, Integer> sizes = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, float[]> likes = new ConcurrentHashMap<>();

   /** A range of more cells than this is drawn for in stretches of so many cells across, where the settings ask for it. */
   private static final int HUGE = 7000, STRETCH = 80;
   private final boolean split;
   /** The stretches asked about: their place on the grid they are laid out on. */
   private final ConcurrentHashMap<Long, int[]> stretches = new ConcurrentHashMap<>();

   /** The stretch of a huge range a cell lies in: the nearest of points strewn over a grid, its border winding. */
   private long stretch(int x, int z, long range) {
      if (!this.split || range == NONE || this.sizes.getOrDefault(range, 0) < HUGE) {
         return range;
      }
      float wx = x + 22.0F * (wave(x, z, 71) - 0.5F), wz = z + 22.0F * (wave(x, z, 72) - 0.5F), best = Float.MAX_VALUE;
      int gx = Math.floorDiv(x, STRETCH), gz = Math.floorDiv(z, STRETCH), bi = 0, bj = 0, mx = 0, mz = 0;
      for (int j = gz - 2; j <= gz + 2; j++) {
         for (int i = gx - 2; i <= gx + 2; i++) {
            float px = (i + 0.2F + 0.6F * hash(i, j, 73)) * STRETCH, pz = (j + 0.2F + 0.6F * hash(i, j, 74)) * STRETCH;
            float d = (px - wx) * (px - wx) + (pz - wz) * (pz - wz);
            if (d < best) {
               best = d;
               bi = i;
               bj = j;
               mx = Math.round(px);
               mz = Math.round(pz);
            }
         }
      }
      long name = key(mx, mz) ^ 0x4000000040000000L;
      if (!this.stretches.containsKey(name)) {
         // how high its higher half lies, as of a range (trace)
         float[] high = new float[19 * 19];
         int n = 0;
         for (int i = 0; i < high.length; i++) {
            float h = this.height(mx + (i % 19 - 9) * 4, mz + (i / 19 - 9) * 4);
            if (h > HIGH) {
               high[n++] = h;
            }
         }
         Arrays.sort(high, 0, n);
         double top = 0.0;
         for (int i = n / 2; i < n; i++) {
            top += high[i];
         }
         this.likes.put(name, new float[]{mx, mz, n == 0 ? HIGH : (float)(top / (n - n / 2))});
         this.stretches.put(name, new int[]{bi, bj});
      }
      return name;
   }

   private static float wave(int x, int z, int seed) {
      int i = Math.floorDiv(x, 14), j = Math.floorDiv(z, 14);
      float fx = Math.floorMod(x, 14) / 14.0F, fz = Math.floorMod(z, 14) / 14.0F;
      fx = fx * fx * (3.0F - 2.0F * fx);
      fz = fz * fz * (3.0F - 2.0F * fz);
      float a = hash(i, j, seed), b = hash(i + 1, j, seed), c = hash(i, j + 1, seed), d = hash(i + 1, j + 1, seed);
      return (a + (b - a) * fx) * (1.0F - fz) + (c + (d - c) * fx) * fz;
   }

   public MountainRanges(GeneratorContext context) {
      this.context = context;
      this.split = context != null && context.preset != null && context.preset.filters().split;
      this.plots = TestPlots.on(context);
   }

   public void clear() {
      this.heights.clear();
      this.highs.clear();
      this.ranges.clear();
      this.nearest.clear();
      this.sizes.clear();
      this.likes.clear();
      this.stretches.clear();
   }

   private static long key(int x, int z) {
      return (long)x << 32 ^ (long)z & 0xFFFFFFFFL;
   }

   /** A range's middle (cells, x and z) and how high its higher half lies (blocks above the sea), or null where none is known. */
   public float[] like(long range) {
      ZoneMap zones = this.plots ? null : this.zones();
      if (zones != null && range != NONE) {
         return new float[]{zones.centreX(range) / CELL, zones.centreZ(range) / CELL, 110.0F};
      }
      return this.likes.get(range);
   }

   /** How high the terrain's own land stands above the sea in a cell (blocks). */
   public float above(int x, int z) {
      return this.height(x, z);
   }

   private float height(int x, int z) {
      int sx = Math.floorDiv(x, SIDE), sz = Math.floorDiv(z, SIDE);
      float[] square = this.heights.get(key(sx, sz));
      if (square == null) {
         square = new float[SIDE * SIDE];
         Cell cell = new Cell();
         for (int j = 0; j < SIDE; j++) {
            for (int i = 0; i < SIDE; i++) {
               cell.reset();
               this.context.heightmap.applyTerrain(cell, (sx * SIDE + i) * CELL + CELL / 2, (sz * SIDE + j) * CELL + CELL / 2);
               square[j * SIDE + i] = (cell.height - this.context.levels.water) / this.context.levels.unit;
            }
         }
         this.heights.put(key(sx, sz), square);
      }
      return square[Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE)];
   }

   /** The heights of an area, worked out on all cores: range() goes one at a time, and would do it alone. */
   public void prepare(int x0, int z0, int x1, int z1) {
      int side = SIDE * CELL;
      int ax = Math.floorDiv(x0, side), az = Math.floorDiv(z0, side), w = Math.floorDiv(x1, side) - ax + 1, h = Math.floorDiv(z1, side) - az + 1;
      VoronoiRiverGenerator.spread(w * h, i -> this.height((ax + i % w) * SIDE, (az + i / w) * SIDE));
   }

   /** Whether a cell is low ground, between the ranges or inside one. */
   public boolean low(int x, int z) {
      return !this.high(x, z);
   }

   private boolean high(int x, int z) {
      int sx = Math.floorDiv(x, SIDE), sz = Math.floorDiv(z, SIDE);
      boolean[] square = this.highs.get(key(sx, sz));
      if (square == null) {
         square = new boolean[SIDE * SIDE];
         for (int j = 0; j < SIDE; j++) {
            for (int i = 0; i < SIDE; i++) {
               float sum = 0.0F;
               for (int k = 0; k < 9; k++) {
                  sum += this.height(sx * SIDE + i + k % 3 - 1, sz * SIDE + j + k / 3 - 1);
               }
               square[j * SIDE + i] = sum / 9.0F > HIGH;
            }
         }
         this.highs.put(key(sx, sz), square);
      }
      return square[Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE)];
   }

   /** The range a cell belongs to or is nearest to, or NONE. The same however the range is come upon. */
   public long range(int x, int z) {
      if (this.plots) {
         // a test plot is cut from mountains without end: each plot counts as a range of its own
         return key(TestPlots.plotOf(x * CELL), TestPlots.plotOf(z * CELL));
      }
      Long known = this.nearest.get(key(x, z));
      if (known != null) {
         return known;
      }
      ZoneMap zones = this.zones();
      if (zones != null) {
         long zone = zones.zoneAt((x + 0.5F) * CELL, (z + 0.5F) * CELL);
         this.nearest.put(key(x, z), zone);
         return zone;
      }
      synchronized (this) {
         long found = NONE;
         int best = FAR * FAR + 1;
         for (int r = 0; r <= FAR && r * r < best; r++) {
            for (int dz = -r; dz <= r; dz++) {
               for (int dx = -r; dx <= r; dx += Math.abs(dz) == r || r == 0 ? 1 : 2 * r) {
                  int d = dx * dx + dz * dz;
                  if (d > best || !this.high(x + dx, z + dz)) {
                     continue;
                  }
                  long range = this.trace(x + dx, z + dz);
                  // as near to two: always the same one
                  if (d < best || range < found) {
                     best = d;
                     found = range;
                  }
               }
            }
         }
         found = this.stretch(x, z, found);
         this.nearest.put(key(x, z), found);
         return found;
      }
   }

   /**
    * One of count things for a range, by chance, but spread out: a big range draws by where it lies, so that the big
    * ranges round it draw others; small ones among them draw freely. which: another number for every kind of draw.
    */
   public int draw(long range, int count, int seed, int which) {
      int x = (int)(range >> 32), z = (int)range;
      if (!this.plots && this.zones() != null) {
         // no two zones next to one another draw the same
         return Math.floorMod(x + (count > 4 ? 2 : 1) * z + (int)(hash(which, 17, seed) * 4096.0F), count);
      }
      int[] stretch = this.stretches.get(range);
      if (stretch != null) {
         // no two stretches next to one another draw the same
         return Math.floorMod(stretch[0] + (count > 6 ? 4 : 2) * stretch[1] + (int)(hash(which, 17, seed) * 4096.0F), count);
      }
      if (this.plots || this.sizes.getOrDefault(range, 0) < 300) {
         return Math.min(count - 1, (int)(hash(x, z, seed + which * 31) * count));
      }
      int wide = 10240 / CELL;
      int start = (int)(hash(which, 17, seed) * 4096.0F);
      return Math.floorMod(Math.floorDiv(x, wide) + (count > 2 ? 2 : 1) * Math.floorDiv(z, wide) + start, count);
   }

   private static float hash(int x, int z, int seed) {
      int h = x * 374761393 + z * 668265263 + seed * 1274126177;
      h = (h ^ (h >>> 13)) * 1274126177;
      h ^= h >>> 16;
      return (h & 0xFFFFFF) / (float)0x1000000;
   }

   /** Follows a range from one of its cells to all the others; it is named after its first cell, north to south, west to east. */
   private long trace(int x, int z) {
      Long known = this.ranges.get(key(x, z));
      if (known != null) {
         return known;
      }
      LongOpenHashSet seen = new LongOpenHashSet();
      LongArrayList cells = new LongArrayList();
      seen.add(key(x, z));
      cells.add(key(x, z));
      int firstX = x, firstZ = z;
      for (int i = 0; i < cells.size() && cells.size() < MOST; i++) {
         int cx = (int)(cells.getLong(i) >> 32), cz = (int)cells.getLong(i);
         if (cz < firstZ || cz == firstZ && cx < firstX) {
            firstX = cx;
            firstZ = cz;
         }
         for (int dz = -PASS; dz <= PASS; dz++) {
            for (int dx = -PASS; dx <= PASS; dx++) {
               long k = key(cx + dx, cz + dz);
               if (!seen.contains(k) && this.high(cx + dx, cz + dz)) {
                  seen.add(k);
                  cells.add(k);
               }
            }
         }
      }
      long name = key(firstX, firstZ);
      this.sizes.put(name, cells.size());
      // its middle, and how high its higher half lies
      double sumX = 0.0, sumZ = 0.0;
      float[] high = new float[cells.size()];
      for (int i = 0; i < high.length; i++) {
         int cx = (int)(cells.getLong(i) >> 32), cz = (int)cells.getLong(i);
         sumX += cx;
         sumZ += cz;
         high[i] = this.height(cx, cz);
      }
      Arrays.sort(high);
      double top = 0.0;
      for (int i = high.length / 2; i < high.length; i++) {
         top += high[i];
      }
      this.likes.put(name, new float[]{(float)(sumX / high.length), (float)(sumZ / high.length), (float)(top / (high.length - high.length / 2))});
      for (int i = 0; i < cells.size(); i++) {
         this.ranges.put(cells.getLong(i), name);
      }
      return name;
   }
}
