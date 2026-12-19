package etcodehome.freeterraforged.world.worldgen.biome;

import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

/**
 * Ragged biome edges. Each column has one biome, so the ground changes on a hard line wherever two biomes meet unless
 * the edge itself wanders. A biome lookup (in 4-block biome cells) is moved by an offset that varies smoothly across
 * the land, up to DITHER cells (4: 16 blocks), with a little jitter per cell: an edge becomes an interleaved band about 40
 * blocks wide. Inside a biome nothing changes, and only which biome a cell gets changes, never the terrain. Rivers, oceans and
 * beaches are never moved or moved into, so no water biome lands on dry ground.
 */
public final class BiomeDither {
   public static final float DITHER = 4.0F;

   private BiomeDither() {
   }

   public static boolean water(Holder<Biome> biome) {
      return biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH) || biome.is(BiomeTags.IS_DEEP_OCEAN);
   }

   /** The offset (in biome cells) for the lookup at cell x, z along one axis (0 = x, 1 = z). */
   public static int offset(int x, int z, int axis) {
      // value noise rarely leaves -0.5..0.5, so it is stretched to use the whole range: broad lobes from the coarse
      // octave, fingers from the finer one, and a cell of jitter so the band interleaves rather than wavers
      float smooth = value(x / 6.0F, z / 6.0F, 11 + axis) * 0.6F + value(x / 2.5F, z / 2.5F, 23 + axis) * 0.4F;
      smooth = Math.max(-1.0F, Math.min(1.0F, smooth * 2.2F));
      return Math.round(smooth * DITHER + (hash(x, z, 3 + axis) - 0.5F) * 2.0F);
   }

   private static float value(float x, float z, int salt) {
      int x0 = (int)Math.floor(x);
      int z0 = (int)Math.floor(z);
      float fx = x - x0;
      float fz = z - z0;
      fx = fx * fx * (3.0F - 2.0F * fx);
      fz = fz * fz * (3.0F - 2.0F * fz);
      float a = hash(x0, z0, salt);
      float b = hash(x0 + 1, z0, salt);
      float c = hash(x0, z0 + 1, salt);
      float d = hash(x0 + 1, z0 + 1, salt);
      return (a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz) * 2.0F - 1.0F;
   }

   private static float hash(int x, int z, int salt) {
      long h = (long)x * 341873128712L + (long)z * 132897987541L + (long)salt * 2654435761L;
      h ^= h >>> 33;
      h *= -49064778989728563L;
      h ^= h >>> 33;
      h *= -4265267296055464877L;
      h ^= h >>> 33;
      return (float)(h >>> 40) / (float)(1L << 24);
   }
}
