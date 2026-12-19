package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import java.util.Arrays;

/** Erosion of a tile by running water, by single drops and by slopes giving way. */
public final class FilterErosion {
   private FilterErosion() {
   }

   /** Material slides off slopes steeper than the given gradient until they rest. */
   /**
    * Carves valleys the way running water does: every cell passes its water to its lowest neighbour, water is
    * gathered for a number of steps (so streams join into bigger ones), and each cell is cut down towards the cell
    * it drains to by an amount that grows with the water passing through. hierarchy sets how much more the big
    * streams cut than the small ones; widen lets valley sides slump back; fill settles material in hollows and flats.
    */
   /**
    * How water shapes the land, for every erosion filter. Rain falls everywhere; each spot hands its water on to all the
    * lower ground around it, the steeper ways getting more (more of it to the steepest the higher the hierarchy), so
    * it gathers into smooth branching streams rather than lines on the block grid. A stream cuts in proportion to the
    * water it carries and how steeply it falls (stream power), so hollows and gullies are cut while ridges and level
    * ground are left alone. What it cuts travels on downstream and is laid down where the stream can no longer carry
    * it: at the foot of a slope, where a valley opens out, in a hollow, filling it towards the ground around it and no
    * higher. "fill" is the share that stays in the area (the rest is carried right away); what runs into a river, a
    * lake or the sea goes with the water. The change is softened over "widen" and laid over the land.
    * At full resolution the water runs over the land before the filters, on a world-aligned grid four blocks apart that
    * reaches 256 blocks past the tile, so streams can be long and neighbouring tiles see the same ones; on
    * the coarser levels it runs on the level's own grid, which reaches well past the tile already.
    */
   static void drainage(Work w, float s, int passes, float downcut, float hierarchy, float widen, float fill) {
      // whatever a filter's settings work out to, the model keeps to sane bounds
      passes = Math.max(1, Math.min(60, passes));
      downcut = downcut == downcut ? Math.max(0.0F, Math.min(4.5F, downcut)) : 0.0F;
      hierarchy = hierarchy == hierarchy ? Math.max(0.2F, Math.min(1.8F, hierarchy)) : 1.0F;
      widen = widen == widen ? Math.max(0.0F, Math.min(3.0F, widen)) : 0.0F;
      fill = fill == fill ? Math.max(0.0F, Math.min(1.0F, fill)) : 0.0F;
      long began = System.nanoTime();
      int n = w.n;
      boolean coarse = w.cells == null;
      // at full resolution the water runs on a grid four blocks apart: its streams are laid over the blocks smoothly
      // anyway, and a finer grid cost each tile too many lookups of the raw land when the world is busy generating
      int gs = coarse ? Math.round(w.cs) : 4;
      int fn;
      int fx0 = 0;
      int fz0 = 0;
      if (coarse) {
         fn = n;
      } else {
         int mb = FLOW_MARGIN;
         fx0 = Math.floorDiv(w.x0 - mb, gs);
         fz0 = Math.floorDiv(w.z0 - mb, gs);
         fn = (n + 2 * mb) / gs + 3;
      }

      int size = fn * fn;
      if (w.flowH == null || w.flowH.length != size) {
         w.flowH = new float[size];
         w.flowA = new float[size];
         w.flowQ = new float[size];
         w.flowD = new float[size];
         w.flowT = new float[size];
         w.flowB = new float[size];
         w.flowOrder = new long[size];
      }

      float[] hr = w.flowH;
      float[] water = w.flowA;
      float[] load = w.flowQ;
      float[] dz = w.flowD;
      float[] total = w.flowT;
      float[] tmp = w.flowB;
      long[] order = w.flowOrder;
      float sea = w.sea * (coarse ? 1.0F : 1.0F);
      // the raw land under a tile is the same for every erosion filter of it: looked up once and kept
      boolean same = !coarse && w.flowRaw != null && w.flowRaw.length == size && w.flowRawX == fx0 && w.flowRawZ == fz0 && w.flowRawSrc == w.src;
      if (!coarse && !same) {
         if (w.flowRaw == null || w.flowRaw.length != size) {
            w.flowRaw = new float[size];
         }

         for (int i = 0; i < size; i++) {
            w.flowRaw[i] = rawAt(w.src, (fx0 + i % fn) * gs, (fz0 + i / fn) * gs) / w.unit;
         }

         w.flowRawX = fx0;
         w.flowRawZ = fz0;
         w.flowRawSrc = w.src;
      }

      for (int i = 0; i < size; i++) {
         hr[i] = coarse ? w.sea + (w.h[i] - w.sea) * w.vs : w.flowRaw[i];
         total[i] = 0.0F;
      }

      trace("grid land", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, hr);

      // a faint unevenness, the same wherever it is worked out, for streams to start from: on perfectly smooth ground
      // water spreads in sheets and never gathers into gullies
      float[] rough = new float[size];
      for (int i = 0; i < size; i++) {
         float wxp = (float)(((coarse ? w.x0 : fx0) + i % fn) * gs);
         float wzp = (float)(((coarse ? w.z0 : fz0) + i / fn) * gs);
         rough[i] = (perlinAt(w, wxp / 7.0F, wzp / 7.0F, 911) - 0.5F) * 0.8F + (perlinAt(w, wxp / 3.0F, wzp / 3.0F, 913) - 0.5F) * 0.3F;
         hr[i] += rough[i];
      }

      float cut = Math.max(0.0F, downcut) * (0.3F + 1.4F * w.a);
      // the spread exponent, in half steps so a weight is a few multiplications and at most one square root
      float p = Math.round((1.2F + 1.8F * Math.max(0.2F, hierarchy)) * 2.0F) / 2.0F;
      int pWhole = (int)p;
      boolean pHalf = p - (float)pWhole > 0.25F;
      float m = 0.35F + 0.2F * Math.min(1.8F, Math.max(0.2F, hierarchy));
      float soft = Math.max(0.0F, widen) * 2.0F * w.b;
      int radius = Math.min(6, 1 + Math.round(soft * 1.5F));
      float keep = clamp01(fill);
      // many short rounds, the water run again over the land each round has cut: a groove a little deeper than its
      // neighbours draws more water and cuts deeper still, which is how gullies branch and grow
      int rounds = Math.min(6, 3 + passes / 4);
      // how deep a strong stream cuts in all, in blocks
      float depth = cut * 12.0F * (float)Math.sqrt((double)Math.max(1, passes) / 4.0) / (float)rounds;
      // the ground that drains to a spot before its water starts to cut (square blocks): about 25 of the level's own
      // cells, so the fine level cuts rills and each coarser level valleys in proportion to its cells
      float area0 = 25.0F * (float)(gs * gs);
      // At full resolution a tile sees 256 blocks past its edge, and catchments run further than that: water is passed
      // on a little less with every step downstream, so what reaches a spot comes from within about a hundred blocks
      // (to a hundredth) and two neighbouring tiles count the same water at their shared edge. The coarse levels see
      // far enough to count it all.
      float onward = coarse ? 1.0F : (float)Math.pow(0.01, (double)gs / 96.0);
      float maxCut = depth * (float)rounds;
      int[] off = {-1, 1, -fn, fn, -fn - 1, -fn + 1, fn - 1, fn + 1};
      float[] dist = {1.0F, 1.0F, 1.0F, 1.0F, 1.4142F, 1.4142F, 1.4142F, 1.4142F};
      float[] wt = new float[8];

      for (int round = 0; round < rounds; round++) {
         if (round > 0 && System.nanoTime() - began > 1_500_000_000L) {
            // a run that takes this long keeps what it has done
            break;
         }

         float[] sf = spill(w, hr, fn, w.sea + 0.5F, gs, coarse);
         for (int i = 0; i < size; i++) {
            // highest first; heights here are above zero, so their bits sort as they do
            order[i] = (long)(Integer.MAX_VALUE - Float.floatToIntBits(Math.max(0.0F, sf[i]))) << 32 | (long)i;
            water[i] = 1.0F;
            load[i] = 0.0F;
            dz[i] = 0.0F;
         }

         Arrays.sort(order);

         for (int q = 0; q < size; q++) {
            int i = (int)order[q];
            int x = i % fn;
            int z = i / fn;
            if (x == 0 || z == 0 || x == fn - 1 || z == fn - 1) {
               continue;
            }

            float ground = hr[i];
            if (ground <= w.sea + 0.5F) {
               // a river, a lake or the sea takes what reaches it
               continue;
            }

            // water runs over the spill surface: across a filled hollow at its rim's level, along a flat towards its way out
            float here = sf[i];

            float sum = 0.0F;
            float steepest = 0.0F;
            float lowest = Float.MAX_VALUE;
            float around = 0.0F;
            for (int k = 0; k < 8; k++) {
               float other = sf[i + off[k]];
               around += hr[i + off[k]];
               lowest = Math.min(lowest, hr[i + off[k]]);
               float drop = (here - other) / dist[k];
               if (drop > 0.0F) {
                  float v = pHalf ? (float)Math.sqrt((double)drop) : 1.0F;
                  for (int e = 0; e < pWhole; e++) {
                     v *= drop;
                  }

                  wt[k] = v;
                  sum += wt[k];
                  steepest = Math.max(steepest, drop / (float)gs);
               } else {
                  wt[k] = 0.0F;
               }
            }

            around /= 8.0F;
            float flow = (float)Math.pow((double)(water[i] * (float)(gs * gs) / area0), (double)m);
            flow = Math.min(6.0F, flow);
            // on gentle ground (below about 8 degrees) a stream wanders instead of cutting in
            float power = flow * Math.min(steepest, 1.2F) * step(steepest, 0.03F, 0.14F);
            float capacity = depth * power * 2.0F;
            if (load[i] > capacity || sum <= 0.0F) {
               // more than the stream can carry: some of it settles, filling the low ground towards what is around it
               float room = Math.max(0.0F, Math.max(around, here) - ground) + 0.3F;
               float laid = Math.min(room, sum <= 0.0F ? load[i] : (load[i] - capacity) * 0.5F);
               dz[i] += laid;
               load[i] -= laid;
            } else {
               // cut; a whole stream is lowered together, so a share of its power may go below the next spot down
               // (the softening and the pit check keep that from leaving holes)
               float bite = Math.min(depth * power, capacity - load[i]);
               bite = Math.min(bite, Math.max(Math.max(0.0F, ground - lowest) * 0.8F, depth * power * 0.35F));
               // and in all, no deeper than a strong stream of this filter cuts
               bite = Math.min(bite, Math.max(0.0F, maxCut + total[i] + dz[i]));
               dz[i] -= bite;
               load[i] += bite * keep;
            }

            if (sum > 0.0F) {
               for (int k = 0; k < 8; k++) {
                  if (wt[k] > 0.0F) {
                     float share = wt[k] / sum;
                     water[i + off[k]] += water[i] * share * onward;
                     load[i + off[k]] += load[i] * share;
                  }
               }
            }
         }

         trace("round " + round + " water", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, water);
         trace("round " + round + " surface", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, sf);
         trace("round " + round + " load", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, load);
         trace("round " + round + " change", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, dz);
         // softened: the cut is a smooth trough and what was laid down a smooth spread, never single-cell steps
         for (int pass = 0; pass < 2; pass++) {
            float[] src = pass == 0 ? dz : tmp;
            float[] dst = pass == 0 ? tmp : dz;
            for (int z = 0; z < fn; z++) {
               for (int x = 0; x < fn; x++) {
                  float sm = 0.0F;
                  float ws = 0.0F;
                  for (int d = -radius; d <= radius; d++) {
                     int xx = pass == 0 ? x + d : x;
                     int zz = pass == 0 ? z : z + d;
                     if (xx >= 0 && zz >= 0 && xx < fn && zz < fn) {
                        float k = (float)(radius + 1 - Math.abs(d));
                        sm += src[zz * fn + xx] * k;
                        ws += k;
                     }
                  }

                  dst[z * fn + x] = sm / ws;
               }
            }
         }

         for (int i = 0; i < size; i++) {
            hr[i] += dz[i];
            total[i] += dz[i];
         }
      }

      trace("total", coarse ? w.x0 : fx0, coarse ? w.z0 : fz0, fn, gs, total);
      trace("land before", w.x0, w.z0, n, 1, w.h);
      trace("mask", w.x0, w.z0, n, 1, w.mask);
      // laid over the land, where the filter may act
      for (int i = 0; i < n * n; i++) {
         float d;
         if (coarse) {
            d = total[i] / w.vs;
         } else {
            float gx = ((float)(w.x0 + i % n) / (float)gs) - (float)fx0;
            float gz = ((float)(w.z0 + i / n) / (float)gs) - (float)fz0;
            d = bilinear(total, fn, gx, gz);
         }

         float mk = Math.min(1.0F, w.mask[i] * s);
         if (mk > 0.0F && d == d) {
            float put = d * mk;
            w.h[i] += put;
            if (put > 0.0F) {
               w.sed[i] += put;
            } else {
               w.ero[i] -= put;
            }

            if (BALANCE != null) {
               BALANCE[put > 0.0F ? 1 : 0] += (double)Math.abs(put);
            }
         }
      }
   }

