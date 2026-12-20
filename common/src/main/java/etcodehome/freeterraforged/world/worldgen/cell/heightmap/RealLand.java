package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.InflaterInputStream;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.ContinentalHydrology;

/**
 * Land shaped as real places are: elevation of the Grand Canyon, the Altai and so on (Copernicus GLO-30),
 * given to whole mountain ranges and the low ground round them as a preset of their climate. The
 * world keeps how high the land lies overall, its coasts and its rivers; the real place gives what stands on it. Each
 * range has the place turned, mirrored and shifted its own way. It is laid in before any filter, erosion or glacier, so
 * all of those work on it as on any other land.
 *
 * Elevation data: produced using Copernicus WorldDEM-30 © DLR e.V. 2010-2014 and © Airbus Defence and Space GmbH 2014-2018
 * provided under COPERNICUS by the European Union and ESA; all rights reserved. This notice has to stay with the data
 * (realland/CREDITS.txt, META-INF/licenses/copernicus-dem.txt).
 */
public final class RealLand {
   /** What place a cell of MountainRanges has, or null for the terrain's own land. */
   public interface Places {
      String at(int cellX, int cellZ);

      /** False while the climate the biomes go by is not known yet: what is worked out till then is not kept. */
      default boolean known() {
         return true;
      }
   }

   private static final int CELL = MountainRanges.CELL;
   private static final int SIDE = 16;
   /** How far (cells) one place runs into the next. */
   private static final float BLEND = 3.2F;
   private static final int REACH = 3;

   /** One place's elevation: a square that repeats without a seam. */
   static final class Place {
      final int n;
      /** Its own pixels a block. */
      final float per;
      /** Blocks a quarter metre. */
      final float up;
      /** How level the land under it is kept: 0 the terrain's own rises, 1 only the widest of them. */
      final float level;
      /** Its mean height in blocks. */
      final float mean;
      /** What 30 m data cannot show: how rough its slopes are, and how far its rock stands in layers (cliffs and ledges), 0 to 1. */
      final float rough;
      final float layers;
      final short[] h;

      Place(InputStream in) throws IOException {
         try (DataInputStream d = new DataInputStream(in)) {
            this.n = d.readInt();
            this.per = d.readFloat();
            this.up = d.readFloat() / 4.0F;
            this.level = d.readFloat();
            this.mean = d.readFloat() * 4.0F * this.up;
            this.rough = d.readFloat();
            this.layers = d.readFloat();
            byte[] b = new InflaterInputStream(d).readAllBytes();
            int size = this.n * this.n;
            this.h = new short[size];
            int first = 0;
            for (int z = 0; z < this.n; z++) {
               int v = first;
               for (int x = 0; x < this.n; x++) {
                  int i = z * this.n + x;
                  int c = (b[i] & 255) << 8 | b[size + i] & 255;
                  v += c >>> 1 ^ -(c & 1);
                  if (x == 0) {
                     first = v;
                  }
                  this.h[i] = (short)v;
               }
            }
         }
      }

      /** Blocks above or below the place's mean height, u and v in its own pixels. */
      float at(float u, float v) {
         int x = (int)Math.floor(u), z = (int)Math.floor(v);
         float fx = u - x, fz = v - z;
         float sum = 0.0F;
         int x0 = Math.floorMod(x - 1, this.n), x1 = Math.floorMod(x, this.n), x2 = Math.floorMod(x + 1, this.n), x3 = Math.floorMod(x + 2, this.n);
         for (int j = -1; j <= 2; j++) {
            int row = Math.floorMod(z + j, this.n) * this.n;
            float a = this.h[row + x0] & 65535, b = this.h[row + x1] & 65535, c = this.h[row + x2] & 65535, d = this.h[row + x3] & 65535;
            sum += weight(j, fz) * (b + 0.5F * fx * (c - a + fx * (2.0F * a - 5.0F * b + 4.0F * c - d + fx * (3.0F * (b - c) + d - a))));
         }
         return sum * this.up - this.mean;
      }

      private static float weight(int j, float t) {
         return switch (j) {
            case -1 -> 0.5F * t * (-1.0F + t * (2.0F - t));
            case 0 -> 1.0F + 0.5F * t * t * (-5.0F + 3.0F * t);
            case 1 -> 0.5F * t * (1.0F + t * (4.0F - 3.0F * t));
            default -> 0.5F * t * t * (t - 1.0F);
         };
      }
   }

