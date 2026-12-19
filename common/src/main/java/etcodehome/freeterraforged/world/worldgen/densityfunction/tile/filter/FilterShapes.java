package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Blurs, medians, edges, terraces and the other shapes filters are put together from. */
public final class FilterShapes {
   private FilterShapes() {
   }

   /**
    * Rock banding: several sets of lines laid over a plane that can lie flat (lines across the map), stand upright
    * (lines by height, as beds of rock show on a slope) or anything between. Each line is a band that stands a little
    * proud of the ground; each further pass is finer and weaker.
    */
   static void strataLines(Work w, float[] dst) {
      int n = w.n;
      float spacing = w.p(Kind.STRATA, "spacing") * w.cs;
      double direction = Math.toRadians((double)w.p(Kind.STRATA, "direction"));
      double tilt = Math.toRadians((double)w.p(Kind.STRATA, "tilt"));
      float widthMin = w.p(Kind.STRATA, "width_min") / 100.0F;
      float widthMax = Math.max(widthMin, w.p(Kind.STRATA, "width_max") / 100.0F);
      double rotation = Math.toRadians((double)w.p(Kind.STRATA, "rotation"));
      int iterations = Math.round(w.p(Kind.STRATA, "iterations"));
      int octaves = Math.round(w.p(Kind.STRATA, "octaves"));
      float lacunarity = w.p(Kind.STRATA, "lacunarity");
      float gain = w.p(Kind.STRATA, "gain");
      // heights do not grow with the scale the way distances do: at 4 and 16 block cells the beds are 2 and 4 times thicker, not 4 and 16
      float tall = (float)Math.sqrt((double)w.cs);
      int sets = octaves * iterations;
      float[] ax = new float[sets];
      float[] az = new float[sets];
      float[] ah = new float[sets];
      float[] sp = new float[sets];
      float[] amp = new float[sets];
      float[] off = new float[sets];
      float total = 0.0F;

      for (int o = 0; o < octaves; o++) {
         for (int it = 0; it < iterations; it++) {
            int k = o * iterations + it;
            // every set of lines is turned and tipped a little differently
            double d = direction + rotation * 0.35 * (double)(hashInt(k, w.seed + 71) * 2.0F - 1.0F);
            double t = Math.max(0.0, Math.min(Math.PI / 2.0, tilt + rotation * 0.35 * (double)(hashInt(k, w.seed + 72) * 2.0F - 1.0F)));
            ax[k] = (float)(Math.cos(t) * Math.cos(d));
            az[k] = (float)(Math.cos(t) * Math.sin(d));
            ah[k] = (float)Math.sin(t);
            sp[k] = Math.max(1.5F, spacing / (float)Math.pow((double)lacunarity, (double)o));
            amp[k] = (float)Math.pow((double)gain, (double)o);
            off[k] = hashInt(k, w.seed + 73);
            total += amp[k];
         }
      }

      for (int i = 0; i < w.h.length; i++) {
         float bx = wx(w, (float)(i % n)) * w.cs;
         float bz = wz(w, (float)(i / n)) * w.cs;
         if (w.warpOn && w.cs == 1.0F) {
            // where a swirl twists the land, the lines are twisted with it
            bx += w.warpX[i];
            bz += w.warpZ[i];
         }
         float height = w.h[i] - w.sea;
         // the wobble bends each bed up and down as it runs across the land
         float bend = stepWobble(w, Kind.STRATA, i % n, i / n, spacing / tall);
         float sum = 0.0F;

         for (int k = 0; k < sets; k++) {
            float u = (bx * ax[k] + bz * az[k] + (height + bend) * ah[k] * tall) / sp[k] + off[k];
            float line = (float)Math.floor((double)u);
            float f = u - line;
            float width = widthMin + (widthMax - widthMin) * hashInt((int)line, w.seed + 74 + k);
            float half = width * 0.5F;
            float soft = 0.04F + 0.1F * (1.0F - width);
            float band = step(f, 0.5F - half - soft, 0.5F - half + soft) * (1.0F - step(f, 0.5F + half - soft, 0.5F + half + soft));
            sum += (band - width) * amp[k] * (0.5F + 0.5F * hashInt((int)line, w.seed + 75 + k));
         }

         dst[i] = w.h[i] + sum / total * spacing / tall * 0.5F;
      }
   }

