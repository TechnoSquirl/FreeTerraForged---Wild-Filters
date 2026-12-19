package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.Comparator;
import java.util.stream.IntStream;

import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap.Types;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;

/**
 * The ground of the country comes down to the water. A river's bank is a slope, and slopes lose their soil to bare rock: every river
 * had a band of rock along it whatever the land round it was. Bare ground by a river takes the ground of the nearest place beyond
 * it that has any, as often as the land out there has: in country that is half rock the banks are half rock too. A real cliff stays rock.
 */
final class BankGround {
   /** How far from the water (blocks) bare ground is covered, how far from there ground is looked for, and how steep (blocks from one column to the next) is a cliff. */
   private static final int BANK = 11, FROM = 14, CLIFF = 4;
   private static final int[] NEAREST = nearest();

   private BankGround() {
   }

   static void place(WorldGenLevel level, ChunkAccess chunk, GeneratorContext ctx) {
      int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
      boolean any = false;
      for (int k = 0; k < 9 && !any; k++) {
         for (Cell c : ctx.filteredChunkCache.getFilteredChunk(chunk.getPos().x + k % 3 - 1, chunk.getPos().z + k / 3 - 1)) {
            if (RiverFalls.level(ctx, c) >= 0 && c.terrain.isRiver()) {
               any = true;
               break;
            }
         }
      }
      if (!any) {
         return;
      }
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         int x = x0 + (i & 15), z = z0 + (i >> 4);
         Cell c = cell(ctx, x, z);
         if (c.ice != 0.0F || RiverFalls.level(ctx, c) >= 0 || !byRiver(ctx, x, z) || cliff(ctx, c, x, z)) {
            continue;
         }
         int top = chunk.getHeight(Types.OCEAN_FLOOR_WG, x & 15, z & 15);
         if (!bare(chunk.getBlockState(at.set(x, top, z))) || !chunk.getBlockState(at.set(x, top + 1, z)).isAir()) {
            continue;
         }
         if (patch(x, z) < 1.1F * soil(level, ctx, at, x, z) - 0.05F) {
            cover(level, chunk, ctx, at, x, top, z);
         }
      }
   }

   /** How much of the dry land some way off has soil or sand on it, 0 to 1. */
   private static float soil(WorldGenLevel level, GeneratorContext ctx, MutableBlockPos at, int x, int z) {
      int dry = 0, soil = 0;
      for (int k = 0; k < 16; k++) {
         double turn = k * Math.PI / 8.0;
         int ox = x + (int)Math.round((FROM + 1) * Math.cos(turn)), oz = z + (int)Math.round((FROM + 1) * Math.sin(turn));
         Cell c = cell(ctx, ox, oz);
         if (c.ice != 0.0F || c.terrain.isRiver() || RiverFalls.level(ctx, c) >= 0 || byRiver(ctx, ox, oz)) {
            continue;
         }
         ChunkAccess there = level.getChunk(ox >> 4, oz >> 4);
         dry++;
         soil += bare(there.getBlockState(at.set(ox, there.getHeight(Types.OCEAN_FLOOR_WG, ox & 15, oz & 15), oz))) ? 0 : 1;
      }
      return dry == 0 ? 1.0F : soil / (float)dry;
   }

   /** Smooth noise in patches of some eight blocks, 0 to 1 and spread evenly. */
   static float patch(int x, int z) {
      float v = 0.7F * RiverBars.noise(x, z, 8.0F, 61) + 0.3F * RiverBars.noise(x, z, 3.0F, 67);
      return Math.clamp((v - 0.2F) / 0.6F, 0.0F, 1.0F);
   }

   private static void cover(WorldGenLevel level, ChunkAccess chunk, GeneratorContext ctx, MutableBlockPos at, int x, int top, int z) {
      for (int packed : NEAREST) {
         int ox = x + (packed >> 8) - FROM, oz = z + (packed & 255) - FROM;
         Cell c = cell(ctx, ox, oz);
         if (c.ice != 0.0F || RiverFalls.level(ctx, c) >= 0) {
            continue;
         }
         ChunkAccess there = level.getChunk(ox >> 4, oz >> 4);
         int from = there.getHeight(Types.OCEAN_FLOOR_WG, ox & 15, oz & 15);
         BlockState ground = there.getBlockState(at.set(ox, from, oz));
         if (!ground.is(BlockTags.DIRT) && !ground.is(Blocks.PACKED_MUD) && !ground.is(BlockTags.SAND) && !ground.is(Blocks.SNOW_BLOCK)) {
            continue;
         }
         Holder<Biome> biome = level.getBiome(at);
         if (biome.is(BiomeTags.IS_RIVER) || biome.unwrapKey().map(key -> key.location().getPath().contains("river")).orElse(false)) {
            continue;
         }
         for (int deep = 0; deep < 3; deep++) {
            BlockState put = there.getBlockState(at.set(ox, from - deep, oz));
            if (bare(put) || !put.blocksMotion() || !put.getFluidState().isEmpty()) {
               return;
            }
            if (bare(chunk.getBlockState(at.set(x, top - deep, z))) && chunk.getBlockState(at.set(x, top - deep - 1, z)).blocksMotion()) {
               chunk.setBlockState(at.set(x, top - deep, z), put, false);
            }
         }
         return;
      }
   }

   /** Rock, of whatever mod: anything solid that is no soil, sand, gravel, clay, mud, snow or ice. */
   static boolean bare(BlockState s) {
      return s.blocksMotion() && s.getFluidState().isEmpty() && !s.is(BlockTags.DIRT) && !s.is(BlockTags.SAND) && !s.is(BlockTags.ICE) && !s.is(BlockTags.SNOW) && !s.is(Blocks.GRAVEL)
         && !s.is(Blocks.CLAY) && !s.is(Blocks.MUD) && !s.is(Blocks.PACKED_MUD);
   }

   private static boolean byRiver(GeneratorContext ctx, int x, int z) {
      for (int packed : NEAREST) {
         int dx = (packed >> 8) - FROM, dz = (packed & 255) - FROM;
         if (dx * dx + dz * dz > BANK * BANK) {
            return false;
         }
         Cell c = cell(ctx, x + dx, z + dz);
         if (c.terrain.isRiver() && RiverFalls.level(ctx, c) >= 0) {
            return true;
         }
      }
      return false;
   }

   private static boolean cliff(GeneratorContext ctx, Cell c, int x, int z) {
      return step(ctx, c, x, z) >= CLIFF;
   }

   /**
    * How steep it is (blocks from one column to the next) across a place, not just to one side of it: level ground at the top of a cliff or at its
    * foot is level ground, with soil on it. (Any drop beside it made it a cliff, and bare rock lay along the edge of every one.)
    */
   static int step(GeneratorContext ctx, Cell c, int x, int z) {
      int here = ctx.levels.scale(c.height), most = 0;
      for (int axis = 0; axis < 2; axis++) {
         int least = Integer.MAX_VALUE;
         for (int d = -1; d <= 1; d += 2) {
            Cell o = cell(ctx, x + (axis == 0 ? d : 0), z + (axis == 0 ? 0 : d));
            least = Math.min(least, Math.abs(here - Math.max(ctx.levels.scale(o.height), RiverFalls.level(ctx, o))));
         }
         most = Math.max(most, least);
      }
      return most;
   }

   static Cell cell(GeneratorContext ctx, int x, int z) {
      return ctx.filteredChunkCache.getFilteredChunk(x >> 4, z >> 4)[(z & 15) * 16 + (x & 15)];
   }

   /** Every place within reach, the nearest first. */
   private static int[] nearest() {
      return IntStream.range(0, (2 * FROM + 1) * (2 * FROM + 1)).mapToObj(i -> new int[] {i / (2 * FROM + 1) - FROM, i % (2 * FROM + 1) - FROM})
         .filter(p -> p[0] * p[0] + p[1] * p[1] <= FROM * FROM && p[0] * p[0] + p[1] * p[1] > 0)
         .sorted(Comparator.comparingInt(p -> p[0] * p[0] + p[1] * p[1])).mapToInt(p -> p[0] + FROM << 8 | p[1] + FROM).toArray();
   }
}
