package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;

/**
 * Boulders in rapids and below waterfalls. The wider the river and the taller its falls, the larger they are and the more of them;
 * water always passes on both sides, so a brook has none, and none lies at the lip of a fall, where it would dam it.
 */
final class RiverBoulders {
   /** One boulder at most to a square of so many blocks: small ones for every river, large ones for wide rivers. */
   private static final int[] SQUARES = {7, 15};
   /** The narrowest river that has boulders of each size, how far its banks are looked for, and how far up and down it its falls are. */
   private static final int[] NARROWEST = {6, 14};
   private static final int BANK = 24, NEAR = 8;

   private RiverBoulders() {
   }

   /** Its middle, half how wide it is at its foot, where that lies and how high it stands over it. */
   private record Boulder(float x, float z, float half, float foot, float high) {
   }

   /** The least room between two boulders (blocks): they lie apart, and the water runs between them. */
   private static final float APART = 3.0F;

   static void place(ChunkAccess chunk, GeneratorContext ctx, Cell[] cells) {
      int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
      Map<Long, Boulder> known = new HashMap<>(), kept = new HashMap<>();
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         int water = RiverFalls.level(ctx, cells[i]);
         if (water < 0 || !cells[i].terrain.isRiver()) {
            continue;
         }
         int x = x0 + (i & 15), z = z0 + (i >> 4);
         float top = -1.0F;
         for (int size = 0; size < SQUARES.length; size++) {
            int square = SQUARES[size], sx = Math.floorDiv(x, square), sz = Math.floorDiv(z, square);
            for (int k = 0; k < 9; k++) {
               int ax = sx + k % 3 - 1, az = sz + k / 3 - 1;
               long key = key(ax, az, size);
               if (!kept.containsKey(key)) {
                  kept.put(key, alone(ctx, known, ax, az, size));
               }
               Boulder b = kept.get(key);
               if (b != null) {
                  float dx = x + 0.5F - b.x, dz = z + 0.5F - b.z, d = (dx * dx + dz * dz) / (b.half * b.half);
                  if (d < 0.8F + 0.4F * hash(x, z, 6)) {
                     // (a dome: straight up from the bed to over the water, those in deep lakes were posts)
                     top = Math.max(top, b.foot + b.high * (float)Math.sqrt(Math.max(0.0F, 1.0F - 0.92F * d)));
                  }
               }
            }
         }
         int ground = ctx.levels.scale(cells[i].height), high = (int)Math.floor(top);
         if (high <= ground || !chunk.getBlockState(at.set(x, water + 4, z)).isAir()) {
            continue;
         }
         BlockState rock = rock(chunk, at, x, z, ground);
         for (int y = ground + 1; y <= high; y++) {
            BlockState state = chunk.getBlockState(at.set(x, y, z));
            if (state.isAir() || !state.getFluidState().isEmpty() || !state.blocksMotion() || state.is(Blocks.ICE)) {
               chunk.setBlockState(at, rock, false);
            }
         }
      }
   }

   private static long key(int sx, int sz, int size) {
      return ((long)sx << 32 ^ sz & 0xFFFFFFFFL) * 2L + size;
   }

   private static Boulder at(GeneratorContext ctx, Map<Long, Boulder> known, int sx, int sz, int size) {
      long key = key(sx, sz, size);
      if (!known.containsKey(key)) {
         known.put(key, boulder(ctx, sx, sz, size));
      }
      return known.get(key);
   }

   /** The boulder of a square, if no larger one lies too near it. */
   private static Boulder alone(GeneratorContext ctx, Map<Long, Boulder> known, int sx, int sz, int size) {
      Boulder own = at(ctx, known, sx, sz, size);
      if (own == null) {
         return null;
      }
      for (int other = 0; other < SQUARES.length; other++) {
         int ox = Math.floorDiv((int)Math.floor(own.x), SQUARES[other]), oz = Math.floorDiv((int)Math.floor(own.z), SQUARES[other]);
         for (int k = 0; k < 25; k++) {
            Boulder b = at(ctx, known, ox + k % 5 - 2, oz + k / 5 - 2, other);
            if (b == null || b.equals(own) || b.half < own.half || b.half == own.half && b.x < own.x) {
               continue;
            }
            float dx = b.x - own.x, dz = b.z - own.z, least = 1.1F * (b.half + own.half) + APART;
            if (dx * dx + dz * dz < least * least) {
               return null;
            }
         }
      }
      return own;
   }

   /** The rock that lies under the river there. */
   private static BlockState rock(ChunkAccess chunk, MutableBlockPos at, int x, int z, int ground) {
      for (int y = ground; y > ground - 14; y--) {
         BlockState state = chunk.getBlockState(at.set(x, y, z));
         if (state.is(BlockTags.BASE_STONE_OVERWORLD)) {
            return state;
         }
      }
      return Blocks.STONE.defaultBlockState();
   }

   private static Boulder boulder(GeneratorContext ctx, int sx, int sz, int size) {
      int square = SQUARES[size];
      float x = (sx + 0.15F + 0.7F * hash(sx, sz, 1 + 20 * size)) * square, z = (sz + 0.15F + 0.7F * hash(sx, sz, 2 + 20 * size)) * square;
      int cx = (int)Math.floor(x), cz = (int)Math.floor(z), here = water(ctx, cx, cz);
      if (here < 0) {
         return null;
      }
      // how wide the river is, the narrowest way across, and how far the nearer bank is
      float wide = 2.0F * BANK, bank = BANK;
      int[][] ways = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
      for (int[] way : ways) {
         float step = way[0] != 0 && way[1] != 0 ? 1.4142F : 1.0F, one = step * wet(ctx, cx, cz, way[0], way[1], step), other = step * wet(ctx, cx, cz, -way[0], -way[1], step);
         if (one + other < wide) {
            wide = one + other;
            bank = Math.min(one, other);
         }
      }
      if (wide < NARROWEST[size]) {
         return null;
      }
      // the falls near it: what comes down from above, and whether the water drops right behind it
      int above = here, below = here;
      for (int d = 0; d < 8; d++) {
         int dx = d < 3 ? 1 : d < 6 ? -1 : 0, dz = d % 3 == 1 ? 1 : d % 3 == 2 ? -1 : 0;
         if (d >= 6) {
            dz = d == 6 ? 1 : -1;
         }
         for (int far = 2; far <= NEAR; far += 2) {
            int there = water(ctx, cx + far * dx, cz + far * dz);
            if (there >= 0) {
               above = Math.max(above, there);
               below = far <= 4 ? Math.min(below, there) : below;
            }
         }
      }
      int fall = above - here;
      if (here - below > 1 || hash(sx, sz, 3 + 20 * size) > (fall == 0 ? here > below ? 0.1F : 0.02F : Math.min(0.6F, 0.12F + 0.06F * fall + 0.004F * wide))) {
         return null;
      }
      float chance = hash(sx, sz, 4 + 20 * size), most = Math.min(0.17F * wide, 1.0F + 0.35F * fall + 0.05F * wide);
      float half = Math.max(0.75F, most * (0.45F + 0.55F * chance));
      float foot = ctx.levels.scale(BankGround.cell(ctx, cx, cz).height), deep = here - foot, high = deep + 0.6F + Math.min(0.9F * half, 3.5F) * (0.5F + 0.5F * hash(sx, sz, 5 + 20 * size));
      // one that stands out of the water is wide enough for its height; where there is no room for that it stays under it
      float need = 0.62F * high;
      // (in wide water one in three is as large as that takes)
      if (need > (chance > 0.66F ? 2.2F : 1.35F) * Math.max(half, most) || bank < Math.max(half, need) + 1.5F) {
         half = Math.max(half, 1.2F);
         high = Math.min(1.25F * half, deep - 1.3F);
      } else {
         half = Math.max(half, need);
      }
      // (the water passes between it and the bank, or it does not lie there)
      if (high < 0.9F || bank < half + 1.5F) {
         return null;
      }
      return new Boulder(x, z, half, foot + 0.4F, high);
   }

   /** How many steps the river goes on that way. */
   private static int wet(GeneratorContext ctx, int x, int z, int dx, int dz, float step) {
      int n = 0;
      while ((n + 1) * step <= BANK && water(ctx, x + (n + 1) * dx, z + (n + 1) * dz) >= 0) {
         n++;
      }
      return n;
   }

   private static int water(GeneratorContext ctx, int x, int z) {
      return RiverFalls.level(ctx, ctx.filteredChunkCache.getFilteredChunk(x >> 4, z >> 4)[(z & 15) * 16 + (x & 15)]);
   }

   private static float hash(int x, int z, int salt) {
      int h = x * 0x2C1B3C6D ^ z * 0x297A2D39 ^ salt * 0x9E3779B9;
      h = (h ^ h >>> 15) * 0x2C1B3C6D;
      h = (h ^ h >>> 12) * 0x297A2D39;
      return (h >>> 8 & 0xFFFF) / 65535.0F;
   }
}
