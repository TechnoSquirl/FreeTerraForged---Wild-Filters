package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;



/** The noise filters are made with. */
public final class FilterNoise {
   private FilterNoise() {
   }

   // ---------------------------------------------------------------- noise, by world position

   static float wx(Work w, float x) {
      return (float)w.x0 + x;
   }

   static float wz(Work w, float z) {
      return (float)w.z0 + z;
   }

   static long mix(long v) {
      v = (v ^ v >>> 33) * 0xFF51AFD7ED558CCDL;
      v = (v ^ v >>> 33) * 0xC4CEB9FE1A85EC53L;
      return v ^ v >>> 33;
   }

   static float hash2(int x, int z, int seed) {
      long v = mix((long)x * 0x9E3779B97F4A7C15L ^ (long)z * 0xC2B2AE3D27D4EB4FL ^ (long)seed * 0x165667B19E3779F9L);
      return (float)(v >>> 40) / 16777216.0F;
   }

   static float hashInt(int v, int seed) {
      return hash2(v, 7, seed);
   }

   static float hash(Work w, int x, int z, int salt) {
      return hash2(w.x0 + x, w.z0 + z, w.seed + w.salt + salt);
   }

   static float fade(float t) {
      return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
   }

   /** Gradient noise at a point already divided by its scale, 0 to 1. */
   static final float[] TURN_COS = new float[8];
   static final float[] TURN_SIN = new float[8];

   static {
      for (int i = 0; i < 8; i++) {
         TURN_COS[i] = (float)Math.cos(0.55 + i * 0.83);
         TURN_SIN[i] = (float)Math.sin(0.55 + i * 0.83);
      }
   }

   static float perlinAt(Work w, float ux, float uz, int salt) {
      // every layer of noise is laid over the world at its own angle, so none lines up with the block grid or with another
      int turn = Math.floorMod(salt, 8);
      float fx = ux * TURN_COS[turn] - uz * TURN_SIN[turn];
      float fz = ux * TURN_SIN[turn] + uz * TURN_COS[turn];
      int ix = (int)Math.floor((double)fx);
      int iz = (int)Math.floor((double)fz);
      float tx = fx - (float)ix;
      float tz = fz - (float)iz;
      int sd = w.seed + w.salt + salt;
      float a = grad(ix, iz, sd, tx, tz);
      float b = grad(ix + 1, iz, sd, tx - 1.0F, tz);
      float c = grad(ix, iz + 1, sd, tx, tz - 1.0F);
      float d = grad(ix + 1, iz + 1, sd, tx - 1.0F, tz - 1.0F);
      float u = fade(tx);
      float v = fade(tz);
      float r = a + (b - a) * u + (c + (d - c) * u - (a + (b - a) * u)) * v;
      return clamp01(0.5F + r * 0.7071F);
   }

   static float grad(int ix, int iz, int seed, float dx, float dz) {
      float a = hash2(ix, iz, seed) * 6.2831855F;
      return (float)Math.cos((double)a) * dx + (float)Math.sin((double)a) * dz;
   }

   static float perlin(Work w, float x, float z, float scale, int salt) {
      return perlinAt(w, wx(w, x) / scale, wz(w, z) / scale, salt);
   }

   static float fbm(Work w, float x, float z, float scale, int octaves) {
      float sum = 0.0F;
      float amp = 1.0F;
      float total = 0.0F;

      for (int o = 0; o < octaves; o++) {
         sum += perlin(w, x, z, scale, 40 + o) * amp;
         total += amp;
         amp *= w.gain;
         scale /= w.lac;
         if (scale < 1.5F) {
            break;
         }
      }

      return sum / total;
   }

   static float ridged(Work w, float x, float z, float scale, int octaves) {
      float sum = 0.0F;
      float amp = 1.0F;
      float total = 0.0F;

      for (int o = 0; o < octaves; o++) {
         float v = 1.0F - Math.abs(perlin(w, x, z, scale, 60 + o) - 0.5F) * 2.0F;
         sum += v * v * amp;
         total += amp;
         amp *= w.gain;
         scale /= w.lac;
         if (scale < 1.5F) {
            break;
         }
      }

      return sum / total;
   }