   /** How far past a tile (blocks) full-detail erosion water runs over the land, so neighbouring tiles see the same streams. */
   static final int FLOW_MARGIN = 256;

   /**
    * The surface water actually runs over. Every spot starts a few blocks above the ground and sinks, again and again, to
    * a hair above its lowest neighbour, never below the ground itself (Planchon and Darboux's depression filling): a
    * hollow comes out filled to the level of its rim, the water crossing it and spilling on over its lowest point, and
    * a flat tilts towards its edge instead of leaving the water nowhere to go. Real water does both; on the bare ground
    * every dip and flat stopped a stream dead and broke the drainage into short pieces. It runs a fixed number of
    * steps, each looking only at a spot's neighbours, so a spot's surface depends only on the land within that many
    * cells: two neighbouring tiles see the same land there and agree on it (a flood from the grid's edge would not,
    * each tile's edge lying elsewhere). Hollows deeper than the cap or wider than the reach stay as they are: ponds
    * and lakes, where water does stop. outlet: ground at or below this takes the water (NaN: the bare ground is
    * returned, nothing filled).
    */
   static float[] spill(Work w, float[] hr, int fn, float outlet, int gs, boolean coarse) {
      int size = fn * fn;
      if (w.flowF == null || w.flowF.length != size) {
         w.flowF = new float[size];
         w.flowG = new float[size];
         w.flowF2 = new float[size];
      }
      float[] f = w.flowF;
      if (outlet != outlet) {
         System.arraycopy(hr, 0, f, 0, size);
         return f;
      }
      // how deep a hollow may be filled (blocks)
      final float cap = 3.0F + 0.5F * (float)gs;
      // how many cells away a hollow's way out may lie. Further finds more ways out, but past this two neighbouring
      // tiles stop seeing the same land around a spot and disagree along their shared edge (tested: at full detail 36
      // is safe with the water seeing 256 blocks past the tile, 24 was not with 160; on the coarse grids, whose water
      // is not faded downstream, 16 disagreed once while 8, 12 and 20 did not)
      int steps = coarse ? 12 : 36;
      fillFrom(hr, fn, outlet, cap, f, w.flowG, steps);
      // Where a spot found no way out within reach, its surface is only the starting height sunk towards its lowest
      // neighbour, a cone over the whole flat that would draw the water to one point along eight straight lines (a star).
      // Run from a block higher, a spot with a real way out comes out the same and one without does not: those keep
      // their bare ground, where water stops as it did before (a pond).
      fillFrom(hr, fn, outlet, cap + 1.0F, w.flowF2, w.flowG, steps);
      for (int i = 0; i < size; i++) {
         if (w.flowF2[i] - f[i] > 0.5F) {
            f[i] = hr[i];
         }
      }
      return f;
   }

