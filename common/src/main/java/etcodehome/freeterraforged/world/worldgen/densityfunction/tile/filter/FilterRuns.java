package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;

/** What each kind of filter does to a tile. */
public final class FilterRuns {
   private FilterRuns() {
   }

   /**
    * Where a filter acts when it is not set to act everywhere: a noise laid over the world decides, so the filter comes
    * and goes in patches of its own shape instead of covering a climate evenly. "cover" sets how much of the land the
    * patches take up and "fade" how gradually the filter tapers off towards their edges.
    */
   static float placed(Work w, FilterSettings.StackEntry e, int x, int z, int i) {
      if (e.cover >= 0.995F) {
         return 1.0F;
      }

      float scale = 30.0F + e.placeSize * e.placeSize * 1500.0F;
      float soft = 0.03F + e.fade * 0.35F;
      int salt = w.salt;
      w.salt = salt + 5003;
      float v;
      float m;
      if (e.place == 4) {
         // whole cells of a scattered mosaic are in or out; the filter tapers towards the lines between cells
         float gx = (float)(w.x0 + x) / scale;
         float gz = (float)(w.z0 + z) / scale;
         int ix = (int)Math.floor((double)gx);
         int iz = (int)Math.floor((double)gz);
         int sd = w.seed + w.salt + 90;
         float best = Float.MAX_VALUE;
         float second = Float.MAX_VALUE;
         float pick = 1.0F;

         for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
               int cx = ix + dx;
               int cz = iz + dz;
               float ddx = gx - ((float)cx + 0.15F + 0.7F * hash2(cx, cz, sd));
               float ddz = gz - ((float)cz + 0.15F + 0.7F * hash2(cx, cz, sd + 1));
               float d2 = ddx * ddx + ddz * ddz;
               if (d2 < best) {
                  second = best;
                  best = d2;
                  pick = hash2(cx, cz, sd + 2);
               } else if (d2 < second) {
                  second = d2;
               }
            }
         }