   /** Offsets (unit circle) of the 16 points of the ring {@link #standOut} reads. */
   static final float[] RING_X = new float[16];
   static final float[] RING_Z = new float[16];
   static {
      for (int k = 0; k < 16; k++) {
         RING_X[k] = (float)Math.cos(Math.PI * 2.0 * k / 16.0);
         RING_Z[k] = (float)Math.sin(Math.PI * 2.0 * k / 16.0);
      }
   }

   /**
    * How far ground stands above the higher half of a ring of 16 points r blocks around it. A peak stands above all
    * of them, a ridge line above all but those along it, so both count; the top of a cliff stands no higher than the
    * ground behind it, which is that higher half, so it counts for nothing. Lifted by its height above a blur of the
    * land around, which takes in the cliff's foot, every cliff's edge stood up as a rim. With below=true the same for
    * hollows: how far ground sits beneath the lower half of the ring, as a gully floor does and a cliff's foot not.
    */
   static float standOut(Work w, float[] h, int i, int r, boolean below) {
      int n = w.n;
      int x = i % n;
      int z = i / n;
      float[] v = new float[16];
      for (int k = 0; k < 16; k++) {
         int sx = Math.max(0, Math.min(n - 1, x + Math.round(RING_X[k] * (float)r)));
         int sz = Math.max(0, Math.min(n - 1, z + Math.round(RING_Z[k] * (float)r)));
         v[k] = h[sz * n + sx];
      }
      Arrays.sort(v);
      float m = 0.0F;
      for (int k = 0; k < 8; k++) {
         m += below ? v[k] : v[15 - k];
      }
      m /= 8.0F;
      return Math.max(0.0F, below ? m - h[i] : h[i] - m);
   }

   /** How far the lowest point of a ring r blocks around ground lies below it: large at the top of a cliff or a drop. */
   static float dropBelow(Work w, float[] h, int i, int r) {
      int n = w.n;
      int x = i % n;
      int z = i / n;
      float lo = h[i];
      for (int k = 0; k < 16; k++) {
         int sx = Math.max(0, Math.min(n - 1, x + Math.round(RING_X[k] * (float)r)));
         int sz = Math.max(0, Math.min(n - 1, z + Math.round(RING_Z[k] * (float)r)));
         lo = Math.min(lo, h[sz * n + sx]);
      }
      return h[i] - lo;
   }

   static float standOut(Work w, float[] h, int i, int r) {
      return standOut(w, h, i, r, false);
   }

   /** How far the highest point of a ring r blocks around ground rises above it: large at the foot of a cliff. */
   static float riseAbove(Work w, float[] h, int i, int r) {
      int n = w.n;
      int x = i % n;
      int z = i / n;
      float hi = h[i];
      for (int k = 0; k < 16; k++) {
         int sx = Math.max(0, Math.min(n - 1, x + Math.round(RING_X[k] * (float)r)));
         int sz = Math.max(0, Math.min(n - 1, z + Math.round(RING_Z[k] * (float)r)));
         hi = Math.max(hi, h[sz * n + sx]);
      }
      return hi - h[i];
   }

   /**
    * A sharpening lift (rel: how far ground stands above a blur of the land around it) as it may be applied. On ordinary
    * ground it is rel itself. At the top of a drop (more than 4 blocks within 3, wholly by 12) it is held to how far the
    * ground stands above the higher half of the ring around it, which a cliff's edge does not: the blur takes in the
    * cliff's foot, and lifting by it stood every cliff's top edge up as a rim above the ground behind.
    */
   static float edgeLift(Work w, float[] h, int i, float rel) {
      if (rel <= 0.0F) {
         return 0.0F;
      }
      float edge = clamp01((dropBelow(w, h, i, 3) * w.vs - 4.0F) / 8.0F);
      return edge <= 0.0F ? rel : rel + (Math.min(rel, standOut(w, h, i, 3)) - rel) * edge;
   }

   /** The same below: a cut into ground that lies below a blur of the land, but not along a lone cliff's foot (a moat). */
   static float footCut(Work w, float[] h, int i, float rel) {
      if (rel <= 0.0F) {
         return 0.0F;
      }
      float foot = clamp01((riseAbove(w, h, i, 3) * w.vs - 4.0F) / 8.0F);
      return foot <= 0.0F ? rel : rel + (Math.min(rel, sinkIn(w, h, i, 3)) - rel) * foot;
   }