   static void fillFrom(float[] hr, int fn, float outlet, float cap, float[] f, float[] g, int steps) {
      int size = fn * fn;
      // the tilt per cell on flats and across filled hollows: enough to give the water a way, too little to see
      final float eps = 0.002F;
      final float epsD = eps * 1.4142F;
      for (int i = 0; i < size; i++) {
         int x = i % fn;
         int z = i / fn;
         boolean out = x == 0 || z == 0 || x == fn - 1 || z == fn - 1 || hr[i] <= outlet;
         f[i] = out ? hr[i] : hr[i] + cap;
      }
      for (int step = 0; step < steps; step++) {
         boolean moved = false;
         for (int z = 0; z < fn; z++) {
            for (int x = 0; x < fn; x++) {
               int i = z * fn + x;
               float v = f[i];
               if (x == 0 || z == 0 || x == fn - 1 || z == fn - 1 || v <= hr[i]) {
                  g[i] = v;
                  continue;
               }
               float lo = Math.min(Math.min(f[i - 1], f[i + 1]), Math.min(f[i - fn], f[i + fn])) + eps;
               lo = Math.min(lo, Math.min(Math.min(f[i - fn - 1], f[i - fn + 1]), Math.min(f[i + fn - 1], f[i + fn + 1])) + epsD);
               float nv = Math.max(hr[i], Math.min(v, lo));
               g[i] = nv;
               moved |= nv != v;
            }
         }
         System.arraycopy(g, 0, f, 0, size);
         if (!moved) {
            break;
         }
      }
   }