         float edge = (float)(Math.sqrt((double)second) - Math.sqrt((double)best));
         m = pick < e.cover ? step(edge, 0.0F, 0.04F + e.fade * 0.5F) : 0.0F;
      } else {
         if (e.place == 1) {
            v = clamp01((fbm(w, (float)x, (float)z, scale, 3) - 0.5F) * 2.6F + 0.5F);
         } else if (e.place == 2) {
            v = clamp01(Math.abs(fbm(w, (float)x, (float)z, scale, 3) - 0.5F) * 6.0F);
         } else {
            v = ridged(w, (float)x, (float)z, scale, 2);
         }

         float cut = 1.0F - e.cover;
         m = step(v, cut - soft * 0.5F, cut + soft * 0.5F);
      }

      w.salt = salt;
      return m;
   }

   static void runVaried(Kind kind, Work w, FilterSettings.StackEntry e) {
      w.entry = e;
      w.lac = 2.0F;
      w.gain = 0.5F;
      for (Param param : params(kind)) {
         if (param.id().equals("lacunarity")) {
            w.lac = w.p(kind, "lacunarity");
         } else if (param.id().equals("gain")) {
            w.gain = w.p(kind, "gain");
         }
      }

      try {
         runVaried0(kind, w, e);
      } finally {
         w.lac = 2.0F;
         w.gain = 0.5F;
      }
   }

   static void runVaried0(Kind kind, Work w, FilterSettings.StackEntry e) {
      float s = e.strength * (e.invert ? -1.0F : 1.0F);
      float size = clamp01(e.size);
      float shape = clamp01(e.shape);
      w.a = clamp01(e.a);
      w.b = clamp01(e.b);
      if (!e.vary) {
         runScaled(kind, w, s, size, shape);
         return;
      }

      int len = w.h.length;
      if (w.v0 == null || w.v0.length != len) {
         w.v0 = new float[len];
         w.v1 = new float[len];
         w.vs0 = new float[len];
         w.vs1 = new float[len];
         w.ve0 = new float[len];
         w.ve1 = new float[len];
      }

      float a = w.a;
      float b = w.b;
      System.arraycopy(w.h, 0, w.v0, 0, len);
      System.arraycopy(w.sed, 0, w.vs0, 0, len);
      System.arraycopy(w.ero, 0, w.ve0, 0, len);
      w.a = clamp01(a - 0.25F);
      w.vary = -1.0F;
      w.b = clamp01(b - 0.25F);
      runScaled(kind, w, s, clamp01(size - 0.3F), clamp01(shape - 0.25F));
      System.arraycopy(w.h, 0, w.v1, 0, len);
      System.arraycopy(w.sed, 0, w.vs1, 0, len);
      System.arraycopy(w.ero, 0, w.ve1, 0, len);
      System.arraycopy(w.v0, 0, w.h, 0, len);
      System.arraycopy(w.vs0, 0, w.sed, 0, len);
      System.arraycopy(w.ve0, 0, w.ero, 0, len);
      w.a = clamp01(a + 0.25F);
      w.vary = 1.0F;
      w.b = clamp01(b + 0.25F);
      runScaled(kind, w, s, clamp01(size + 0.3F), clamp01(shape + 0.25F));
      w.a = a;
      w.b = b;
      w.vary = 0.0F;
      int n = w.n;
      float region = 420.0F / w.cs;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int i = z * n + x;
            float fx = wx(w, (float)x) / region;
            float fz = wz(w, (float)z) / region;
            float t = stretch(perlinAt(w, fx, fz, 301));
            float amp = 0.3F + 0.7F * stretch(perlinAt(w, fx * 0.7F + 19.3F, fz * 0.7F - 7.1F, 302));
            w.h[i] = w.v0[i] + ((1.0F - t) * (w.v1[i] - w.v0[i]) + t * (w.h[i] - w.v0[i])) * amp;
            w.sed[i] = w.vs0[i] + ((1.0F - t) * (w.vs1[i] - w.vs0[i]) + t * (w.sed[i] - w.vs0[i])) * amp;
            w.ero[i] = w.ve0[i] + ((1.0F - t) * (w.ve1[i] - w.ve0[i]) + t * (w.ero[i] - w.ve0[i])) * amp;
         }
      }
   }

   /**
    * Strength above 100% carries the filter's change further in the same direction, and a negative strength turns it
    * round, so anything a filter does can be exaggerated or inverted without the filter knowing.
    */
   static void soften(Work w, float s, int r) {
      blur(w, w.h, w.tmp, r);
      blend(w, w.tmp, s);
   }

   static void runScaled(Kind kind, Work w, float strength, float size, float shape) {
      w.size = size;
      w.shape = shape;
      float factor = Math.max(1.0F, Math.abs(strength)) * (strength < 0.0F ? -1.0F : 1.0F);
      if (w.cs == 1.0F && erodes(kind) && Math.abs(factor) > 1.0F) {
         // single-block erosion already differs slightly between neighbouring tiles; exaggerating it would show the joins
         factor = factor < 0.0F ? -1.0F : 1.0F;
      }
      if (factor == 1.0F) {
         run(kind, w, strength, size, shape);
         return;
      }

      int len = w.h.length;
      if (w.g0 == null || w.g0.length != len) {
         w.g0 = new float[len];
         w.gs0 = new float[len];
         w.ge0 = new float[len];
      }

      System.arraycopy(w.h, 0, w.g0, 0, len);
      System.arraycopy(w.sed, 0, w.gs0, 0, len);
      System.arraycopy(w.ero, 0, w.ge0, 0, len);
      run(kind, w, Math.min(1.0F, Math.abs(strength)), size, shape);
      float amount = Math.abs(factor);

      for (int i = 0; i < len; i++) {
         w.h[i] = w.g0[i] + (w.h[i] - w.g0[i]) * factor;
         w.sed[i] = w.gs0[i] + (w.sed[i] - w.gs0[i]) * amount;
         w.ero[i] = w.ge0[i] + (w.ero[i] - w.ge0[i]) * amount;
      }
   }

   /**
    * Points scattered over the world with no pattern to them: two candidates to a square, each anywhere in it, and a
    * slow noise that thins them out here and bunches them there. Fills w.sp* with the offsets (cells) from the points
    * of the nine squares around (x, z) to it, and two random numbers for each. Points reach at most one spacing.
    */
   static int spots(Work w, int x, int z, float spacing, int salt, float density) {
      float gx = (float)(w.x0 + x) / spacing;
      float gz = (float)(w.z0 + z) / spacing;
      int cx = (int)Math.floor((double)gx);
      int cz = (int)Math.floor((double)gz);
      int sd = w.seed + w.salt + salt;
      if (cx != w.spCx || cz != w.spCz || sd != w.spSeed || spacing != w.spSpacing || density != w.spDensity) {
         w.spCx = cx;
         w.spCz = cz;
         w.spSeed = sd;
         w.spSpacing = spacing;
         w.spDensity = density;
         int count = 0;

         for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
               for (int k = 0; k < 2; k++) {
                  int qx = cx + dx;
                  int qz = cz + dz;
                  int q = sd + k * 977;
                  float px = (float)qx + hash2(qx, qz, q);
                  float pz = (float)qz + hash2(qx, qz, q + 1);
                  float crowd = perlinAt(w, px / 5.3F + 31.7F, pz / 5.3F - 12.9F, salt + 9);
                  if (hash2(qx, qz, q + 4) < density * 0.5F * (0.25F + 1.5F * crowd)) {
                     w.spX[count] = px;
                     w.spZ[count] = pz;
                     w.spA[count] = hash2(qx, qz, q + 2);
                     w.spB[count] = hash2(qx, qz, q + 3);
                     count++;
                  }
               }
            }
         }

         w.spCount = count;
      }

      for (int k = 0; k < w.spCount; k++) {
         w.spDx[k] = (gx - w.spX[k]) * spacing;
         w.spDz[k] = (gz - w.spZ[k]) * spacing;
      }

      return w.spCount;
   }

   static void run(Kind kind, Work w, float s, float size, float shape) {
      w.kind = kind;
      if (LEANS.contains(kind)) {
         float lean = w.p(kind, "lean") / 100.0F;
         float warp = w.p(kind, "warp") / 100.0F;
         w.a = lean;
         w.b = warp;
      }

      if (erodes(kind)) {
         // the erosion filters' own controls set the strength; the two old general sliders stay neutral
         w.a = 0.5F;
         w.b = 0.5F;
      }

      float[] h = w.h;
      float[] t = w.tmp;
      int n = w.n;
      if (erodes(kind) && (w.cs > 1.0F || w.src != null)) {
         // every erosion filter runs on one model of how water flows (see drainage): at every level, so neighbouring
         // tiles agree and streams can run a long way
         int passes = Math.round(ero(kind, w, "passes"));
         switch (kind) {
            case EROSION -> {
               // the full treatment: a hierarchy of valleys, then a little soil creep rounding what is left
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               soften(w, s * ero(kind, w, "ageing"), 1);
            }
            case HYDRAULIC -> {
               // rain and slumping together: valleys, with their sides slid back to a resting angle
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               thermal(w, s, (float)Math.tan(Math.toRadians(38.0)), 4, true);
            }
            case RIDGED_FLOWS -> {
               // narrow cuts that leave the ground between them standing as ridges. No crest lift on top: it raised the top
               // of every steep slope above the ground behind it, a lip, and ridges stand out from the cuts alone
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
            }
            case SOFT_FLOWS -> {
               // gentle and rounded: shallow, even cutting, wide slumped sides, then smoothed
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               soften(w, s * 0.7F, 2);
            }
            case ROCKY -> {
               // bare rock: even cutting everywhere, nothing laid down, faces broken to a rock angle and left rough
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               thermal(w, s, (float)Math.tan(Math.toRadians((double)ero(kind, w, "rock_angle"))), 3, false);

               for (int i = 0; i < h.length; i++) {
                  // centred on the noise's own average (measured 0.595), so the roughness goes up as much as down: centred
                  // on 0.5 it lifted steep ground half a block on average more than the flat ground above it, a lip
                  t[i] = h[i] + (ridged(w, i % n, i / n, 6.0F, 3) - RIDGED_MEAN) * 5.0F * clamp01(0.2F + slope(w, i));
               }

               blend(w, t, s);
            }
            case HYDRAULIC_SEDIMENT -> {
               // layered rock: hard beds resist and stand out as ledges in the valley sides, loose material piles below
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               strata(w, t, 5.0F, 0.7F, 0.2F);
               blend(w, t, s * ero(kind, w, "layers"));
               thermal(w, s, (float)Math.tan(Math.toRadians((double)ero(kind, w, "thermal_slope"))), 4, true);
            }
            case SEDIMENT_FLOWS -> {
               // the load travels far before it settles: broad filled floors and fans at the foot of slopes
               drainage(w, s, passes + passes / 2 + 2, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               thermal(w, s, (float)Math.tan(Math.toRadians(30.0)), 3, true);
            }
            case THIN_FLOWS -> drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
            default -> {
               // wide flows: broad shallow channels with well slumped sides
               drainage(w, s, passes, ero(kind, w, "cut") / 100.0F, ero(kind, w, "hierarchy") / 100.0F, ero(kind, w, "widen") / 100.0F, ero(kind, w, "fill") / 100.0F);
               soften(w, s * 0.35F, 1);
            }
         }

         return;
      }

      switch (kind) {
         case FLATTEN -> {
            float anchor = w.sea + w.p(kind, "anchor") / w.vs;
            float pull = w.p(kind, "strength");

            for (int i = 0; i < h.length; i++) {
               t[i] = h[i] + (anchor - h[i]) * pull;
            }

            blend(w, t, s);
         }
         case CURVE -> {
            float top = w.p(kind, "top");
            float exp = w.p(kind, "exponent");
            float floor = Math.min(w.p(kind, "floor"), top - 1.0F);
            float span = top - floor;

            for (int i = 0; i < h.length; i++) {
               float a = h[i] - w.sea - floor;
               t[i] = a > 0.0F && a < span ? w.sea + floor + span * (float)Math.pow((double)(a / span), (double)exp) : h[i];
            }

            blend(w, t, s);
         }
         case CUTOFF -> {
            float level = w.sea + w.p(kind, "height") / w.vs;
            float kept = w.p(kind, "kept") / 100.0F;
            float soft = w.p(kind, "soft") / w.vs;

            for (int i = 0; i < h.length; i++) {
               float d = h[i] - level;
               if (soft <= 0.0F) {
                  t[i] = d > 0.0F ? level + d * kept : h[i];
               } else {
                  float u = step(d, -soft, soft);
                  t[i] = h[i] * (1.0F - u) + (level + d * kept) * u;
               }
            }

            blend(w, t, s);
         }
         case VORONOI -> {
            float scale = w.p(kind, "cell");
            float amp = w.p(kind, "height");
            float ds = w.p(kind, "distance");
            int mode = Math.round(w.p(kind, "mode"));
            int fall = Math.round(w.p(kind, "falloff"));

            for (int i = 0; i < h.length; i++) {
               worley(w, i, scale);
               float v = clamp01(1.0F - Math.min(1.0F, w.f1) * ds);
               v = fall == 1 ? v * v * (3.0F - 2.0F * v) : (fall == 2 ? v * v : v);
               float d = mode == 2 ? (w.cellHash - 0.5F) * 2.0F : (mode == 1 ? -v : v);
               t[i] = h[i] + d * amp * (mode == 2 ? 0.5F : 1.0F);
            }

            blend(w, t, s);
         }
         case ANGLE_BLUR -> {
            // blurs every column along its own steepest downslope, optionally turned and shifted
            int reach = w.cs > 1.0F ? 40 : 12;
            downhill(w, 1);
            float shift = w.p(kind, "direction");
            slopeBlur(w, t, Math.max(1, Math.round(w.p(kind, "length") * (float)(reach - 2) / (1.0F + Math.abs(shift)))), (float)Math.toRadians((double)w.p(kind, "angle_start")), shift);
            blend(w, t, s);
         }
         case BALLOON -> {
            int reach = w.cs > 1.0F ? 40 : 12;
            int round = Math.round(w.p(kind, "smooth") * 8.0F);
            downhill(w, round);
            push(w, t, w.p(kind, "direction") * Math.min((float)(reach - round - 1), w.p(kind, "length")), 0.0F, 0.0F);
            blend(w, t, s);
         }
         case BLOCKS -> {
            cellMean(w, t, Math.max(2, Math.min(w.cs > 1.0F ? 40 : 14, Math.round(w.p(kind, "cell_size")))), false);
            blend(w, t, s);
         }
         case HEXAGONS -> {
            cellMean(w, t, Math.max(2, Math.min(w.cs > 1.0F ? 16 : 6, Math.round(w.p(kind, "cell_size")))), true);
            blend(w, t, s);
         }
         case CRATER -> {
            float spacing = w.p(kind, "spacing") / w.cs;
            float rMin = w.p(kind, "radius_min");
            float rMax = Math.max(rMin, w.p(kind, "radius_max"));
            float dMin = w.p(kind, "depth_min");
            float dMax = Math.max(dMin, w.p(kind, "depth_max"));
            float eMin = w.p(kind, "edge_min");
            float eMax = Math.max(eMin, w.p(kind, "edge_max"));
            float qMin = w.p(kind, "ratio_min");
            float qMax = Math.max(qMin, w.p(kind, "ratio_max"));
            float aMin = w.p(kind, "rot_min");
            float aMax = Math.max(aMin, w.p(kind, "rot_max"));
            float floorR = (1.0F - w.p(kind, "inner")) * 0.7F;
            float outer = Math.max(0.02F, w.p(kind, "outer"));
            float prob = w.p(kind, "probability");
            w.spCx = Integer.MIN_VALUE;

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int i = z * n + x;
                  int count = spots(w, x, z, spacing, 150, prob);
                  float sum = 0.0F;

                  for (int k = 0; k < count; k++) {
                     float u = w.spA[k];
                     float v = w.spB[k];
                     float r = spacing * 0.5F * (rMin + (rMax - rMin) * u) / (1.0F + outer * 0.5F);
                     float ratio = qMin + (qMax - qMin) * (v * 3.7F % 1.0F);
                     float rot = (aMin + (aMax - aMin) * (v * 5.3F % 1.0F)) * (float)Math.PI;
                     float depth = dMin + (dMax - dMin) * (u * 7.1F % 1.0F);
                     float edge = (eMin + (eMax - eMin) * (v * 2.3F % 1.0F)) * depth;
                     float ca = (float)Math.cos((double)rot);
                     float sa = (float)Math.sin((double)rot);
                     float px = w.spDx[k] * ca + w.spDz[k] * sa;
                     float pz = (-w.spDx[k] * sa + w.spDz[k] * ca) / ratio;
                     float d = (float)Math.sqrt((double)(px * px + pz * pz)) / r;
                     if (d < 1.0F + outer) {
                        float bowl = d < floorR ? -depth : (d < 1.0F ? -depth * (1.0F - step(d, floorR, 1.0F)) : 0.0F);
                        float rim = d < 1.0F ? edge * step(d, 0.55F, 1.0F) : edge * (1.0F - step(d, 1.0F, 1.0F + outer));
                        sum += bowl + rim;
                     }
                  }

                  t[i] = h[i] + sum / w.vs;
               }
            }

            blend(w, t, s);
         }
         case DEFLATE -> {
            // pushes the land along its own downslope direction (inwards), the direction smoothed over a few columns:
            // read from every bump it flips across a cliff from column to column and pulls the land into fins
            int reach = w.cs > 1.0F ? 40 : 12;
            downhill(w, PUSH_SMOOTH);
            push(w, t, -w.p(kind, "length") / 100.0F * (float)(reach - 1), 0.0F, 0.0F);
            blend(w, t, s);
         }
         case INFLATE -> {
            // pushes the land along its own downslope direction (outwards), the direction smoothed over a few columns:
            // read from every bump it flips across a cliff from column to column and pulls the land into fins
            int reach = w.cs > 1.0F ? 40 : 12;
            downhill(w, PUSH_SMOOTH);
            push(w, t, w.p(kind, "length") / 100.0F * (float)(reach - 1), 0.0F, 0.0F);
            blend(w, t, s);
         }
         case DENOISE -> {
            float limit = w.p(kind, "deviation") * w.p(kind, "threshold");
            blur(w, h, t, Math.round(w.p(kind, "radius")));

            for (int i = 0; i < h.length; i++) {
               float d = Math.abs(h[i] - t[i]);
               float keep = limit <= 0.0F ? 1.0F : step(d, limit, limit * 2.0F);
               t[i] = t[i] + (h[i] - t[i]) * keep;
            }

            blend(w, t, s);
         }
         case DISTORTION -> {
            int reach = w.cs > 1.0F ? 40 : 12;
            float amp = Math.min((float)reach, w.p(kind, "length") / w.cs);
            float period = 600.0F / w.p(kind, "scale");
            int oct = Math.round(w.p(kind, "octaves"));

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  float dx = (fbm(w, x, z, period, oct) - 0.5F) * 2.0F * amp;
                  float dz = (fbm(w, (float)x + 517.0F, (float)z - 313.0F, period, oct) - 0.5F) * 2.0F * amp;
                  t[z * n + x] = sample(w, (float)x + dx, (float)z + dz);
               }
            }

            blend(w, t, s);
         }
         case KUWAHARA -> {
            int passes = Math.round(w.p(kind, "passes"));
            float[] kept = h.clone();

            // the kernel reaches (kernel x passes) columns; keep that inside what this level can see past the tile
            int kernel = Math.max(1, Math.min(Math.round(w.p(kind, "kernel")), (w.cs > 1.0F ? 38 : 10) / passes));
            for (int p = 0; p < passes; p++) {
               kuwahara(w, t, kernel, w.p(kind, "sharpness"), w.p(kind, "hardness"));
               System.arraycopy(t, 0, w.h, 0, t.length);
            }

            System.arraycopy(kept, 0, w.h, 0, kept.length);
            blend(w, t, s);
         }
         case RIDGED -> {
            // sharpens what stands proud of the land around it, pass after pass; how many passes varies across the land
            float lift = w.p(kind, "strength") / 100.0F;
            float cMin = w.p(kind, "min_count");
            float cMax = Math.max(cMin, w.p(kind, "max_count"));
            float aLo = (float)Math.tan(Math.toRadians((double)w.p(kind, "min_angle")));
            float aHi = (float)Math.tan(Math.toRadians((double)Math.min(89.0F, w.p(kind, "max_angle"))));
            int passes = (int)Math.ceil((double)cMax);
            float[] kept = h.clone();

            for (int p = 0; p < passes; p++) {
               blur(w, w.h, w.tmp2, 2);

               for (int i = 0; i < h.length; i++) {
                  float count = cMin + (cMax - cMin) * perlin(w, i % n, i / n, 90.0F, 77);
                  float on = clamp01(count - (float)p);
                  float sl = slope(w, i);
                  float gate = sl >= aLo && sl <= aHi ? 1.0F : 0.0F;
                  // lifted by how far it stands above the higher half of the ground around it: crests and ridges, not cliff tops
                  t[i] = w.h[i] + edgeLift(w, w.h, i, w.h[i] - w.tmp2[i]) * lift * 0.5F * on * gate;
               }

               System.arraycopy(t, 0, w.h, 0, t.length);
            }

            System.arraycopy(kept, 0, w.h, 0, kept.length);
            blend(w, t, s);
         }
         case RUGGED -> {
            // directional roughness: ridged noise stretched along the angle, stronger on slopes
            float len = w.p(kind, "length");
            float a = (float)Math.toRadians((double)w.p(kind, "angle"));
            float ca = (float)Math.cos((double)a);
            float sa = (float)Math.sin((double)a);
            float scale = (2.0F + len * 0.3F) * w.cs;
            float amp = (1.0F + len * 0.25F) / w.vs;

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int i = z * n + x;
                  float X = wx(w, (float)x) / scale;
                  float Z = wz(w, (float)z) / scale;
                  float u = (X * ca + Z * sa) * 0.35F;
                  float v = -X * sa + Z * ca;
                  float r = 0.0F;
                  float f = 1.0F;
                  float g = 1.0F;

                  for (int o = 0; o < 3; o++) {
                     r += (1.0F - Math.abs(perlinAt(w, u * f, v * f, 410 + o) * 2.0F - 1.0F)) * g;
                     f *= 2.0F;
                     g *= 0.5F;
                  }

                  t[i] = h[i] + (r / 1.75F - RUGGED_MEAN) * amp * clamp01(0.3F + slope(w, i));
               }
            }

            blend(w, t, s);
         }
         case SCATTER -> {
            float grid = w.p(kind, "grid");
            float height = w.p(kind, "height") / w.vs;
            int layers = Math.round(w.p(kind, "layers"));
            float lMin = w.p(kind, "layer_min");
            float lMax = Math.max(lMin, w.p(kind, "layer_max"));
            float sMin = w.p(kind, "size_min");
            float sMax = Math.max(sMin, w.p(kind, "size_max"));
            float off = w.p(kind, "offset");
            float vMin = w.p(kind, "value_min");
            float vMax = Math.max(vMin, w.p(kind, "value_max"));
            float density = w.p(kind, "density");
            int form = Math.round(w.p(kind, "shape"));
            System.arraycopy(h, 0, t, 0, h.length);

            for (int l = 0; l < layers; l++) {
               float spacing = grid / (lMin + (lMax - lMin) * hashInt(l, 911));
               int salt = 160 + l * 37;
               w.spCx = Integer.MIN_VALUE;

               for (int z = 0; z < n; z++) {
                  for (int x = 0; x < n; x++) {
                     int i = z * n + x;
                     int count = spots(w, x, z, spacing, salt, density);
                     float add = 0.0F;

                     for (int k = 0; k < count; k++) {
                        float cx = (float)Math.floor((double)w.spX[k]) + 0.5F;
                        float cz = (float)Math.floor((double)w.spZ[k]) + 0.5F;
                        float dx = w.spDx[k] + (w.spX[k] - cx) * (1.0F - off) * spacing;
                        float dz = w.spDz[k] + (w.spZ[k] - cz) * (1.0F - off) * spacing;
                        float r = spacing * 0.5F * (sMin + (sMax - sMin) * w.spA[k]);
                        float d = (form == 2 ? Math.max(Math.abs(dx), Math.abs(dz)) : (float)Math.sqrt((double)(dx * dx + dz * dz))) / r;
                        if (d < 1.0F) {
                           float f = switch (form) {
                              case 1 -> (float)Math.sqrt((double)(1.0F - d * d));
                              case 3 -> 1.0F - step(d, 0.85F, 1.0F);
                              case 4 -> -(float)Math.sqrt((double)(1.0F - d * d));
                              default -> 1.0F - d;
                           };
                           float value = vMin + (vMax - vMin) * w.spB[k];
                           add = Math.abs(f * value) > Math.abs(add) ? f * value : add;
                        }
                     }

                     t[i] += add * height;
                  }
               }
            }

            blend(w, t, s);
         }
         case SHORE -> {
            float sea = w.sea + w.p(kind, "sea_offset") / w.vs;
            float landLen = w.p(kind, "land_length") / w.vs;
            float landExp = w.p(kind, "land_curve");
            float waterLen = w.p(kind, "water_length") / w.vs;
            float waterExp = w.p(kind, "water_curve");
            float wobble = w.p(kind, "noise");
            float wobbleScale = w.p(kind, "noise_scale") / w.cs;
            float[] under = w.tmp2;

            for (int i = 0; i < h.length; i++) {
               float vary = 1.0F + (perlin(w, i % n, i / n, wobbleScale, 515) - 0.5F) * 2.0F * wobble;
               float band = landLen * vary;
               float a = h[i] - sea;
               t[i] = a > 0.0F && a < band ? sea + band * (float)Math.pow((double)(a / band), (double)landExp) : h[i];
               float depth = sea - h[i];
               float wb = waterLen * vary;
               under[i] = depth > 0.0F && depth < wb ? sea - wb * (float)Math.pow((double)(depth / wb), (double)waterExp) : h[i];
            }

            blendRaw(w, t, s);

            for (int i = 0; i < h.length; i++) {
               if (under[i] != h[i] && w.h[i] <= sea) {
                  w.h[i] = w.h[i] + (under[i] - w.h[i]) * Math.min(1.0F, w.mask[i] * s);
               }
            }
         }
         case SMOOTH -> {
            // strength takes the finest detail first: a third of it removes bumps, lips and noise a block or two across
            // entirely, while larger shapes flatten in step with it (the filter row's strength and its own multiply)
            float k = Math.max(0.0F, Math.min(1.0F, w.p(kind, "strength") * Math.abs(s)));
            float kFine = Math.min(1.0F, k * 3.0F);
            if (w.fine == null || w.fine.length != h.length) {
               w.fine = new float[h.length];
            }
            blur(w, h, w.fine, 1);
            int passes = Math.max(1, Math.min(6, Math.round(w.p(kind, "passes"))));
            // all the passes together must stay within the land a tile can see past its edge (its 16-block border, or the coarse
            // grid's margin), or neighbouring tiles would not agree: more passes trade reach for a softer, rounder blur
            int radius = Math.max(1, Math.min(Math.round(w.p(kind, "radius")), (w.cs > 1.0F ? 40 : 14) / passes));
            blur(w, h, t, radius);

            for (int p = 1; p < passes; p++) {
               System.arraycopy(t, 0, w.tmp2, 0, h.length);
               blur(w, w.tmp2, t, radius);
            }

            for (int i = 0; i < h.length; i++) {
               t[i] = h[i] + (w.fine[i] - h[i]) * kFine + (t[i] - w.fine[i]) * k;
            }

            blend(w, t, s > 0.0F ? 1.0F : 0.0F);
         }
         case SMOOTH_RIDGES -> {
            blur(w, h, t, Math.min(w.cs > 1.0F ? 40 : 12, Math.round(w.p(kind, "length"))));

            for (int i = 0; i < h.length; i++) {
               t[i] = Math.min(h[i], t[i]);
            }

            blend(w, t, s);
         }
         case SPIKE_REMOVAL -> {
            float k = w.p(kind, "strength");
            float thr = w.p(kind, "threshold") / w.vs;
            float soft = Math.max(0.01F, w.p(kind, "threshold_smooth") / w.vs);
            float med = w.p(kind, "median");
            blur(w, h, t, Math.round(w.p(kind, "radius")));
            median(w, w.tmp2);

            for (int i = 0; i < h.length; i++) {
               float target = t[i] + (w.tmp2[i] - t[i]) * med;
               float on = step(Math.abs(h[i] - target), thr, thr + soft);
               t[i] = h[i] + (target - h[i]) * on * k;
            }

            blend(w, t, s);
         }
         case SQUEEZE -> {
            // pinches the land across one direction: it is pushed away from its own average along that direction
            int reach = w.cs > 1.0F ? 40 : 12;
            float len = w.p(kind, "length") / 100.0F;
            directional(w, t, (float)Math.toRadians((double)w.p(kind, "rotation")), Math.max(1, Math.round(len * (float)reach)), true);

            for (int i = 0; i < h.length; i++) {
               t[i] = h[i] + (h[i] - t[i]) * (0.8F + 1.2F * len);
            }

            blend(w, t, s);
         }
         case STRATA -> {
            strataLines(w, t);
            blend(w, t, s);
         }
         case LEDGES -> {
            strata(w, t, w.p(kind, "thickness"), w.p(kind, "sharp") / 100.0F, 0.0F);
            blend(w, t, s);
         }
         case ADD_SET -> {
            boolean set = Math.round(w.p(kind, "mode")) == 1;
            float off = w.p(kind, "offset") / w.vs;

            for (int i = 0; i < h.length; i++) {
               t[i] = set ? w.sea + off : h[i] + off;
            }

            blend(w, t, s);
         }
         case SWIRL -> {
            // The land is twisted around scattered centres, like stirring it: most at the centre, nothing at the rim.
            // The twisted land is read from a grid of raw terrain of the swirl's own, spaced 4, 8 or 16 blocks apart for
            // Detail, Medium and Broad, that reaches as far as the swirl pushes (up to 256, 512 or 1024 blocks).
            int lvl = w.entry == null ? 0 : w.entry.level;
            boolean far = w.src != null && w.cs == 1.0F;
            float radius = w.p(Kind.SWIRL, "swirl_radius") / w.cs;
            float cap = far ? (lvl <= 1 ? 256.0F : (lvl == 2 ? 512.0F : 1024.0F)) : (w.cs > 1.0F ? 44.0F : 10.0F);
            if (!far) {
               radius = Math.min(radius, w.cs > 1.0F ? 1000.0F : 10.0F);
            }

            float spacing = radius * (1.15F + 1.6F * (1.0F - w.p(Kind.SWIRL, "density") / 100.0F));
            float turn = (float)Math.toRadians((double)w.p(Kind.SWIRL, "turn"));
            float sizeVar = w.p(Kind.SWIRL, "size_var") / 100.0F;
            float turnVar = w.p(Kind.SWIRL, "turn_var") / 100.0F;
            float reverse = w.p(Kind.SWIRL, "reverse") / 100.0F;
            float pinch = w.p(Kind.SWIRL, "pinch") / 100.0F;
            int falloff = Math.round(w.p(Kind.SWIRL, "falloff"));
            float reach = Math.min(cap, radius * 2.0F + 4.0F);
            float[] dx0 = w.tmp2;
            float[] dz0 = w.tmp3;
            boolean any = false;
            // the twist changes slowly, so it is worked out every few blocks and filled in smoothly between
            int lat = radius >= 24.0F ? 4 : 1;
            int ln = (n + lat - 1) / lat + 1;
            float[] lx0 = new float[ln * ln];
            float[] lz0 = new float[ln * ln];
            w.spCx = Integer.MIN_VALUE;

            for (int lz = 0; lz < ln; lz++) {
               for (int lx = 0; lx < ln; lx++) {
                  int x = lx * lat;
                  int z = lz * lat;
                  int count = spots(w, x, z, spacing, 140, 0.9F);
                  float mx = 0.0F;
                  float mz = 0.0F;

                  for (int k = 0; k < count; k++) {
                     float dx = w.spDx[k];
                     float dz = w.spDz[k];
                     float r = radius * (1.0F - sizeVar + sizeVar * w.spA[k]);
                     float d2 = dx * dx + dz * dz;
                     if (d2 < r * r) {
                        float f = 1.0F - (float)Math.sqrt((double)d2) / r;
                        float fall = f * f * (3.0F - 2.0F * f);
                        fall = falloff == 0 ? fall * (2.0F - fall) : (falloff == 2 ? fall * fall : fall);
                        // some swirls turn the other way; which ones is fixed by where they are
                        float way = w.spB[k] * 7.0F % 1.0F < reverse ? -1.0F : 1.0F;
                        float a = fall * turn * way * (1.0F - turnVar + turnVar * w.spB[k]);
                        float ca = (float)Math.cos((double)a);
                        float sa = (float)Math.sin((double)a);
                        // pinch draws the land in towards the centre (or pushes it out) as it is turned
                        float draw = 1.0F + pinch * 0.6F * fall;
                        mx += (dx * ca - dz * sa) * draw - dx;
                        mz += (dx * sa + dz * ca) * draw - dz;
                     }
                  }

                  float len = (float)Math.sqrt((double)(mx * mx + mz * mz));
                  if (len > reach) {
                     mx *= reach / len;
                     mz *= reach / len;
                  }

                  lx0[lz * ln + lx] = mx;
                  lz0[lz * ln + lx] = mz;
                  any |= len > 0.0F;
               }
            }

            if (any) {
               for (int z = 0; z < n; z++) {
                  for (int x = 0; x < n; x++) {
                     float fx = (float)x / (float)lat;
                     float fz = (float)z / (float)lat;
                     dx0[z * n + x] = at(lx0, ln, fx, fz);
                     dz0[z * n + x] = at(lz0, ln, fx, fz);
                  }
               }
            }

            if (!any) {
               break;
            }

            if (w.fieldOnly) {
               for (int i = 0; i < h.length; i++) {
                  float m = clamp01(w.mask[i] * s);
                  w.warpX[i] += dx0[i] * m;
                  w.warpZ[i] += dz0[i] * m;
               }

               w.warpOn = true;
               break;
            }

            if (far) {
               float cell = lvl <= 1 ? 4.0F : (lvl == 2 ? 8.0F : 16.0F);
               swirlGrid(w, cell, reach);
            }

            for (int i = 0; i < h.length; i++) {
               float mx = dx0[i];
               float mz = dz0[i];
               int x = i % n;
               int z = i / n;
               if (mx == 0.0F && mz == 0.0F) {
                  t[i] = h[i];
               } else if (far) {
                  // the grid holds the land before rivers, lakes and coasts were cut into it; where the real land here
                  // differs from it, those shaped it, and the twist fades out rather than paste mountains over them
                  float here = swirlRaw(w, (float)(w.x0 + x), (float)(w.z0 + z));
                  // compared with the land as it came (before any filter), which is smooth; the filtered land is not
                  float came = w.cells != null ? w.cells[i].height / w.unit : h[i];
                  float fit = 1.0F - step(Math.abs(came - here), 4.0F, 24.0F);
                  t[i] = h[i] + (swirlRaw(w, (float)(w.x0 + x) + mx, (float)(w.z0 + z) + mz) - here) * fit;
               } else if (w.raw != null) {
                  t[i] = h[i] + (at(w.raw, n, (float)x + mx, (float)z + mz) - w.raw[i]) / w.vs;
               } else {
                  t[i] = sample(w, (float)x + mx, (float)z + mz);
               }
            }

            blend(w, t, s);
         }
         case WASHED_OFF -> {
            // worn smooth along the downslope, with scalloped roughness on the slopes
            int reach = w.cs > 1.0F ? 40 : 12;
            float len = w.p(kind, "length") / 100.0F;
            float coarse = w.p(kind, "coarse");
            downhill(w, 1);
            slopeBlur(w, t, Math.max(1, Math.round(len * (float)(reach - 2) / 1.35F)), (float)Math.toRadians((double)w.p(kind, "rotation")), 0.35F);

            for (int i = 0; i < h.length; i++) {
               float worn = Math.max(0.0F, h[i] - t[i]);
               float scallop = (perlin(w, i % n, i / n, 6.0F + 10.0F * len, 610) - 0.5F) * 2.0F;
               t[i] = t[i] + worn * 0.35F * (1.0F - coarse) + scallop * coarse * (1.0F + 3.0F * len) * clamp01(slope(w, i) * 2.0F) / w.vs - coarse * 0.6F * len / w.vs;
            }

            blend(w, t, s);
         }
         case NOISE_BILLOW, NOISE_GABOR, NOISE_PERLIN, NOISE_PHASOR, NOISE_RIDGED, NOISE_SIMPLEX, NOISE_VALUE, NOISE_VORONOI, NOISE_WAVE, NOISE_WHITE -> {
            int op = Math.round(w.p(kind, "operation"));
            float amp = w.p(kind, "amplitude") / w.vs;
            float mult = w.p(kind, "multiply");
            float length = Math.min(w.cs > 1.0F ? 38.0F : 10.0F, w.p(kind, "length") / w.cs);
            float scale = 600.0F / w.p(kind, "frequency") / w.cs;
            float rot = (float)Math.toRadians((double)w.p(kind, "rotation"));
            float ca = (float)Math.cos((double)rot);
            float sa = (float)Math.sin((double)rot);
            float ox = w.p(kind, "offset_x") / w.cs;
            float oz = w.p(kind, "offset_z") / w.cs;
            int fractal = Math.round(w.p(kind, "fractal"));
            int oct = fractal == 0 ? 1 : Math.round(w.p(kind, "octaves"));
            int warp = Math.round(w.p(kind, "warp_mode"));
            int warpOct = Math.round(w.p(kind, "warp_octaves"));
            float warpAmp = w.p(kind, "warp_amp") * scale * 0.5F;
            float warpScale = scale / w.p(kind, "warp_freq");

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int i = z * n + x;
                  // world position, turned and moved, back in this tile's own columns
                  float wxp = (float)(w.x0 + x);
                  float wzp = (float)(w.z0 + z);
                  float fx = wxp * ca - wzp * sa + ox - (float)w.x0;
                  float fz = wxp * sa + wzp * ca + oz - (float)w.z0;
                  if (warp > 0 && warpAmp > 0.0F) {
                     for (int r = 0; r < (warp == 1 ? 3 : 1); r++) {
                        float dx = (fbm(w, fx + 911.0F, fz - 377.0F, warpScale, warpOct) - 0.5F) * 2.0F * warpAmp;
                        float dz = (fbm(w, fx - 523.0F, fz + 641.0F, warpScale, warpOct) - 0.5F) * 2.0F * warpAmp;
                        fx += dx;
                        fz += dz;
                     }
                  }

                  float v = noiseValue(kind, w, fx, fz, x, z, i, scale, oct, fractal);
                  if (op == 4) {
                     float v2 = noiseValue(kind, w, fx + 517.0F, fz - 313.0F, x, z, i, scale, oct, fractal);
                     t[i] = sample(w, (float)x + (v - 0.5F) * 2.0F * length, (float)z + (v2 - 0.5F) * 2.0F * length);
                  } else if (op == 3) {
                     t[i] = w.sea + (h[i] - w.sea) * (1.0F - mult * (1.0F - v));
                  } else {
                     t[i] = h[i] + (op == 0 ? v : (op == 1 ? (v - 0.5F) * 2.0F : -v)) * amp;
                  }
               }
            }

            blend(w, t, s);
         }
         case CANYON -> {
            // valleys are smoothed and cut down into floors, what stands above the threshold is left sharp and roughened
            float len = w.p(kind, "length") / 15.0F;
            float str = w.p(kind, "strength");
            float threshold = (w.p(kind, "threshold") * 2.0F - 1.0F) * 12.0F / w.vs;
            float depth = str * 50.0F / w.vs;
            float rough = str * 18.0F / w.vs;
            blur(w, h, w.tmp2, Math.min(w.cs > 1.0F ? 38 : 10, 4 + Math.round(len * 10.0F)));
            blur(w, h, t, 1 + Math.round(len * 5.0F));

            for (int i = 0; i < h.length; i++) {
               float rel = h[i] - w.tmp2[i];
               float low = 1.0F - step(rel, threshold - 2.0F, threshold + 2.0F);
               // the floor is cut where the land lies low between higher ground, not along a lone cliff's foot (a moat)
               float valley = rel < 0.0F ? footCut(w, h, i, -rel) / -rel : 1.0F;
               float floor = t[i] - depth * low * valley * clamp01((h[i] - w.sea) / (depth + 6.0F));
               float bump = (ridged(w, i % n, i / n, 7.0F, 3) - RIDGED_MEAN) * rough;
               if (bump > 0.0F) {
                  // at the top of a drop the roughness may chip the edge but not stand it up as a lip above the ground behind
                  float edge = clamp01((dropBelow(w, h, i, 3) - 4.0F / w.vs) / (8.0F / w.vs));
                  bump = Math.min(bump, standOut(w, h, i, 3) + 1.0F / w.vs + (1.0F - edge) * bump);
               }
               float peak = h[i] + bump + edgeLift(w, h, i, rel) * 0.35F;
               t[i] = floor * low + peak * (1.0F - low);
            }

            blend(w, t, s);
         }
         case CHIPPED -> {
            // chips the land away along one direction, leaving flat sloping faces: each column drops to the lowest plane reaching it
            float a = (float)Math.toRadians((double)w.p(kind, "angle"));
            float ux = (float)Math.cos((double)a);
            float uz = (float)Math.sin((double)a);
            int len = Math.max(1, Math.round(w.p(kind, "length") / 100.0F * (float)(w.cs > 1.0F ? 40 : 12)));
            float rise = 0.25F * w.cs / w.vs;

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int i = z * n + x;
                  float jitter = 0.6F + 0.8F * hash2(Math.floorDiv(w.x0 + x, 5), Math.floorDiv(w.z0 + z, 5), w.seed + w.salt + 66);
                  float v = h[i];

                  for (int k = 1; k <= len; k++) {
                     v = Math.min(v, sample(w, (float)x - ux * (float)k, (float)z - uz * (float)k) + (float)k * rise * jitter);
                  }

                  t[i] = v;
               }
            }

            blend(w, t, s);
         }
         case CLIFFS -> {
            // looks for height changes within the radius; where they pass the threshold each column snaps to the nearer of the
            // highest and lowest ground around it, turning slopes into flat shelves separated by abrupt walls
            float k = w.p(kind, "strength");
            float thr = w.p(kind, "threshold") / w.vs;
            float smooth = w.p(kind, "smoothing");
            int r = Math.min(w.cs > 1.0F ? 30 : 10, Math.round(w.p(kind, "radius")));
            float[] hi = new float[h.length];
            extreme(w, hi, r, true);
            extreme(w, w.tmp2, r, false);

            for (int i = 0; i < h.length; i++) {
               float range = hi[i] - w.tmp2[i];
               float on = step(range, thr * 0.6F, thr) * k;
               float u = (h[i] - w.tmp2[i]) / Math.max(1.0E-3F, range);
               float shelf = w.tmp2[i] + range * step(u, 0.5F - 0.5F * smooth - 0.02F, 0.5F + 0.5F * smooth + 0.02F);
               t[i] = h[i] + (shelf - h[i]) * on;
            }

            blend(w, t, s);
         }
         case DUNES -> {
            float length = 40.0F * w.p(kind, "scale");
            float amp = 8.0F * w.p(kind, "height") / w.vs;
            float lift = w.p(kind, "height_offset") / w.vs;
            float spawn = w.p(kind, "spawn");
            int oct = Math.round(w.p(kind, "octaves"));
            float asym = 0.5F + 0.42F * w.p(kind, "push");
            float pinch = w.p(kind, "pinch");
            float chaos = w.p(kind, "linearity");
            float wind = 0.6F + (float)Math.toRadians((double)w.p(kind, "direction"));
            float wander = 2.0F * w.p(kind, "wind_length");
            float smooth = w.p(kind, "smoothing");
            if (smooth > 0.0F) {
               blur(w, h, w.tmp2, Math.min(w.cs > 1.0F ? 40 : 12, 2 + Math.round(smooth * 8.0F)));
            }

            for (int z = 0; z < n; z++) {
               for (int x = 0; x < n; x++) {
                  int i = z * n + x;
                  float base = smooth > 0.0F ? h[i] + (w.tmp2[i] - h[i]) * smooth : h[i];
                  float sum = 0.0F;
                  float l = length;
                  float g = 1.0F;

                  for (int o = 0; o < oct; o++) {
                     float a = wind + (perlin(w, x, z, 600.0F, 3 + o) - 0.5F) * 1.6F * wander;
                     float p = (wx(w, (float)x) * (float)Math.cos((double)a) + wz(w, (float)z) * (float)Math.sin((double)a)) / l + (perlin(w, x, z, l * 2.5F / w.cs, 4 + o) - 0.5F) * 4.4F * chaos;
                     float f = p - (float)Math.floor((double)p);
                     float prof = f < asym ? f / asym : (1.0F - f) / (1.0F - asym);
                     prof = prof * prof * (3.0F - 2.0F * prof);
                     prof = (float)Math.pow((double)prof, (double)(1.0F + pinch * 2.0F));
                     float mound = spawn * perlin(w, x, z, l * 4.0F / w.cs, 5 + o);
                     sum += (prof * (1.0F - spawn) + mound - 0.35F) * g;
                     l *= 0.45F;
                     g *= 0.35F;
                  }

                  t[i] = base + sum * amp * (1.0F - step(slope(w, i), 0.35F, 0.8F)) + lift;
               }
            }

            blend(w, t, s);
         }
         case ROCKY_CLIFFS -> {
            float cMin = w.p(kind, "min_count");
            float cMax = Math.max(cMin, w.p(kind, "max_count"));
            float aLo = (float)Math.tan(Math.toRadians((double)w.p(kind, "min_angle")));
            float aHi = (float)Math.tan(Math.toRadians((double)Math.min(89.0F, w.p(kind, "max_angle"))));
            float fine = w.p(kind, "fine") / 100.0F;
            float rough = w.p(kind, "rough") / 100.0F;
            terraceCut(w, t, 14.0F, 0.85F, 0.4F);

            for (int i = 0; i < h.length; i++) {
               float count = (cMin + (cMax - cMin) * perlin(w, i % n, i / n, 90.0F, 77)) / 5.0F;
               float sl = slope(w, i);
               float gate = step(sl, aLo - 0.05F, aLo + 0.05F) * (1.0F - step(sl, aHi - 0.05F, aHi + 0.05F)) * count;
               float big = (t[i] - h[i]) * rough + (ridged(w, i % n, i / n, 22.0F, 3) - 0.45F) * 10.0F * rough / w.vs;
               float small = (fbm(w, i % n, i / n, 4.0F, 3) - 0.5F) * 3.0F * fine / w.vs;
               t[i] = h[i] + (big + small) * gate;
            }

            blend(w, t, s);
         }
         case ROCKY_WIDE -> {
            float cMin = w.p(kind, "min_count");
            float cMax = Math.max(cMin, w.p(kind, "max_count"));
            float aLo = (float)Math.tan(Math.toRadians((double)w.p(kind, "min_angle")));
            float aHi = (float)Math.tan(Math.toRadians((double)Math.min(89.0F, w.p(kind, "max_angle"))));
            float k = w.p(kind, "strength");

            for (int i = 0; i < h.length; i++) {
               float count = (cMin + (cMax - cMin) * perlin(w, i % n, i / n, 90.0F, 77)) / 5.0F;
               float sl = slope(w, i);
               float gate = step(sl, aLo - 0.05F, aLo + 0.05F) * (1.0F - step(sl, aHi - 0.05F, aHi + 0.05F)) * count;
               worley(w, i, 40.0F);
               float slab = (w.cellHash - 0.5F) * 2.0F + (w.px * (w.cellHash2 - 0.5F) + w.pz * (w.cellHash - 0.5F)) / 40.0F * 2.0F;
               float lumps = (fbm(w, i % n, i / n, 18.0F, 3) - 0.5F) * 2.0F;
               t[i] = h[i] + (slab * 0.6F + lumps) * k * 0.9F * gate / w.vs;
            }

            blend(w, t, s);
         }
         case ROCKY_HARD -> {
            float cMin = w.p(kind, "min_count");
            float cMax = Math.max(cMin, w.p(kind, "max_count"));
            float aLo = (float)Math.tan(Math.toRadians((double)w.p(kind, "min_angle")));
            float aHi = (float)Math.tan(Math.toRadians((double)Math.min(89.0F, w.p(kind, "max_angle"))));
            float k = w.p(kind, "strength") / 100.0F;
            blur(w, h, w.tmp2, 2);

            for (int i = 0; i < h.length; i++) {
               float count = (cMin + (cMax - cMin) * perlin(w, i % n, i / n, 90.0F, 77)) / 5.0F;
               float sl = slope(w, i);
               float gate = step(sl, aLo - 0.05F, aLo + 0.05F) * (1.0F - step(sl, aHi - 0.05F, aHi + 0.05F)) * count;
               float crinkle = (ridged(w, i % n, i / n, 5.0F, 4) - 0.5F) * 4.0F;
               float sharpen = edgeLift(w, h, i, h[i] - w.tmp2[i]) * 1.5F;
               t[i] = h[i] + (crinkle + sharpen) * k * gate / w.vs;
            }

            blend(w, t, s);
         }
         case ROCKY_LAYERS -> {
            float ac = w.p(kind, "angle_change");
            w.a = w.p(kind, "angle");
            w.b = 0.5F;
            strata(w, t, 6.0F, 0.35F + 0.65F * Math.abs(ac), 0.2F);

            for (int i = 0; i < h.length; i++) {
               t[i] = h[i] + (t[i] - h[i]) * (0.6F + 4.0F * Math.abs(ac)) * (ac > 0.0F ? -1.0F : 1.0F);
            }

            blend(w, t, s);
         }
         case ROCKY_PLATEAUS -> {
            // irregular cells, each flattened towards the height of the ground at its own centre, with rough risers between
            float k = w.p(kind, "length") / 100.0F;
            float cell = Math.min(w.cs > 1.0F ? 24.0F : 7.0F, 3.0F + w.p(kind, "samples") * 22.0F);

            for (int i = 0; i < h.length; i++) {
               worley(w, i, cell);
               float top = sample(w, (float)(i % n) - w.px, (float)(i / n) - w.pz);
               t[i] = h[i] + (top - h[i]) * k + (fbm(w, i % n, i / n, 3.0F, 2) - 0.5F) * 2.0F * k * clamp01(slope(w, i)) / w.vs;
            }

            blend(w, t, s);
         }
         case ROCKY_SHARP -> {
            int oct = Math.round(w.p(kind, "sharpness"));
            // the rock points are kept no steeper than about 50 degrees, or they stand up as lone needles
            float amp = Math.min(w.p(kind, "strength") * 0.6F, 6.0F * w.cs * 1.2F) / w.vs;

            for (int i = 0; i < h.length; i++) {
               float r = ridged(w, i % n, i / n, 6.0F, oct);
               t[i] = h[i] + (r * r - RIDGED_SQUARE_MEAN) * amp * clamp01(0.15F + slope(w, i) * 1.5F);
            }

            blend(w, t, s);
         }
         case TERRACE_SIMPLE -> {
            terrace(w, t, Kind.TERRACE_SIMPLE);
            blend(w, t, s);
         }
         case TERRACE_IRREGULAR -> {
            terrace(w, t, Kind.TERRACE_IRREGULAR);
            blend(w, t, s);
         }
         case TERRACE_STEEP -> {
            terrace(w, t, Kind.TERRACE_STEEP);
            float from = (float)Math.tan(Math.toRadians((double)w.p(Kind.TERRACE_STEEP, "min_slope")));

            for (int i = 0; i < h.length; i++) {
               t[i] = h[i] + (t[i] - h[i]) * step(slope(w, i), from, from + 0.45F);
            }

            blend(w, t, s);
         }
         case ANGLE_BREAK -> {
            // shifts the land along its own slope, the direction turning as it goes
            int reach = w.cs > 1.0F ? 40 : 12;
            float dir = w.p(kind, "direction");
            float len = Math.min((float)(reach - 2), w.p(kind, "length") * w.p(kind, "length_mod") * (float)reach * 0.3F * (0.5F + 0.5F * Math.abs(dir)) + 1.0F);
            int steps = Math.max(1, Math.round(len));
            downhill(w, 1);
            push(w, t, (dir < 0.0F ? -1.0F : 1.0F) * len, (float)Math.toRadians((double)w.p(kind, "angle_start")), (float)Math.toRadians((double)w.p(kind, "angle_change")) / (float)steps);
            blend(w, t, s);
         }
         case TALUS -> {
            float top = w.sea + w.p(kind, "max_height") / w.vs;
            float[] kept = h.clone();
            thermal(w, 1.0F, (float)Math.tan(Math.toRadians((double)w.p(kind, "angle"))), Math.max(1, Math.round(w.p(kind, "length") * 0.3F)), true);

            for (int i = 0; i < h.length; i++) {
               t[i] = kept[i] > top ? kept[i] : w.h[i];
               w.h[i] = kept[i];
            }

            blend(w, t, s);
         }
         case WIND -> {
            int reach = w.cs > 1.0F ? 40 : 12;
            float a = (float)Math.toRadians((double)w.p(kind, "direction"));
            float block = w.p(kind, "block");
            directional(w, t, a, Math.max(1, Math.round(w.p(kind, "length") / 100.0F * (float)reach)), false);
            downhill(w, 1);
            float wx0 = (float)Math.cos((double)a);
            float wz0 = (float)Math.sin((double)a);

            for (int i = 0; i < h.length; i++) {
               float lee = clamp01(-(w.gx[i] * wx0 + w.gz[i] * wz0) * 2.0F);
               t[i] = h[i] + (Math.max(t[i], h[i] - 0.5F) - h[i]) * (1.0F - block * lee);
            }

            blend(w, t, s);
         }
         case STREAKS -> {
            // samples along one direction and raises low ground towards that average, drawing forms out along it
            directional(w, t, (float)Math.toRadians((double)w.p(kind, "direction")), Math.max(1, Math.round(w.p(kind, "length") / 100.0F * (float)(w.cs > 1.0F ? 40 : 12))), true);

            for (int i = 0; i < h.length; i++) {
               t[i] = Math.max(h[i], t[i]);
            }

            blend(w, t, s);
         }
         case HYDRAULIC -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case RIDGED_FLOWS -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case SOFT_FLOWS -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case ROCKY -> {
            thermal(w, s, ero(kind, w, "rock_slope") / 100.0F, 2 + Math.round(size * 4.0F), false);
            droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         }
         case HYDRAULIC_SEDIMENT -> {
            droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
            thermal(w, s * ero(kind, w, "thermal_amt"), (float)Math.tan(Math.toRadians((double)ero(kind, w, "thermal_slope"))), 3, true);
         }
         case SEDIMENT_FLOWS -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case THIN_FLOWS -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case WIDE_FLOWS -> droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         case EROSION -> {
            soften(w, s * ero(kind, w, "ageing") * 0.5F, 1);
            droplets(w, s, Math.round(ero(kind, w, "drops")), Math.round(ero(kind, w, "lifetime")), Math.round(ero(kind, w, "brush")), ero(kind, w, "inertia") / 100.0F, ero(kind, w, "capacity"), ero(kind, w, "erode") / 100.0F, ero(kind, w, "deposit") / 100.0F);
         }
         case FILL_SOFT -> {
            float len = w.p(kind, "length") / 100.0F;
            blur(w, h, t, Math.max(1, Math.round(len * (float)(w.cs > 1.0F ? 38 : 10))));

            for (int i = 0; i < h.length; i++) {
               float add = Math.max(0.0F, t[i] - h[i]) * (0.6F + 0.8F * len);
               t[i] = h[i] + add;
               w.sed[i] = w.sed[i] + add * clamp01(w.mask[i] * s);
            }

            blend(w, t, s);
         }
         case MUD -> {
            // mud settles into the low ground pass after pass and will not stay on steep slopes
            float len = w.p(kind, "length") / 100.0F;
            int passes = Math.max(1, Math.round(w.p(kind, "quality") / 4.0F));
            int r = Math.max(1, Math.round(len * (float)(w.cs > 1.0F ? 10 : 3)));
            float[] kept = h.clone();

            for (int p = 0; p < passes; p++) {
               blur(w, w.h, t, r);

               for (int i = 0; i < h.length; i++) {
                  float add = Math.max(0.0F, t[i] - w.h[i]) * len;
                  w.h[i] = w.h[i] + add * (1.0F - step(slope(w, i), 0.3F, 0.9F));
               }
            }

            for (int i = 0; i < h.length; i++) {
               t[i] = w.h[i];
               w.h[i] = kept[i];
               w.sed[i] = w.sed[i] + Math.max(0.0F, t[i] - kept[i]) * clamp01(w.mask[i] * s);
            }

            blend(w, t, s);
         }
      }
   }

   // ---------------------------------------------------------------- building blocks

   static void blend(Work w, float[] out, float s) {
      for (int i = 0; i < w.h.length; i++) {
         float m = w.mask[i] * s;
         if (m > 0.0F && out[i] == out[i]) {
            w.h[i] = w.h[i] + (out[i] - w.h[i]) * Math.min(1.0F, m);
         }
      }
   }

   /** Like blend, but lets the result reach right down to the waterline (shores). */
   static void blendRaw(Work w, float[] out, float s) {
      for (int i = 0; i < w.h.length; i++) {
         Cell c = w.cells == null ? null : w.cells[i];
         float m = (c == null ? w.mask[i] : (c.erosionMask ? 0.0F : strength(c))) * s * (w.mask[i] > 0.0F || w.h[i] - w.sea <= 5.0F ? 1.0F : 0.0F);
         if (m > 0.0F && out[i] == out[i] && w.h[i] > w.sea) {
            w.h[i] = w.h[i] + (out[i] - w.h[i]) * Math.min(1.0F, m);
         }
      }
   }

   /** The erosion engine's value `id` produced by an erosion filter's World Creator style controls. */
   static float ero(Kind kind, Work w, String id) {
      return switch (kind) {
         case HYDRAULIC -> switch (id) {
            case "drops" -> Math.min(300.0F, (20.0F + w.p(kind, "rain") * 200.0F) * (0.5F + w.p(kind, "iterations") / 300.0F));
            case "lifetime" -> Math.max(6.0F, (48.0F - w.p(kind, "evaporation") * 1.4F) * (0.6F + 0.4F * w.p(kind, "viscosity")));
            case "brush" -> 1.0F + (1.0F - w.p(kind, "viscosity")) * 2.0F + w.p(kind, "thermal_speed") * 1.5F;
            case "inertia" -> w.p(kind, "viscosity") * 50.0F;
            case "capacity" -> 2.0F + w.p(kind, "surface_erosion") * 6.0F;
            case "erode" -> w.p(kind, "surface_erosion") * 100.0F * (1.0F - 0.3F * w.p(kind, "irregularity"));
            case "deposit" -> (w.p(kind, "sediment_deposit") * 0.7F + w.p(kind, "sediment_fill") * 0.3F) * 100.0F;
            case "passes" -> Math.max(2.0F, 2.0F + w.p(kind, "iterations") / 300.0F * 18.0F * (1.0F - w.p(kind, "evaporation") / 60.0F));
            case "cut" -> Math.min(300.0F, (20.0F + w.p(kind, "surface_erosion") * 60.0F) * (0.5F + w.p(kind, "rain")));
            case "hierarchy" -> 40.0F + w.p(kind, "viscosity") * 60.0F + w.p(kind, "irregularity") * 30.0F;
            case "widen" -> w.p(kind, "thermal_speed") * 200.0F;
            case "fill" -> (w.p(kind, "sediment_fill") * 0.7F + w.p(kind, "sediment_deposit") * 0.3F) * 100.0F;
            default -> 0.0F;
         };
         case RIDGED_FLOWS -> switch (id) {
            case "drops" -> Math.min(300.0F, (20.0F + w.p(kind, "rain") * 250.0F) * (0.5F + w.p(kind, "iterations") / 60.0F));
            case "lifetime" -> Math.max(6.0F, 48.0F * (1.0F - w.p(kind, "flow_cutoff") * 0.6F) - w.p(kind, "evaporation") * 4.0F);
            case "brush" -> 1.0F + w.p(kind, "smoothness");
            case "inertia" -> w.p(kind, "viscosity") * 30.0F;
            case "capacity" -> 3.0F + w.p(kind, "depth") * 7.0F;
            case "erode" -> Math.min(300.0F, w.p(kind, "erosion") * 60.0F);
            case "deposit" -> Math.min(100.0F, w.p(kind, "sediment") * 15.0F);
            case "passes" -> Math.max(2.0F, (2.0F + w.p(kind, "iterations") / 60.0F * 18.0F) * (1.0F - w.p(kind, "flow_cutoff") * 0.4F) * (1.0F - w.p(kind, "evaporation") / 10.0F));
            case "cut" -> Math.min(300.0F, (30.0F + w.p(kind, "depth") * 60.0F * w.p(kind, "erosion")) * (0.5F + w.p(kind, "rain")));
            case "hierarchy" -> 100.0F + w.p(kind, "viscosity") * 60.0F;
            case "widen" -> w.p(kind, "smoothness") * 40.0F;
            case "fill" -> Math.min(100.0F, w.p(kind, "sediment") * 50.0F);
            default -> 0.0F;
         };
         case ROCKY -> switch (id) {
            case "drops" -> 30.0F + w.p(kind, "strength") * 60.0F;
            case "lifetime" -> 8.0F + w.p(kind, "step_size") * 20.0F;
            case "brush" -> 1.0F + w.p(kind, "sample_size") * 4.0F;
            case "inertia" -> 2.0F;
            case "capacity" -> 3.0F + w.p(kind, "depth") * 5.0F;
            case "erode" -> w.p(kind, "strength") * 60.0F;
            case "deposit" -> 15.0F;
            case "passes" -> 4.0F + w.p(kind, "step_size") * 8.0F;
            case "cut" -> w.p(kind, "strength") * (40.0F + w.p(kind, "depth") * 50.0F);
            case "hierarchy" -> 30.0F;
            case "widen" -> w.p(kind, "sample_size") * 80.0F;
            case "fill" -> 10.0F;
            case "rock_angle" -> (Math.round(w.p(kind, "sign")) == 1 ? 62.0F : 48.0F) - w.p(kind, "depth") * 12.0F;
            case "rock_slope" -> (Math.round(w.p(kind, "sign")) == 1 ? 200.0F : 120.0F) + w.p(kind, "depth") * 80.0F;
            default -> 0.0F;
         };
         case SOFT_FLOWS -> switch (id) {
            case "drops" -> 30.0F + Math.min(16.0F, 25.0F / w.p(kind, "depth")) * 25.0F;
            case "lifetime" -> 6.0F + w.p(kind, "max_length") / 300.0F * 42.0F;
            case "brush" -> Math.max(1.0F, 5.0F - w.p(kind, "precision") / 75.0F);
            case "inertia" -> 35.0F;
            case "capacity" -> 3.0F;
            case "erode" -> Math.min(300.0F, 35.0F * Math.min(16.0F, 25.0F / w.p(kind, "depth")));
            case "deposit" -> 50.0F + w.p(kind, "sediment") * 40.0F;
            case "passes" -> 2.0F + w.p(kind, "max_length") / 300.0F * 18.0F;
            case "cut" -> Math.min(300.0F, 22.0F * Math.min(16.0F, 25.0F / w.p(kind, "depth")));
            case "hierarchy" -> 45.0F;
            case "widen" -> Math.max(0.0F, 100.0F - w.p(kind, "precision") / 3.0F);
            case "fill" -> w.p(kind, "sediment") * 100.0F;
            default -> 0.0F;
         };
         case HYDRAULIC_SEDIMENT -> switch (id) {
            case "drops" -> 40.0F + w.p(kind, "rain") * 160.0F;
            case "lifetime" -> 10.0F + w.p(kind, "iterations") / 500.0F * 30.0F;
            case "brush" -> 3.0F;
            case "inertia" -> 5.0F;
            case "capacity" -> 2.0F + w.p(kind, "max_erosion") * 4.0F;
            case "erode" -> Math.min(300.0F, w.p(kind, "surface_erosion") * 7.0F);
            case "deposit" -> 70.0F;
            case "passes" -> 2.0F + w.p(kind, "iterations") / 500.0F * 18.0F;
            case "cut" -> Math.min(300.0F, w.p(kind, "surface_erosion") * 5.0F * (0.6F + 0.4F * w.p(kind, "max_erosion")) * (0.6F + 0.8F * w.p(kind, "rain")));
            case "hierarchy" -> 70.0F;
            case "widen" -> w.p(kind, "thermal_strength") * 120.0F;
            case "fill" -> 60.0F;
            case "thermal_slope" -> w.p(kind, "thermal_slope");
            case "layers" -> w.p(kind, "layer_strength");
            case "thermal_amt" -> Math.min(1.0F, w.p(kind, "thermal_strength") * 1.5F);
            default -> 0.0F;
         };
         case SEDIMENT_FLOWS -> switch (id) {
            case "drops" -> Math.min(300.0F, (20.0F + w.p(kind, "rain") * 400.0F) * Math.min(1.6F, 0.6F + 0.2F * w.p(kind, "peaks")));
            case "lifetime" -> 8.0F + w.p(kind, "initial_water") * 40.0F;
            case "brush" -> 1.0F + w.p(kind, "smoothing") * 4.0F;
            case "inertia" -> (1.0F - w.p(kind, "friction")) * 60.0F;
            case "capacity" -> 1.0F + w.p(kind, "transport") * 4.5F;
            case "erode" -> 40.0F * (1.0F - w.p(kind, "shape_protection") * 0.8F) * (0.6F + 0.8F * w.p(kind, "downcutting"));
            case "deposit" -> Math.min(100.0F, w.p(kind, "deposition") * 80.0F * (1.0F - w.p(kind, "sediment_loss") * 0.5F));
            case "passes" -> Math.min(60.0F, 2.0F + w.p(kind, "peaks") * 1.5F + w.p(kind, "initial_water") * 6.0F);
            case "cut" -> Math.min(300.0F, w.p(kind, "downcutting") * 100.0F * (1.0F - w.p(kind, "shape_protection") * 0.8F) * (0.6F + 0.8F * w.p(kind, "rain")));
            case "hierarchy" -> 40.0F + (1.0F - w.p(kind, "friction")) * 40.0F;
            case "widen" -> w.p(kind, "smoothing") * 100.0F;
            case "fill" -> Math.min(100.0F, w.p(kind, "deposition") * 50.0F * (1.0F - w.p(kind, "sediment_loss") * 0.5F) * (0.6F + 0.4F * w.p(kind, "transport")));
            default -> 0.0F;
         };
         case THIN_FLOWS -> switch (id) {
            case "drops" -> 30.0F + w.p(kind, "rain") * 190.0F;
            case "lifetime" -> Math.max(6.0F, (6.0F + w.p(kind, "max_length") / 300.0F * 42.0F * (1.0F - w.p(kind, "evaporation") * 0.5F)) * (0.6F + 0.8F * w.p(kind, "initial_water")));
            case "brush" -> 1.0F;
            case "inertia" -> (1.0F - w.p(kind, "friction")) * 30.0F * (0.5F + w.p(kind, "acceleration"));
            case "capacity" -> 2.0F + w.p(kind, "transport") * 4.0F * (0.5F + w.p(kind, "density"));
            case "erode" -> Math.min(300.0F, 70.0F * w.p(kind, "erosion_mult"));
            case "deposit" -> Math.min(100.0F, 25.0F * w.p(kind, "deposition_mult"));
            case "passes" -> Math.min(60.0F, (2.0F + w.p(kind, "initial_water") * 12.0F + w.p(kind, "max_length") / 300.0F * 6.0F) * (1.0F - w.p(kind, "evaporation") * 0.4F) * (0.7F + 0.6F * w.p(kind, "acceleration")));
            case "cut" -> Math.min(300.0F, 75.0F * w.p(kind, "erosion_mult") * (0.6F + 0.8F * w.p(kind, "rain")) * (0.7F + 0.6F * w.p(kind, "density")));
            case "hierarchy" -> 120.0F + (1.0F - w.p(kind, "friction")) * 60.0F;
            case "widen" -> 0.0F;
            case "fill" -> Math.min(100.0F, w.p(kind, "deposition_mult") * 50.0F * (0.6F + 0.4F * w.p(kind, "transport")));
            default -> 0.0F;
         };
         case WIDE_FLOWS -> switch (id) {
            case "drops" -> 20.0F + w.p(kind, "rain") * 170.0F;
            case "lifetime" -> 8.0F + w.p(kind, "initial_water") * 36.0F;
            case "brush" -> 5.0F;
            case "inertia" -> w.p(kind, "inertia") * 60.0F;
            case "capacity" -> 2.0F + w.p(kind, "transport") * 3.0F;
            case "erode" -> Math.min(300.0F, 50.0F * w.p(kind, "erosion_mult"));
            case "deposit" -> Math.min(100.0F, 50.0F * w.p(kind, "deposition_mult") * (1.0F - w.p(kind, "sediment_loss") * 0.5F));
            case "passes" -> 2.0F + w.p(kind, "initial_water") * 18.0F;
            case "cut" -> Math.min(300.0F, 30.0F * w.p(kind, "erosion_mult") * (0.6F + 0.8F * w.p(kind, "rain")));
            case "hierarchy" -> 30.0F + w.p(kind, "inertia") * 40.0F;
            case "widen" -> 170.0F;
            case "fill" -> Math.min(100.0F, w.p(kind, "deposition_mult") * 50.0F * (1.0F - w.p(kind, "sediment_loss") * 0.5F) * (0.6F + 0.4F * w.p(kind, "transport")));
            default -> 0.0F;
         };
         case EROSION -> switch (id) {
            case "drops" -> Math.min(300.0F, (20.0F + w.p(kind, "detail") * 400.0F) * Math.min(2.0F, 0.6F + w.p(kind, "duration") / 50.0F));
            case "lifetime" -> 10.0F + w.p(kind, "meandering") * 30.0F;
            case "brush" -> 2.0F + Math.min(3.0F, w.p(kind, "valley_scale") / 1000.0F);
            case "inertia" -> w.p(kind, "meandering") * 50.0F;
            case "capacity" -> 2.0F + w.p(kind, "hierarchy") * 4.0F;
            case "erode" -> Math.min(300.0F, (40.0F + w.p(kind, "detail") * 80.0F) * (0.5F + w.p(kind, "downcutting")));
            case "deposit" -> w.p(kind, "fill_share") * 50.0F;
            case "passes" -> Math.min(60.0F, 2.0F + w.p(kind, "duration") * 0.6F);
            case "cut" -> w.p(kind, "downcutting") * 100.0F * (0.8F + 0.4F * w.p(kind, "detail"));
            case "hierarchy" -> w.p(kind, "hierarchy") * 150.0F * (1.2F - 0.4F * w.p(kind, "meandering"));
            case "widen" -> Math.min(200.0F, w.p(kind, "valley_scale") / 1000.0F * 50.0F);
            case "fill" -> w.p(kind, "fill_share") * 66.0F;
            case "ageing" -> w.p(kind, "ageing") * 1.25F;
            default -> 0.0F;
         };
         default -> 0.0F;
      };
   }

   /** One noise filter's value (0 .. 1) at a column, read at (fx, fz) in the tile's columns. */
   static float noiseValue(Kind kind, Work w, float fx, float fz, int x, int z, int i, float scale, int oct, int fractal) {
      float v;
      switch (kind) {
         case NOISE_BILLOW -> v = Math.abs(fbm(w, fx, fz, scale, oct) - 0.5F) * 3.2F + 0.25F;
         case NOISE_RIDGED -> v = ridged(w, fx, fz, scale, oct);
         case NOISE_PERLIN -> v = fbm(w, fx, fz, scale, oct);
         case NOISE_SIMPLEX -> {
            float gx = wx(w, fx) * 0.866F + wz(w, fz) * 0.5F;
            float gz = wz(w, fz) * 0.866F - wx(w, fx) * 0.5F;
            float sum = 0.0F;
            float a = 1.0F;
            float tot = 0.0F;
            float sc = scale;
            for (int o = 0; o < oct; o++) {
               sum += perlinAt(w, gx / sc, gz / sc, 30 + o) * a;
               tot += a;
               a *= w.gain;
               sc /= w.lac;
            }
            v = sum / tot;
         }
         case NOISE_VALUE -> v = value(w, fx, fz, scale, oct);
         case NOISE_WHITE -> v = hash(w, x, z, 9);
         case NOISE_VORONOI -> {
            float sum = 0.0F;
            float a = 1.0F;
            float tot = 0.0F;
            float sc = scale;
            for (int o = 0; o < oct; o++) {
               worleyAt(w, wx(w, fx) + (float)o * 131.0F, wz(w, fz) - (float)o * 97.0F, sc);
               sum += Math.min(1.0F, w.f1) * a;
               tot += a;
               a *= w.gain;
               sc /= w.lac;
               if (sc < 1.5F) {
                  break;
               }
            }
            v = sum / tot;
         }
         case NOISE_WAVE -> v = 0.5F + 0.5F * (float)Math.sin((double)((wx(w, fx) * 0.8F + wz(w, fz) * 0.6F) / scale * 6.2832F + (fbm(w, fx, fz, scale * 3.0F, oct) - 0.5F) * 6.0F));
         default -> {
            // phasor: waves along a slowly turning direction; gabor: noise stretched along a slowly turning direction.
            // Each octave is finer by the lacunarity and weaker by the gain.
            float sum = 0.0F;
            float amp = 1.0F;
            float tot = 0.0F;
            float sc = scale;
            for (int o = 0; o < oct; o++) {
               float gx = wx(w, fx);
               float gz = wz(w, fz);
               float layer;
               if (kind == Kind.NOISE_PHASOR) {
                  float a = perlin(w, fx, fz, sc * 5.0F, 7 + o) * 6.2832F;
                  layer = 0.5F + 0.5F * (float)Math.sin((double)((gx * (float)Math.cos((double)a) + gz * (float)Math.sin((double)a)) / sc * 6.2832F));
               } else {
                  float a = perlin(w, fx, fz, sc * 6.0F, 8 + o) * 3.1416F;
                  float ca = (float)Math.cos((double)a);
                  float sa = (float)Math.sin((double)a);
                  layer = perlinAt(w, (gx * ca + gz * sa) / sc, (-gx * sa + gz * ca) / (sc * 0.2F), 11 + o);
               }
               sum += layer * amp;
               tot += amp;
               amp *= w.gain;
               sc /= w.lac;
               // the narrow way of a gabor or phasor octave must stay a few blocks wide, or it breaks into lone spikes
               if ((kind == Kind.NOISE_PHASOR ? sc : sc * 0.2F) * w.cs < 4.0F) {
                  break;
               }
            }
            v = sum / tot;
         }
      }

      if (fractal == 2 && kind != Kind.NOISE_RIDGED) {
         v = 1.0F - Math.abs(v * 2.0F - 1.0F);
      }

      return v;
   }
}