   static void edges(Work w, float[] out) {
      int n = w.n;

      for (int i = 0; i < n; i++) {
         out[i] = w.h[i];
         out[(n - 1) * n + i] = w.h[(n - 1) * n + i];
         out[i * n] = w.h[i * n];
         out[i * n + n - 1] = w.h[i * n + n - 1];
      }
   }

   /**
    * The averages of the noises roughness is made from, measured over 200 000 points: a roughness must be centred on its
    * noise's own average to go up as much as down. Off centre it lifted all the ground it acted on, and as most of them
    * act more strongly on slopes than on flat ground, the top of every slope stood a block above the ground behind it.
    */
   static final float RIDGED_MEAN = 0.595F;

   static final float RIDGED_SQUARE_MEAN = 0.379F;
   static final float RUGGED_MEAN = 0.750F;

   static float slope(Work w, int i) {
      int n = w.n;
      int x = i % n;
      int z = i / n;
      if (x < 1 || z < 1 || x >= n - 1 || z >= n - 1) {
         return 0.0F;
      } else {
         float gx = (w.h[i + 1] - w.h[i - 1]) * 0.5F;
         float gz = (w.h[i + n] - w.h[i - n]) * 0.5F;
         return (float)Math.sqrt((double)(gx * gx + gz * gz)) * w.vs / w.cs;
      }
   }