   static void thermal(Work w, float s, float maxSlope, int iterations, boolean sediment) {
      maxSlope *= w.cs / w.vs;
      if (w.cs == 1.0F) {
         // each pass reaches one block further; past the tile's border neighbouring tiles would stop agreeing
         iterations = Math.min(iterations, 14);
      }
      int n = w.n;
      float[] h = w.h;
      float[] d = w.tmp;
      int[] off = {-1, 1, -n, n, -n - 1, -n + 1, n - 1, n + 1};
      float[] dist = {1.0F, 1.0F, 1.0F, 1.0F, 1.4142F, 1.4142F, 1.4142F, 1.4142F};

      for (int it = 0; it < iterations; it++) {
         Arrays.fill(d, 0, h.length, 0.0F);

         for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
               int i = z * n + x;
               float m = w.mask[i] * s;
               if (m > 0.0F) {
                  float total = 0.0F;
                  float worst = 0.0F;

                  for (int k = 0; k < 8; k++) {
                     float over = h[i] - h[i + off[k]] - maxSlope * dist[k];
                     if (over > 0.0F) {
                        total += over;
                        worst = Math.max(worst, over);
                     }
                  }

                  if (total > 0.0F) {
                     float move = worst * 0.5F * Math.min(1.0F, m);
                     d[i] -= move;

                     for (int k = 0; k < 8; k++) {
                        float over = h[i] - h[i + off[k]] - maxSlope * dist[k];
                        if (over > 0.0F) {
                           d[i + off[k]] += move * over / total;
                        }
                     }
                  }
               }
            }
         }