   /** A place as one range has it. */
   private record Laid(Place place, float full, float cos, float sin, float flip, float u, float v) {
      float at(float x, float z) {
         float a = (x * this.cos + z * this.sin) * this.flip, b = z * this.cos - x * this.sin;
         return this.place.at(this.u + a * this.place.per, this.v + b * this.place.per);
      }
   }

   /** How far the squares know the cells beyond their own. */
   private static final int PAD = REACH + 1;
   private static final int WIDE = SIDE + 2 * PAD;
   private static final int FAR = 16;

   /**
    * 16 by 16 cells and PAD more all round: what each has, how high the land lies round it, near and far, and for each
    * of the square's own whether everything that reaches it is one and the same place.
    */
   private record Square(Laid[] laid, float[] near, float[] far, boolean[] whole, boolean any) {
   }

   private static final Object MISSING = new Object();
   /** The elevation is the same for every world, so it is kept for all of them. */
   private static final ConcurrentHashMap<String, Object> LOADED = new ConcurrentHashMap<>();

   /** A place there is elevation for: its file's name, the climate it belongs to and what it is called. */
   public record Known(String name, String climate, String title) {
   }

   /** Every place in the mod, climate by climate. */
   public static List<Known> known() {
      List<Known> all = new ArrayList<>();
      try (InputStream in = RealLand.class.getResourceAsStream("/realland/places.txt")) {
         if (in != null) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
               String[] part = line.trim().split("\t");
               if (part.length == 3) {
                  all.add(new Known(part[0], part[1], part[2]));
               }
            }
         }
      } catch (IOException e) {
         FTFCommon.LOGGER.error("Could not read the list of real places", e);
      }
      return all;
   }

   private static Place place(String name) {
      Object p = LOADED.computeIfAbsent(name, n -> {
         try {
            String dir = System.getProperty("ftf.realLand");
            InputStream in = dir != null ? Files.newInputStream(Path.of(dir, n + ".land")) : RealLand.class.getResourceAsStream("/realland/" + n + ".land");
            if (in != null) {
               return new Place(new BufferedInputStream(in));
            }
            FTFCommon.LOGGER.warn("No elevation for the place {}: its ranges keep the terrain's own land", n);
         } catch (IOException e) {
            FTFCommon.LOGGER.error("Could not read the elevation of {}", n, e);
         }
         return MISSING;
      });
      return p instanceof Place q ? q : null;
   }

   /** Whether there is elevation of that name. */
   public static boolean has(String name) {
      return place(name) != null;
   }

   /** A place's land by itself, as a range of its own height has it (blocks above the sea): what the preset page shows of it. */
   public static float show(String name, float x, float z) {
      Place p = place(name);
      if (p == null) {
         return 0.0F;
      }
      float here = p.at(x * p.per, z * p.per);
      float dx = p.at((x + 3.0F) * p.per, z * p.per) - here, dz = p.at(x * p.per, (z + 3.0F) * p.per) - here;
      float steep = (float)Math.sqrt(dx * dx + dz * dz) / 3.0F;
      float v = p.mean + 6.0F + here;
      if (p.rough > 0.0F) {
         float fine = 9.0F * ridge(x / 61.0F, z / 61.0F, 11) + 5.0F * ridge(x / 27.0F, z / 27.0F, 12) + 2.2F * ridge(x / 12.0F, z / 12.0F, 13) + noise(x / 5.5F, z / 5.5F, 14);
         v += p.rough * fine * (0.05F + Math.min(1.1F, 1.5F * steep));
      }
      if (p.layers > 0.0F) {
         v = layered(v, x, z, p.layers * smooth((steep - 0.16F) / 0.3F));
      }
      return Math.max(3.0F, v);
   }

   private final MountainRanges ranges;
   private final Places places;
   private final int seed;
   private final float unit;
   private final float sea;
   private final ConcurrentHashMap<Long, Square> squares = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<String, Laid> all = new ConcurrentHashMap<>();

   public RealLand(MountainRanges ranges, Places places, int seed, float unit, float water) {
      this.ranges = ranges;
      this.places = places;
      this.seed = seed;
      this.unit = unit;
      this.sea = water / unit;
   }

   public void clear() {
      this.squares.clear();
      this.all.clear();
   }

   private Laid laid(int cx, int cz) {
      String name = this.places.at(cx, cz);
      Place place = name == null ? null : place(name);
      if (place == null) {
         return null;
      }
      long range = this.ranges.range(cx, cz);
      String key = name + " " + range;
      Laid known = this.all.get(key);
      if (known != null) {
         return known;
      }
      // where the range lies as high as its own higher half, the place stands at its full height
      float[] like = this.ranges.like(range);
      float full = Math.max(38.0F, Math.min(1.15F * place.mean, like == null ? 1.0E9F : 0.8F * like[2]));
      return this.all.computeIfAbsent(key, k -> {
         SplittableRandom r = new SplittableRandom(range * 341873128712L ^ this.seed * 132897987541L ^ name.hashCode());
         double a = r.nextDouble() * Math.PI * 2.0;
         return new Laid(place, full, (float)Math.cos(a), (float)Math.sin(a), r.nextBoolean() ? 1.0F : -1.0F, (float)(r.nextDouble() * place.n), (float)(r.nextDouble() * place.n));
      });
   }

   private Square square(int sx, int sz) {
      long key = (long)sx << 32 ^ sz & 0xFFFFFFFFL;
      Square s = this.squares.get(key);
      if (s == null) {
         // (asked before and not after: a square begun before the climate was known and done after it was kept, and the land of the first places looked
         // at in a world was another than the rest of their range's)
         boolean known = this.places.known();
         Laid[] laid = new Laid[WIDE * WIDE];
         boolean any = false;
         for (int i = 0; i < laid.length; i++) {
            laid[i] = this.laid(sx * SIDE - PAD + i % WIDE, sz * SIDE - PAD + i / WIDE);
            any |= laid[i] != null;
         }
         float[] near = null, far = null;
         boolean[] whole = new boolean[SIDE * SIDE];
         if (any) {
            int n = WIDE + 2 * FAR;
            float[] above = new float[n * n];
            for (int i = 0; i < above.length; i++) {
               above[i] = Math.max(0.0F, this.ranges.above(sx * SIDE - PAD - FAR + i % n, sz * SIDE - PAD - FAR + i / n));
            }
            near = mean(above, n, 3);
            far = mean(above, n, FAR);
            for (int i = 0; i < whole.length; i++) {
               Laid one = laid[(i / SIDE + PAD) * WIDE + i % SIDE + PAD];
               whole[i] = one != null;
               for (int j = -REACH; j <= REACH + 1 && whole[i]; j++) {
                  for (int k = -REACH; k <= REACH + 1; k++) {
                     whole[i] &= laid[(i / SIDE + PAD + j) * WIDE + i % SIDE + PAD + k] == one;
                  }
               }
            }
         }
         s = new Square(laid, near, far, whole, any);
         if (this.squares.size() > 4096) {
            this.squares.clear();
         }
         if (known) {
            this.squares.put(key, s);
         } else {
            this.all.clear();
         }
      }
      return s;
   }

   /** The mean height above the sea (blocks; the sea itself 0) round every cell of a square, the middle counting most. */
   private static float[] mean(float[] above, int n, int r) {
      float[] out = new float[WIDE * WIDE];
      for (int i = 0; i < out.length; i++) {
         int cx = i % WIDE + FAR, cz = i / WIDE + FAR;
         float sum = 0.0F, all = 0.0F;
         for (int z = -r; z <= r; z++) {
            for (int x = -r; x <= r; x++) {
               float w = 1.0F - (x * x + z * z) / ((r + 0.7F) * (r + 0.7F));
               if (w > 0.0F) {
                  sum += w * w * above[(cz + z) * n + cx + x];
                  all += w * w;
               }
            }
         }
         out[i] = sum / all;
      }
      return out;
   }

   /**
    * Gives a cell holding the terrain's own land, before any river is carved, the real land there. The rivers come
    * after and cut their valleys through it, as they do through the terrain's own. Where their water would stand is
    * known everywhere (the water table), and the real land never lies lower: no river is left hanging over its banks.
    * False: nothing here to give it.
    */
   public boolean apply(Cell cell, float x, float z) {
      float h = cell.height / this.unit - this.sea;
      // the shore keeps its place: the real land takes over as the ground rises from it
      float w = smooth((h - 2.0F) / 34.0F);
      if (cell.terrainRegionEdge < 1.0F && this.ranges.zones() != null) {
         // the mountains between two zones are their own: a steppe's land on them made them smooth ramps
         w *= 1.0F - 0.85F * smooth((1.0F - cell.terrainRegionEdge) / 0.4F);
      }
      if (w <= 0.0F) {
         return false;
      }
      float gx = x / CELL - 0.5F, gz = z / CELL - 0.5F;
      int fx = (int)Math.floor(gx), fz = (int)Math.floor(gz);
      int sx = Math.floorDiv(fx, SIDE), sz = Math.floorDiv(fz, SIDE);
      Square square = this.square(sx, sz);
      if (!square.any) {
         return false;
      }
      // the cell's place in the square's own arrays
      int ox = fx - sx * SIDE + PAD, oz = fz - sz * SIDE + PAD;
      gx -= fx;
      gz -= fz;
      Laid[] found = new Laid[6];
      float[] part = new float[6];
      int n = 0;
      float own = 0.0F, sum = 0.0F;
      if (square.whole[(oz - PAD) * SIDE + ox - PAD]) {
         found[n++] = square.laid[oz * WIDE + ox];
         part[0] = sum = 1.0F;
      } else {
         for (int j = -REACH; j <= REACH + 1; j++) {
            for (int i = -REACH; i <= REACH + 1; i++) {
               float d = 1.0F - ((i - gx) * (i - gx) + (j - gz) * (j - gz)) / (BLEND * BLEND);
               if (d <= 0.0F) {
                  continue;
               }
               d *= d;
               sum += d;
               Laid l = square.laid[(oz + j) * WIDE + ox + i];
               int k = 0;
               while (k < n && found[k] != l) {
                  k++;
               }
               if (l == null || k == found.length) {
                  own += d;
                  continue;
               }
               if (k == n) {
                  found[n++] = l;
               }
               part[k] += d;
            }
         }
      }
      if (n == 0) {
         return false;
      }
      // how high the land lies overall here, smoothly
      float near = 0.0F, far = 0.0F;
      for (int j = -1; j <= 2; j++) {
         for (int i = -1; i <= 2; i++) {
            float b = bell(i - gx) * bell(j - gz);
            int at = (oz + j) * WIDE + ox + i;
            near += b * square.near[at];
            far += b * square.far[at];
         }
      }
      float table = ContinentalHydrology.getComplexWaterHeight(cell.waterTable, cell.globalContinentScale, cell.continentSizeModifier) / this.unit;
      float to = own * h;
      for (int k = 0; k < n; k++) {
         Place p = found[k].place;
         float lie = near + p.level * (far - near);
         // on low land the place lies low: the same shape, less of it
         float much = Math.min(1.12F, lie / found[k].full);
         float here = found[k].at(x, z);
         float dx = found[k].at(x + 3.0F, z) - here, dz = found[k].at(x, z + 3.0F) - here;
         float steep = (float)Math.sqrt(dx * dx + dz * dz) / 3.0F * much;
         float v = lie + much * here;
         if (p.rough > 0.0F) {
            // spurs, gullies and broken ground: much of it on slopes, hardly any on plains
            float fine = 9.0F * ridge(x / 61.0F, z / 61.0F, 11) + 5.0F * ridge(x / 27.0F, z / 27.0F, 12) + 2.2F * ridge(x / 12.0F, z / 12.0F, 13) + noise(x / 5.5F, z / 5.5F, 14);
            v += p.rough * fine * (0.05F + Math.min(1.1F, 1.5F * steep));
         }
         if (p.layers > 0.0F) {
            v = layered(v, x, z, p.layers * smooth((steep - 0.16F) / 0.3F));
         }
         // never down to the sea, and no flat floor where that holds it up
         float least = Math.max(0.18F * lie + 3.0F, table + 4.0F);
         v = v > least + 20.0F ? v : least + 20.0F * (float)Math.exp(Math.max(-6.0F, (v - least - 20.0F) / 20.0F));
         to += part[k] * v;
      }
      cell.height = (this.sea + h + w * (to / sum - h)) * this.unit;
      return true;
   }

   /**
    * Rock in beds, hard over soft: on a slope the hard ones stand as cliffs and the soft ones lie back as ledges. The
    * beds are the same height for a long way and no two are as thick or as hard.
    */
   private static float layered(float v, float x, float z, float much) {
      if (much <= 0.0F) {
         return v;
      }
      float tilt = 16.0F * noise(x / 900.0F, z / 900.0F, 21) + 1.8F * noise(x / 23.0F, z / 23.0F, 22);
      float out = 0.0F;
      for (int k = 0; k < 2; k++) {
         // thick beds with thin ones in them
         float thick = k == 0 ? 31.0F : 11.0F;
         float at = (v + tilt) / thick + (k == 0 ? 0.0F : 0.37F);
         int bed = (int)Math.floor(at);
         float f = at - bed;
         float hard = 0.45F + 0.5F * hash(bed, 7, 23 + k);
         float foot = 0.2F + 0.5F * hash(bed, 8, 23 + k), wide = 0.5F * (1.0F - 0.72F * hard);
         float cliff = smooth((f - foot + wide) / (2.0F * wide));
         // the bed's top and bottom keep their heights, so the beds join
         float ends = smooth(Math.min(f, 1.0F - f) / 0.12F);
         out += (cliff - f) * ends * hard * thick * (k == 0 ? 0.8F : 0.55F);
      }
      return v + much * out;
   }

   /** Sharp crests and round hollows, -1 to 1, 0 on average. */
   private static float ridge(float x, float z, int seed) {
      return 0.55F - 2.2F * Math.abs(noise(x, z, seed));
   }

   /** Smooth noise, about -0.7 to 0.7, its grid turned differently for each seed. */
   private static float noise(float x, float z, int seed) {
      float c = SEED[seed * 2], s = SEED[seed * 2 + 1];
      float u = x * c + z * s + seed * 17.3F, v = z * c - x * s - seed * 9.1F;
      int ix = (int)Math.floor(u), iz = (int)Math.floor(v);
      float fx = u - ix, fz = v - iz;
      float wx = fx * fx * fx * (fx * (fx * 6.0F - 15.0F) + 10.0F), wz = fz * fz * fz * (fz * (fz * 6.0F - 15.0F) + 10.0F);
      float a = slope(ix, iz, fx, fz, seed), b = slope(ix + 1, iz, fx - 1.0F, fz, seed);
      float d = slope(ix, iz + 1, fx, fz - 1.0F, seed), e = slope(ix + 1, iz + 1, fx - 1.0F, fz - 1.0F, seed);
      return a + (b - a) * wx + (d + (e - d) * wx - a - (b - a) * wx) * wz;
   }

   private static final float[] TURN = new float[512];
   private static final float[] SEED = new float[64];

   static {
      for (int i = 0; i < 32; i++) {
         SEED[i * 2] = (float)Math.cos(i * 1.13);
         SEED[i * 2 + 1] = (float)Math.sin(i * 1.13);
      }
      for (int i = 0; i < 256; i++) {
         TURN[i * 2] = (float)Math.cos(i * Math.PI / 128.0);
         TURN[i * 2 + 1] = (float)Math.sin(i * Math.PI / 128.0);
      }
   }

   private static float slope(int x, int z, float dx, float dz, int seed) {
      int i = (int)(hash(x, z, seed) * 256.0F) & 255;
      return TURN[i * 2] * dx + TURN[i * 2 + 1] * dz;
   }

   private static float hash(int x, int z, int seed) {
      int h = x * 374761393 + z * 668265263 + seed * 1274126177;
      h = (h ^ h >>> 13) * 1274126177;
      h ^= h >>> 16;
      return (h & 0xFFFFFF) / (float)0x1000000;
   }

   private static float bell(float d) {
      d = Math.abs(d);
      return d < 1.0F ? (4.0F - 6.0F * d * d + 3.0F * d * d * d) / 6.0F : d < 2.0F ? (2.0F - d) * (2.0F - d) * (2.0F - d) / 6.0F : 0.0F;
   }

   private static float smooth(float v) {
      v = Math.max(0.0F, Math.min(1.0F, v));
      return v * v * (3.0F - 2.0F * v);
   }
}
