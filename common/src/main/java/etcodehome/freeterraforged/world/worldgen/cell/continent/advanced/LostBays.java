package etcodehome.freeterraforged.world.worldgen.cell.continent.advanced;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The noise that cuts bays into a continent's coast also acts far inland, and there it sank pits down to the ocean's
 * floor among mountains: a bay with no sea to it. Such hollows are found as water would find them (by the lowest way out
 * to the open sea), and there, and for a little way round, the continent has the value it would have had without that
 * noise, so that no trace of them is left. Coasts, bays and islands that do meet the sea are left exactly as they are.
 */
final class LostBays {
   interface Value {
      float at(float x, float z);
   }

   private static final int CELL = 32;
   private static final int SIDE = 32;
   /** So many cells of joined water are the open sea: some 2.7 million square blocks. */
   private static final int OPEN = 2600;
   private static final float NONE = -1.0F;

   private final Value value;
   /** Below this it is water, and up to this a hollow is filled at most: from here on the land stands at its full height. */
   private final float beach;
   private final float full;
   private final ConcurrentHashMap<Long, float[]> values = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, Boolean> open = new ConcurrentHashMap<>();
   private final ConcurrentHashMap<Long, Float> levels = new ConcurrentHashMap<>();

   LostBays(Value value, float beach, float full) {
      this.value = value;
      this.beach = beach;
      this.full = full;
   }

   private static long key(int x, int z) {
      return (long)x << 32 ^ (long)z & 0xFFFFFFFFL;
   }

   private float cell(int x, int z) {
      int sx = Math.floorDiv(x, SIDE), sz = Math.floorDiv(z, SIDE);
      float[] square = this.values.get(key(sx, sz));
      if (square == null) {
         square = new float[SIDE * SIDE];
         for (int i = 0; i < square.length; i++) {
            square[i] = this.value.at((sx * SIDE + i % SIDE) * CELL, (sz * SIDE + i / SIDE) * CELL);
         }
         if (this.values.size() > 8192) {
            this.values.clear();
         }
         this.values.put(key(sx, sz), square);
      }
      return square[Math.floorMod(z, SIDE) * SIDE + Math.floorMod(x, SIDE)];
   }

   /** Whether a cell of water belongs to the open sea. */
   private boolean open(int x, int z) {
      Boolean known = this.open.get(key(x, z));
      if (known != null) {
         return known;
      }
      LongOpenHashSet seen = new LongOpenHashSet();
      LongArrayList cells = new LongArrayList();
      seen.add(key(x, z));
      cells.add(key(x, z));
      boolean sea = false;
      for (int i = 0; i < cells.size() && !sea; i++) {
         int cx = (int)(cells.getLong(i) >> 32), cz = (int)cells.getLong(i);
         for (int k = 0; k < 4 && !sea; k++) {
            int nx = cx + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = cz + (k == 2 ? 1 : k == 3 ? -1 : 0);
            if (seen.add(key(nx, nz)) && this.cell(nx, nz) < this.beach) {
               cells.add(key(nx, nz));
               sea = cells.size() >= OPEN || Boolean.TRUE.equals(this.open.get(key(nx, nz)));
            }
         }
      }
      if (this.open.size() > 1 << 20) {
         this.open.clear();
      }
      for (int i = 0; i < cells.size(); i++) {
         this.open.put(cells.getLong(i), sea);
      }
      return sea;
   }

   private record Step(float value, int x, int z) {
   }

   /** How high the lowest way from a cell to the open sea climbs, at most full; NONE where the cell itself is the highest of it. */
   private float level(int x, int z) {
      float here = this.cell(x, z);
      if (here >= this.full) {
         return NONE;
      }
      Float known = this.levels.get(key(x, z));
      if (known != null) {
         return known;
      }
      PriorityQueue<Step> edge = new PriorityQueue<>((a, b) -> Float.compare(a.value, b.value));
      LongOpenHashSet seen = new LongOpenHashSet();
      LongArrayList inside = new LongArrayList();
      edge.add(new Step(here, x, z));
      seen.add(key(x, z));
      float level = here;
      int hollow = 0;
      while (!edge.isEmpty()) {
         Step s = edge.poll();
         if (s.value > level) {
            // what was walked over so far lies below this climb; what comes after may lie beyond it
            level = s.value;
            hollow = inside.size();
            if (level >= this.full) {
               level = this.full;
               break;
            }
         }
         if (s.value < this.beach && this.open(s.x, s.z)) {
            break;
         }
         inside.add(key(s.x, s.z));
         for (int k = 0; k < 4; k++) {
            int nx = s.x + (k == 0 ? 1 : k == 1 ? -1 : 0), nz = s.z + (k == 2 ? 1 : k == 3 ? -1 : 0);
            if (seen.add(key(nx, nz))) {
               edge.add(new Step(this.cell(nx, nz), nx, nz));
            }
         }
      }
      if (this.levels.size() > 1 << 20) {
         this.levels.clear();
      }
      // all that was walked over before the last climb lies in the same hollow
      for (int i = 0; i < hollow; i++) {
         int cx = (int)(inside.getLong(i) >> 32), cz = (int)inside.getLong(i);
         if (this.cell(cx, cz) < level - 0.004F) {
            this.levels.put(inside.getLong(i), level);
         }
      }
      float found = here < level - 0.004F ? level : NONE;
      this.levels.put(key(x, z), found);
      return found;
   }