   static void blur(Work w, float[] src, float[] dst, int r) {
      int n = w.n;
      float[] mid = w.tmp3;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float sum = 0.0F;
            float ws = 0.0F;

            for (int d = -r; d <= r; d++) {
               int xx = x + d;
               if (xx >= 0 && xx < n) {
                  float k = (float)(r + 1 - Math.abs(d));
                  sum += src[z * n + xx] * k;
                  ws += k;
               }
            }

            mid[z * n + x] = sum / ws;
         }
      }

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float sum = 0.0F;
            float ws = 0.0F;

            for (int d = -r; d <= r; d++) {
               int zz = z + d;
               if (zz >= 0 && zz < n) {
                  float k = (float)(r + 1 - Math.abs(d));
                  sum += mid[zz * n + x] * k;
                  ws += k;
               }
            }

            dst[z * n + x] = sum / ws;
         }
      }
   }

   static void extreme(Work w, float[] dst, int r, boolean max) {
      int n = w.n;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float v = w.h[z * n + x];

            for (int dz = -r; dz <= r; dz++) {
               int zz = z + dz;
               if (zz >= 0 && zz < n) {
                  for (int dx = -r; dx <= r; dx++) {
                     int xx = x + dx;
                     if (xx >= 0 && xx < n && dx * dx + dz * dz <= r * r) {
                        float o = w.h[zz * n + xx];
                        v = max ? Math.max(v, o) : Math.min(v, o);
                     }
                  }
               }
            }

            dst[z * n + x] = v;
         }
      }
   }

   static void median(Work w, float[] dst) {
      int n = w.n;
      float[] v = new float[9];

      for (int z = 1; z < n - 1; z++) {
         for (int x = 1; x < n - 1; x++) {
            int k = 0;

            for (int dz = -1; dz <= 1; dz++) {
               for (int dx = -1; dx <= 1; dx++) {
                  v[k++] = w.h[(z + dz) * n + x + dx];
               }
            }

            Arrays.sort(v);
            dst[z * n + x] = v[4];
         }
      }

      edges(w, dst);
   }

   /**
    * Kuwahara smoothing: each column takes the mean of the four quadrants around it, weighted towards the calmest one.
    * Sharpness sets how strongly calm quadrants win; hardness blends towards taking only the calmest quadrant.
    */
   static void kuwahara(Work w, float[] dst, int r, float sharp, float hard) {
      int n = w.n;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float best = w.h[z * n + x];
            float bestVar = Float.MAX_VALUE;
            float soft = 0.0F;
            float ws = 0.0F;

            for (int q = 0; q < 4; q++) {
               int sx = (q & 1) == 0 ? -r : 0;
               int sz = (q & 2) == 0 ? -r : 0;
               float sum = 0.0F;
               float sq = 0.0F;
               int c = 0;

               for (int dz = sz; dz <= sz + r; dz++) {
                  int zz = z + dz;
                  if (zz >= 0 && zz < n) {
                     for (int dx = sx; dx <= sx + r; dx++) {
                        int xx = x + dx;
                        if (xx >= 0 && xx < n) {
                           float v = w.h[zz * n + xx];
                           sum += v;
                           sq += v * v;
                           c++;
                        }
                     }
                  }
               }

               float mean = sum / (float)c;
               float var = Math.max(0.0F, sq / (float)c - mean * mean);
               if (var < bestVar) {
                  bestVar = var;
                  best = mean;
               }

               float k = (float)Math.pow((double)(1.0E-3F + var), (double)(-sharp * 0.25F));
               soft += mean * k;
               ws += k;
            }

            soft /= ws;
            dst[z * n + x] = soft + (best - soft) * hard;
         }
      }
   }

   /** The mean height of each world-aligned square or hexagon. */
   static void cellMean(Work w, float[] dst, int size, boolean hex) {
      int n = w.n;
      Map<Long, float[]> sums = new HashMap<>();
      long[] ids = new long[n * n];

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int gx = w.x0 + x;
            int gz = w.z0 + z;
            long id;
            if (!hex) {
               id = (long)Math.floorDiv(gx, size) << 32 ^ (long)Math.floorDiv(gz, size) & 4294967295L;
            } else {
               float fq = (0.57735F * (float)gx - 0.33333F * (float)gz) / (float)size;
               float fr = 0.66667F * (float)gz / (float)size;
               float fs = -fq - fr;
               int q = Math.round(fq);
               int r = Math.round(fr);
               int ss = Math.round(fs);
               float dq = Math.abs((float)q - fq);
               float dr = Math.abs((float)r - fr);
               float ds = Math.abs((float)ss - fs);
               if (dq > dr && dq > ds) {
                  q = -r - ss;
               } else if (dr > ds) {
                  r = -q - ss;
               }

               id = (long)q << 32 ^ (long)r & 4294967295L;
            }

            ids[z * n + x] = id;
            float[] acc = sums.computeIfAbsent(id, k -> new float[2]);
            acc[0] += w.h[z * n + x];
            acc[1]++;
         }
      }

      for (int i = 0; i < ids.length; i++) {
         float[] acc = sums.get(ids[i]);
         dst[i] = acc[0] / acc[1];
      }
   }

   /** An average along one direction: both ways (a blur), or only from upwind (a drift). */
   static void directional(Work w, float[] dst, float angle, int length, boolean both) {
      int n = w.n;
      float ca = (float)Math.cos((double)angle);
      float sa = (float)Math.sin((double)angle);

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            float sum = w.h[z * n + x] * (float)(length + 1);
            float ws = (float)(length + 1);

            for (int d = 1; d <= length; d++) {
               float k = (float)(length + 1 - d);
               sum += sample(w, (float)x - ca * (float)d, (float)z - sa * (float)d) * k;
               ws += k;
               if (both) {
                  sum += sample(w, (float)x + ca * (float)d, (float)z + sa * (float)d) * k;
                  ws += k;
               }
            }

            dst[z * n + x] = sum / ws;
         }
      }
   }

   /**
    * Cuts the land into level steps. The steps can lean (rot_x, towards rot_y), wander from place to place
    * (irregularity), have their risers pushed towards the outer edge (offset), and take one of three profiles.
    */
   static void terrace(Work w, float[] dst, Kind kind) {
      int n = w.n;
      float stepSize = w.p(kind, "step");
      float sharp = w.p(kind, "steepness") / 100.0F;
      float irregular = kind == Kind.TERRACE_SIMPLE ? Math.max(0.0F, Math.min(1.5F, (w.b - 0.5F) * 1.2F)) : w.p(kind, "irr_scale") / 100.0F;
      float wander = kind == Kind.TERRACE_IRREGULAR ? w.p(kind, "irr_size") : stepSize * 6.0F;
      float offset = kind == Kind.TERRACE_SIMPLE ? w.p(kind, "offset") / 100.0F : 0.0F;
      int type = Math.round(w.p(kind, "type"));
      float top = kind == Kind.TERRACE_IRREGULAR ? w.p(kind, "smooth_top") / 100.0F : 0.5F;
      float bottom = kind == Kind.TERRACE_IRREGULAR ? w.p(kind, "smooth_bottom") / 100.0F : 0.5F;
      float lean = (float)Math.tan(Math.toRadians((double)w.p(kind, "rot_x")));
      // the way the steps lean: as set, or one picked for this filter when it has never been set
      float heading = w.has("rot_y") ? (float)Math.toRadians((double)w.p(kind, "rot_y")) : hashInt(w.salt, w.seed + 77) * 6.2832F;
      float lx = (float)Math.cos((double)heading) * lean;
      float lz = (float)Math.sin((double)heading) * lean;
      float middle = 0.5F + offset * 0.42F;
      float edge = Math.min(0.5F - 0.48F * sharp, Math.min(middle, 1.0F - middle));
      // Each column's step is chosen from the land smoothed over a couple of blocks, and the small bumps are added back
      // afterwards: chosen from the bumpy land itself, a lone bump just over a step's edge jumps a whole step and
      // stands up as a pillar beside its neighbours.
      float[] smooth = w.tmp2;
      float[] lv = new float[4];
      // over about a quarter of a step: hilltops narrower than about half a step do not get a level of their own
      blur(w, w.h, smooth, Math.max(1, Math.min(w.cs > 1.0F ? 8 : 6, Math.round(stepSize / w.cs * 0.25F))));

      for (int i = 0; i < w.h.length; i++) {
         // tilted beds: the levels are cut through land that has been leant over, then stood back up
         float plane = lean == 0.0F ? 0.0F : wx(w, (float)(i % n)) * lx + wz(w, (float)(i / n)) * lz;
         float a = smooth[i] - w.sea + plane;
         float wob = (irregular > 0.0F ? (perlin(w, i % n, i / n, wander, 21) - 0.5F) * stepSize * irregular * 2.0F : 0.0F) + stepWobble(w, kind, i % n, i / n, stepSize);
         float v = (a + wob) / stepSize;
         levels(w, kind, v, lv);
         float base = lv[3];
         float f = lv[2];
         if (irregular > 0.0F) {
            // every level gets its own riser position
            float shift = (hashInt((int)base, w.seed + 31) - 0.5F) * irregular * 0.6F;
            f = clamp01(f + shift);
         }

         // each riser its own steepness (a softer riser is a wider one)
         float edgeHere = Math.max(0.0F, Math.min(Math.min(middle, 1.0F - middle), edge * (2.0F - riserScale(w, kind, (int)base))));
         float r;
         if (top == 0.5F && bottom == 0.5F) {
            r = step(f, middle - edgeHere, middle + edgeHere);
         } else {
            // the riser's foot and its brow are rounded separately
            float t = edgeHere <= 0.0F ? (f < middle ? 0.0F : 1.0F) : clamp01((f - (middle - edgeHere)) / (2.0F * edgeHere));
            r = t < 0.5F ? 0.5F * (float)Math.pow((double)(2.0F * t), (double)(1.0F + 2.0F * bottom)) : 1.0F - 0.5F * (float)Math.pow((double)(2.0F * (1.0F - t)), (double)(1.0F + 2.0F * top));
         }

         if (type == 1) {
            // treads keep a share of the slope they were cut from
            r += (f - r) * 0.3F;
         } else if (type == 2) {
            // the brow of each step stands a little higher than the tread behind it
            float lip = clamp01((f - middle) / Math.max(0.02F, 1.0F - middle));
            r += 0.18F * lip * (1.0F - lip) * 4.0F * step(f, middle, middle + 0.02F + edgeHere);
         }

         dst[i] = w.sea + (lv[0] + r * (lv[1] - lv[0])) * stepSize - wob - plane + (w.h[i] - smooth[i]) * 0.6F;
      }
   }

   /** The plain terrace cut the cliff and plateau filters are built on. */
   static void terraceCut(Work w, float[] dst, float stepSize, float sharp, float irregular) {
      int n = w.n;
      irregular = Math.max(0.0F, Math.min(1.5F, irregular + (w.b - 0.5F) * 1.2F));
      float lean = (w.a - 0.5F) * 0.7F;
      float heading = hashInt(w.salt, w.seed + 77) * 6.2832F;
      float lx = (float)Math.cos((double)heading) * lean;
      float lz = (float)Math.sin((double)heading) * lean;
      // steps chosen from the land smoothed a little, so lone bumps do not jump a whole step (see terrace)
      float[] smooth = w.tmp2;
      float[] lv = new float[4];
      // over about a quarter of a step: hilltops narrower than about half a step do not get a level of their own
      blur(w, w.h, smooth, Math.max(1, Math.min(w.cs > 1.0F ? 8 : 6, Math.round(stepSize / w.cs * 0.25F))));

      for (int i = 0; i < w.h.length; i++) {
         // tilted beds: the levels are cut through land that has been leant over, then stood back up
         float plane = lean == 0.0F ? 0.0F : wx(w, (float)(i % n)) * lx + wz(w, (float)(i / n)) * lz;
         float a = smooth[i] - w.sea + plane;
         float wob = (irregular > 0.0F ? (perlin(w, i % n, i / n, stepSize * 6.0F, 21) - 0.5F) * stepSize * irregular * 2.0F : 0.0F) + stepWobble(w, w.kind, i % n, i / n, stepSize);
         float v = (a + wob) / stepSize;
         levels(w, w.kind, v, lv);
         float base = lv[3];
         float f = lv[2];
         if (irregular > 0.0F) {
            // every level gets its own riser position
            float shift = (hashInt((int)base, w.seed + 31) - 0.5F) * irregular * 0.6F;
            f = clamp01(f + shift);
         }

         float edge = Math.max(0.0F, Math.min(0.5F, (0.5F - 0.48F * sharp) * (2.0F - riserScale(w, w.kind, (int)base))));
         float r = step(f, 0.5F - edge, 0.5F + edge);
         dst[i] = w.sea + (lv[0] + r * (lv[1] - lv[0])) * stepSize - wob - plane + (w.h[i] - smooth[i]) * 0.6F;
      }
   }

   /** Rock layers of varying hardness: hard beds stand as ledges, soft beds recede. */
   static void strata(Work w, float[] dst, float thickness, float sharp, float slopeGate) {
      int n = w.n;
      float[] lv = new float[4];

      for (int i = 0; i < w.h.length; i++) {
         int x = i % n;
         int z = i / n;
         float tilt = (perlin(w, x, z, 400.0F, 22) - 0.5F) * thickness * 6.0F * w.b + (wx(w, (float)x) * 0.8F + wz(w, (float)z) * 0.6F) * (w.a - 0.5F) * 0.7F + stepWobble(w, w.kind, x, z, thickness);
         float a = w.h[i] - w.sea + tilt;
         float v = a / thickness;
         levels(w, w.kind, v, lv);
         float base = lv[3];
         float f = lv[2];
         float hard = hashInt((int)base, w.seed + 57);
         float edge = Math.max(0.0F, Math.min(0.5F, (0.5F - 0.46F * sharp * (0.4F + 0.6F * hard)) * (2.0F - riserScale(w, w.kind, (int)base))));
         float r = step(f, 0.5F - edge, 0.5F + edge);
         float out = w.sea + (lv[0] + r * (lv[1] - lv[0])) * thickness - tilt - (1.0F - hard) * thickness * 0.15F;
         float gate = slopeGate > 0.0F ? step(slope(w, i), slopeGate, slopeGate * 2.5F) : 1.0F;
         dst[i] = w.h[i] + (out - w.h[i]) * gate;
      }
   }

   /**
    * Uneven levels for a step-making filter: with "step_var" each level gets its own height, so short and tall steps mix
    * as the land climbs, instead of every step being the same. v is the height in steps; out[0] gets the level's
    * bottom and out[1] its top (in steps), out[2] where v lies between them (0 to 1), out[3] the level's number.
    */
   static void levels(Work w, Kind kind, float v, float[] out) {
      float var = kind == null ? 0.0F : w.p(kind, "step_var") / 100.0F * 0.45F;
      int base = (int)Math.floor((double)v);
      if (var <= 0.0F) {
         out[0] = (float)base;
         out[1] = (float)(base + 1);
         out[2] = v - (float)base;
         out[3] = (float)base;
         return;
      }

      float lo = (float)base + var * (hashInt(base, w.seed + 91) * 2.0F - 1.0F);
      float hi = (float)(base + 1) + var * (hashInt(base + 1, w.seed + 91) * 2.0F - 1.0F);
      if (v < lo) {
         base--;
         hi = lo;
         lo = (float)base + var * (hashInt(base, w.seed + 91) * 2.0F - 1.0F);
      } else if (v >= hi) {
         base++;
         lo = hi;
         hi = (float)(base + 1) + var * (hashInt(base + 1, w.seed + 91) * 2.0F - 1.0F);
      }

      out[0] = lo;
      out[1] = hi;
      out[2] = clamp01((v - lo) / Math.max(1.0E-3F, hi - lo));
      out[3] = (float)base;
   }

   /** How steep this level's riser is compared with the setting, with "riser_var": 0 to 2, 1 being as set. */
   static float riserScale(Work w, Kind kind, int level) {
      float var = kind == null ? 0.0F : w.p(kind, "riser_var") / 100.0F;
      return var <= 0.0F ? 1.0F : 1.0F + var * (hashInt(level, w.seed + 93) * 2.0F - 1.0F);
   }

   /**
    * The wobble of a step-making filter (terraces, plateaus, ledges, strata): noise that bends each level up and down by
    * up to about a step and a half at full wobble, over "wobble_size" blocks, so the levels wander across the land
    * instead of lying dead level. In the same units as the step; 0 for a filter without the setting.
    */
   static float stepWobble(Work w, Kind kind, int x, int z, float step) {
      float amount = kind == null ? 0.0F : w.p(kind, "wobble") / 100.0F;
      if (amount <= 0.0F) {
         return 0.0F;
      }

      float size = Math.max(4.0F, w.p(kind, "wobble_size")) / w.cs;
      float broad = perlin(w, (float)x, (float)z, size, 63) - 0.5F;
      float fine = perlin(w, (float)x, (float)z, size * 0.37F, 64) - 0.5F;
      return (broad * 1.6F + fine * 0.6F) * step * amount * 1.5F;
   }

   /**
    * The downhill direction of every column (unit vector, zero on flat ground) into w.gx / w.gz, smoothed over
    * `smooth` columns so the pushes that follow it bend gently instead of following every bump.
    */
   /** How many columns the push effects (deflate, inflate) smooth their direction over. */
   static final int PUSH_SMOOTH = 4;

   static void downhill(Work w, int smooth) {
      int n = w.n;
      if (w.gx == null || w.gx.length != n * n) {
         w.gx = new float[n * n];
         w.gz = new float[n * n];
      }

      float[] src = w.h;
      if (smooth > 0) {
         blur(w, w.h, w.tmp2, smooth);
         src = w.tmp2;
      }

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            float gx = at(src, n, x + 1, z) - at(src, n, x - 1, z);
            float gz = at(src, n, x, z + 1) - at(src, n, x, z - 1);
            float len = (float)Math.sqrt((double)(gx * gx + gz * gz));
            if (len < 1.0E-4F) {
               w.gx[i] = 0.0F;
               w.gz[i] = 0.0F;
            } else {
               w.gx[i] = -gx / len;
               w.gz[i] = -gz / len;
            }
         }
      }
   }

   /**
    * Moves the land along its own downhill direction: each column takes the height found `length` columns away,
    * uphill for a positive push (the land swells outwards) and downhill for a negative one (it shrinks inwards).
    * The direction can be turned by `turn` radians, and turned a little more at every step by `bend`.
    */
   static void push(Work w, float[] dst, float length, float turn, float bend) {
      int n = w.n;
      int steps = Math.max(1, Math.round(Math.abs(length)));
      float stepLen = length / (float)steps;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            float px = (float)x;
            float pz = (float)z;
            float dx = w.gx[i];
            float dz = w.gz[i];
            if (dx == 0.0F && dz == 0.0F) {
               dst[i] = w.h[i];
               continue;
            }

            float a = turn;
            for (int k = 0; k < steps; k++) {
               int j = Math.max(0, Math.min(n - 1, Math.round(pz))) * n + Math.max(0, Math.min(n - 1, Math.round(px)));
               float ux = w.gx[j];
               float uz = w.gz[j];
               if (ux == 0.0F && uz == 0.0F) {
                  ux = dx;
                  uz = dz;
               }

               float ca = (float)Math.cos((double)a);
               float sa = (float)Math.sin((double)a);
               px -= (ux * ca - uz * sa) * stepLen;
               pz -= (ux * sa + uz * ca) * stepLen;
               a += bend;
            }

            dst[i] = sample(w, px, pz);
         }
      }
   }

   /** Blurs along the downhill direction (turned by `turn`), shifting the result by `shift` of the length (-1 .. 1). */
   static void slopeBlur(Work w, float[] dst, int length, float turn, float shift) {
      int n = w.n;
      float ca = (float)Math.cos((double)turn);
      float sa = (float)Math.sin((double)turn);

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            float ux = w.gx[i] * ca - w.gz[i] * sa;
            float uz = w.gx[i] * sa + w.gz[i] * ca;
            float sum = 0.0F;
            float ws = 0.0F;

            for (int d = -length; d <= length; d++) {
               float k = (float)(length + 1 - Math.abs(d));
               float o = (float)d + shift * (float)length;
               sum += sample(w, (float)x - ux * o, (float)z - uz * o) * k;
               ws += k;
            }

            dst[i] = sum / ws;
         }
      }
   }

   /**
    * Fills the swirl's grid of raw terrain: points `cell` blocks apart, lined up with the world, covering this tile and
    * `reach` blocks around it. Kept between swirls of the same tile, so several swirls share one grid.
    */
   static void swirlGrid(Work w, float cell, float reach) {
      int c = (int)cell;
      int gx0 = Math.floorDiv(w.x0 - (int)Math.ceil((double)reach) - c, c);
      int gz0 = Math.floorDiv(w.z0 - (int)Math.ceil((double)reach) - c, c);
      int gn = (w.n + 2 * (int)Math.ceil((double)reach) + 3 * c) / c + 2;
      if (w.swGrid != null && w.swSrc == w.src && w.swCell == c && w.swX0 <= gx0 && w.swZ0 <= gz0 && w.swX0 + w.swN >= gx0 + gn && w.swZ0 + w.swN >= gz0 + gn) {
         return;
      }

      if (w.swGrid == null || w.swGrid.length < gn * gn) {
         w.swGrid = new float[gn * gn];
      }

      for (int z = 0; z < gn; z++) {
         for (int x = 0; x < gn; x++) {
            w.swGrid[z * gn + x] = rawAt(w.src, (gx0 + x) * c, (gz0 + z) * c) / w.unit;
         }
      }

      w.swSrc = w.src;
      w.swCell = c;
      w.swX0 = gx0;
      w.swZ0 = gz0;
      w.swN = gn;
   }

   /** The raw terrain height at a world position, read smoothly from the swirl's grid. */
   static float swirlRaw(Work w, float bx, float bz) {
      float gx = bx / (float)w.swCell - (float)w.swX0;
      float gz = bz / (float)w.swCell - (float)w.swZ0;
      return at(w.swGrid, w.swN, gx, gz);
   }

   /**
    * The last step of every tile: needles and pits are brought back in line. A column (or a needle up to about three
    * blocks across) that stands far above all the ground two blocks around it, or sinks far below it, is set back to
    * within a few blocks of that ground. Real cliffs, ridges and terraces are wider than this and are left alone.
    */
   static void unspike(Work w) {
      int n = w.n;
      float[] h = w.h;
      float[] out = w.tmp2;
      System.arraycopy(h, 0, out, 0, h.length);
      float rise = 4.0F;

      for (int z = 2; z < n - 2; z++) {
         for (int x = 2; x < n - 2; x++) {
            int i = z * n + x;
            float v = h[i];
            float hi = -Float.MAX_VALUE;
            float lo = Float.MAX_VALUE;
            for (int d = -2; d <= 2; d++) {
               // the ring two blocks out: a needle up to three wide does not reach it
               float a = h[i - 2 * n + d];
               float b = h[i + 2 * n + d];
               float c = h[i + d * n - 2];
               float e = h[i + d * n + 2];
               hi = Math.max(hi, Math.max(Math.max(a, b), Math.max(c, e)));
               lo = Math.min(lo, Math.min(Math.min(a, b), Math.min(c, e)));
            }

            if (v > hi + rise * 2.0F) {
               out[i] = hi + rise;
            } else if (v < lo - rise * 2.0F) {
               out[i] = lo - rise;
            }
         }
      }

      System.arraycopy(out, 0, h, 0, h.length);
   }
}