   static float value(Work w, float x, float z, float scale, int octaves) {
      float sum = 0.0F;
      float amp = 1.0F;
      float total = 0.0F;

      for (int o = 0; o < octaves; o++) {
         // turned off the block grid and bent by a second noise, or the squares it is made of show through
         float ux = wx(w, x) / scale;
         float uz = wz(w, z) / scale;
         float fx = ux * TURN_COS[o & 7] - uz * TURN_SIN[o & 7] + (perlinAt(w, ux * 0.9F, uz * 0.9F, 85 + o) - 0.5F) * 1.4F;
         float fz = ux * TURN_SIN[o & 7] + uz * TURN_COS[o & 7] + (perlinAt(w, ux * 0.9F + 7.3F, uz * 0.9F - 3.1F, 86 + o) - 0.5F) * 1.4F;
         int ix = (int)Math.floor((double)fx);
         int iz = (int)Math.floor((double)fz);
         float u = fade(fx - (float)ix);
         float v = fade(fz - (float)iz);
         int sd = w.seed + w.salt + 80 + o;
         float a = hash2(ix, iz, sd);
         float b = hash2(ix + 1, iz, sd);
         float c = hash2(ix, iz + 1, sd);
         float d = hash2(ix + 1, iz + 1, sd);
         sum += (a + (b - a) * u + (c + (d - c) * u - (a + (b - a) * u)) * v) * amp;
         total += amp;
         amp *= w.gain;
         scale /= w.lac;
         if (scale < 1.5F) {
            break;
         }
      }

      return sum / total;
   }

   /** Nearest feature point of a jittered grid: f1 (distance / scale), the offset to it in blocks and two hashes of its cell. */
   static void worley(Work w, int i, float scale) {
      worleyAt(w, (float)(w.x0 + i % w.n), (float)(w.z0 + i / w.n), scale);
   }

   /** As worley, at any position (in this scale's columns, lined up with the world). */
   static void worleyAt(Work w, float wxp, float wzp, float scale) {
      float gx = wxp / scale;
      float gz = wzp / scale;
      int ix = (int)Math.floor((double)gx);
      int iz = (int)Math.floor((double)gz);
      float best = Float.MAX_VALUE;
      int sd = w.seed + w.salt + 90;

      for (int dz = -1; dz <= 1; dz++) {
         for (int dx = -1; dx <= 1; dx++) {
            int cx = ix + dx;
            int cz = iz + dz;
            float px = (float)cx + 0.15F + 0.7F * hash2(cx, cz, sd);
            float pz = (float)cz + 0.15F + 0.7F * hash2(cx, cz, sd + 1);
            float ddx = gx - px;
            float ddz = gz - pz;
            float d2 = ddx * ddx + ddz * ddz;
            if (d2 < best) {
               best = d2;
               w.px = ddx * scale;
               w.pz = ddz * scale;
               w.cellHash = hash2(cx, cz, sd + 2);
               w.cellHash2 = hash2(cx, cz, sd + 3);
            }
         }
      }

      w.f1 = (float)Math.sqrt((double)best);
   }

   static float sample(Work w, float x, float z) {
      int n = w.n;
      x = Math.max(0.0F, Math.min((float)n - 1.001F, x));
      z = Math.max(0.0F, Math.min((float)n - 1.001F, z));
      int ix = (int)x;
      int iz = (int)z;
      float fx = x - (float)ix;
      float fz = z - (float)iz;
      int i = iz * n + ix;
      float[] h = w.h;
      return h[i] * (1.0F - fx) * (1.0F - fz) + h[i + 1] * fx * (1.0F - fz) + h[i + n] * (1.0F - fx) * fz + h[i + n + 1] * fx * fz;
   }
}