         for (int i = 0; i < h.length; i++) {
            if (d[i] != 0.0F) {
               float change = d[i] > 0.0F ? d[i] * Math.min(1.0F, w.mask[i] * 4.0F + 0.25F) : d[i];
               h[i] += change;
               if (change > 0.0F && sediment) {
                  w.sed[i] += change;
               } else if (change < 0.0F) {
                  w.ero[i] -= change;
               }
            }
         }
      }
   }

   /**
    * Rain drops that run downhill, cut where they speed up and lay their load down where they slow. Material moves
    * downstream and is laid where the stream loses its power to carry it: the foot of a slope, where a channel opens out
    * onto flatter ground, a hollow. It is spread over the drop's width, then settles to the angle loose ground rests at,
    * so fans and valley floors build up instead of one-block heaps. A drop that runs into water loses its load to it.
    * Drops start on world-aligned cells, so neighbouring tiles start the same ones; on the coarser levels they live long
    * enough to carry material a long way, at full resolution they must stay inside the tile's border.
    */
   static void droplets(Work w, float s, int perChunk, int lifetime, int radius, float inertia, float capacity, float erodeRate, float depositRate) {
      int n = w.n;
      float[] h = w.h;
      erodeRate *= 0.3F + 1.4F * w.a;
      radius = Math.max(1, Math.min(5, radius + Math.round((w.b - 0.5F) * 4.0F)));
      int reach = radius;
      boolean coarse = w.cells == null;
      // a drop must stay where neighbouring tiles see the same land: the one-chunk border at full resolution, the
      // coarse grid's margin otherwise
      lifetime = coarse ? Math.max(1, Math.min(lifetime * 2, MARGIN - reach - 6)) : Math.min(lifetime, 15 - reach);
      int[] bo = new int[(2 * reach + 1) * (2 * reach + 1)];
      float[] bw = new float[bo.length];
      int bc = 0;
      float bsum = 0.0F;

      for (int dz = -reach; dz <= reach; dz++) {
         for (int dx = -reach; dx <= reach; dx++) {
            float dd = (float)Math.sqrt((double)(dx * dx + dz * dz));
            if (dd <= (float)reach) {
               bo[bc] = dz * n + dx;
               bw[bc] = 1.0F - dd / (float)(reach + 1);
               bsum += bw[bc];
               bc++;
            }
         }
      }

      if (w.dropDep == null || w.dropDep.length != h.length) {
         w.dropDep = new float[h.length];
      }

      float[] dep = w.dropDep;
      Arrays.fill(dep, 0.0F);
      float lo = (float)(reach + 1);
      float hi = (float)(n - reach - 2);
      // steeper than this a wall gives a drop no more power: a cliff or a river's bank must not be gouged out in one go
      float steepest = 1.5F;
      float maxCut = 0.5F;
      float perCell = (float)perChunk / 256.0F;
      int tries = (int)Math.ceil((double)perCell);

      for (int sz = 1; sz < n - 1; sz++) {
         for (int sx = 1; sx < n - 1; sx++) {
            for (int k = 0; k < tries; k++) {
               long r = mix(((long)(w.x0 + sx) * 341873128712L + (long)(w.z0 + sz) * 132897987541L) ^ (long)(w.seed + w.salt) * 0x9E3779B97F4A7C15L ^ (long)k * 0xC2B2AE3D27D4EB4FL);
               if ((float)(r >>> 40) / 16777216.0F >= perCell - (float)k) {
                  continue;
               }

               float px = (float)sx + (float)(r & 255L) / 256.0F;
               float pz = (float)sz + (float)(r >>> 8 & 255L) / 256.0F;
               float dirX = 0.0F;
               float dirZ = 0.0F;
               float speed = 1.0F;
               float water = 1.0F;
               float load = 0.0F;

               for (int life = 0; life < lifetime; life++) {
                  if (px < lo || pz < lo || px >= hi || pz >= hi) {
                     break;
                  }

                  int ix = (int)px;
                  int iz = (int)pz;
                  int i = iz * n + ix;
                  float fx = px - (float)ix;
                  float fz = pz - (float)iz;
                  float gx = (h[i + 1] - h[i]) * (1.0F - fz) + (h[i + n + 1] - h[i + n]) * fz;
                  float gz = (h[i + n] - h[i]) * (1.0F - fx) + (h[i + n + 1] - h[i + 1]) * fx;
                  float here = h[i] * (1.0F - fx) * (1.0F - fz) + h[i + 1] * fx * (1.0F - fz) + h[i + n] * (1.0F - fx) * fz + h[i + n + 1] * fx * fz;
                  dirX = dirX * inertia - gx * (1.0F - inertia);
                  dirZ = dirZ * inertia - gz * (1.0F - inertia);
                  float len = (float)Math.sqrt((double)(dirX * dirX + dirZ * dirZ));
                  if (len < 1.0E-5F) {
                     break;
                  }

                  dirX /= len;
                  dirZ /= len;
                  px += dirX;
                  pz += dirZ;
                  if (px < lo || pz < lo || px >= hi || pz >= hi) {
                     break;
                  }

                  int jx = (int)px;
                  int jz = (int)pz;
                  int j = jz * n + jx;
                  float qx = px - (float)jx;
                  float qz = pz - (float)jz;
                  float there = h[j] * (1.0F - qx) * (1.0F - qz) + h[j + 1] * qx * (1.0F - qz) + h[j + n] * (1.0F - qx) * qz + h[j + n + 1] * qx * qz;
                  if (there <= w.sea + 0.5F) {
                     // into a river, a lake or the sea: what it carried goes with the water
                     break;
                  }

                  float drop = there - here;
                  float cap = Math.max(Math.min(-drop, steepest) * speed * water * capacity, 0.01F);
                  if (load > cap || drop > 0.0F) {
                     // uphill it fills the hollow it sits in, no higher than the ground ahead; else it sheds what it cannot carry
                     float amount = drop > 0.0F ? Math.min(drop * 0.9F, load) : (load - cap) * depositRate;
                     load -= amount;

                     for (int b = 0; b < bc; b++) {
                        int t = i + bo[b];
                        float put = amount * bw[b] / bsum * Math.min(1.0F, w.mask[t] * s);
                        h[t] += put;
                        dep[t] += put;
                        w.sed[t] += put;
                     }
                  } else {
                     float amount = Math.min(Math.min((cap - load) * erodeRate, -drop), maxCut);

                     for (int b = 0; b < bc; b++) {
                        int t = i + bo[b];
                        float take = amount * bw[b] / bsum * Math.min(1.0F, w.mask[t] * s);
                        h[t] -= take;
                        w.ero[t] += take;
                        load += take;
                     }
                  }

                  speed = Math.min(3.0F, (float)Math.sqrt((double)Math.max(0.0F, speed * speed - Math.max(drop, -steepest) * 0.6F)));
                  water *= 0.985F;
               }
            }
         }
      }

      settle(w, dep);
   }

   /** Loose material that was laid down slides off anything steeper than it can rest at (about 34 degrees). */
   static void settle(Work w, float[] dep) {
      int n = w.n;
      float[] h = w.h;
      float repose = (float)Math.tan(Math.toRadians(34.0)) * w.cs / w.vs;
      int[] off = {-1, 1, -n, n, -n - 1, -n + 1, n - 1, n + 1};
      float[] dist = {1.0F, 1.0F, 1.0F, 1.0F, 1.4142F, 1.4142F, 1.4142F, 1.4142F};

      for (int it = 0; it < 4; it++) {
         for (int z = 1; z < n - 1; z++) {
            for (int x = 1; x < n - 1; x++) {
               int i = z * n + x;
               if (dep[i] <= 1.0E-4F) {
                  continue;
               }

               int low = -1;
               float worst = 0.0F;
               for (int k = 0; k < 8; k++) {
                  float over = h[i] - h[i + off[k]] - repose * dist[k];
                  if (over > worst) {
                     worst = over;
                     low = i + off[k];
                  }
               }

               if (low >= 0) {
                  float move = Math.min(dep[i], worst * 0.5F);
                  h[i] -= move;
                  dep[i] -= move;
                  w.sed[i] -= move;
                  h[low] += move;
                  dep[low] += move;
                  w.sed[low] += move;
               }
            }
         }
      }
   }
}