   /** How deep below its way out a hollow must lie to count: shallower dips are part of the land. */
   private static final float DEEP = 0.06F;
   private static final int FAR = 8;
   private static final float[] CLEAR = {};
   private final ConcurrentHashMap<Long, float[]> shares = new ConcurrentHashMap<>();

   private boolean hollow(int x, int z) {
      float level = this.level(x, z);
      return level != NONE && level - this.cell(x, z) >= DEEP;
   }

   /** How far each cell of a square (one more on two sides) is to be given back its land, 0 to 1; CLEAR: none of them. */
   private float[] share(int sx, int sz) {
      float[] known = this.shares.get(key(sx, sz));
      if (known != null) {
         return known;
      }
      int n = SIDE + 1 + 2 * FAR, x0 = sx * SIDE - FAR, z0 = sz * SIDE - FAR;
      byte[] kind = new byte[n * n];
      boolean any = false;
      for (int i = 0; i < kind.length; i++) {
         int x = x0 + i % n, z = z0 + i / n;
         float v = this.cell(x, z);
         if (v < this.beach && this.open(x, z)) {
            kind[i] = 2;
         } else if (v < this.full && this.hollow(x, z)) {
            kind[i] = 1;
            any = true;
         }
      }
      float[] out = CLEAR;
      if (any) {
         out = new float[(SIDE + 1) * (SIDE + 1)];
         for (int i = 0; i < out.length; i++) {
            int cx = i % (SIDE + 1) + FAR, cz = i / (SIDE + 1) + FAR;
            float near = 1.0E9F, sea = 1.0E9F;
            for (int dz = -FAR; dz <= FAR; dz++) {
               for (int dx = -FAR; dx <= FAR; dx++) {
                  byte k = kind[(cz + dz) * n + cx + dx];
                  if (k != 0) {
                     float d = dx * dx + dz * dz;
                     if (k == 1) {
                        near = Math.min(near, d);
                     } else {
                        sea = Math.min(sea, d);
                     }
                  }
               }
            }
            // whole in the hollow and over its walls, gone some 250 blocks from it, and never at the sea's edge
            out[i] = smooth(1.0F - ((float)Math.sqrt(near) - 2.5F) / (FAR - 2.5F)) * smooth(((float)Math.sqrt(sea) - 1.0F) / 3.5F);
         }
      }
      if (this.shares.size() > 8192) {
         this.shares.clear();
      }
      this.shares.put(key(sx, sz), out);
      return out;
   }

   private static float smooth(float v) {
      v = Math.max(0.0F, Math.min(1.0F, v));
      return v * v * (3.0F - 2.0F * v);
   }

   /** The continent's value at a point, given what the coast's noise made of it and what it was before. */
   float fill(float x, float z, float made, float plain) {
      if (plain <= made) {
         return made;
      }
      float gx = x / CELL, gz = z / CELL;
      int cx = (int)Math.floor(gx), cz = (int)Math.floor(gz);
      float[] share = this.share(Math.floorDiv(cx, SIDE), Math.floorDiv(cz, SIDE));
      if (share == CLEAR) {
         return made;
      }
      int i = Math.floorMod(cz, SIDE) * (SIDE + 1) + Math.floorMod(cx, SIDE);
      float fx = gx - cx, fz = gz - cz;
      float a = share[i] + (share[i + 1] - share[i]) * fx, b = share[i + SIDE + 1] + (share[i + SIDE + 2] - share[i + SIDE + 1]) * fx;
      return made + (plain - made) * (a + (b - a) * fz);
   }
}
