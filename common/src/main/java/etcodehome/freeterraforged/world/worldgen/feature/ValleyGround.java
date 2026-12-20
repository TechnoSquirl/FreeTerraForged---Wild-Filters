package etcodehome.freeterraforged.world.worldgen.feature;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap.Types;

/**
 * The sides of a valley a river has cut wear what the land round it wears: its snow, sand or soil lies on their ledges and gentle
 * parts, in patches that thin out the steeper they are, and only what is steep stays bare rock. All of them were bare, and a valley in a
 * snowfield looked cut out with a knife.
 */
final class ValleyGround {
   /** How deep (blocks) a river has to have cut in, and from what step to the next column on (blocks) nothing lies on it. */
   private static final float CUT = 5.0F;
   private static final int SHEER = 4;
   private static final int[] OUT = {3, 6, 10, 14, 18, 22, 26, 30};

   private ValleyGround() {
   }

   static void place(WorldGenLevel level, ChunkAccess chunk, GeneratorContext ctx) {
      int cx = chunk.getPos().x, cz = chunk.getPos().z, x0 = cx << 4, z0 = cz << 4;
      Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(cx, cz);
      float unit = ctx.levels.unit;
      MutableBlockPos at = new MutableBlockPos();
      BlockState[] put = new BlockState[256];
      for (int i = 0; i < 256; i++) {
         Cell c = cells[i];
         if (c.ice != 0.0F || c.fall <= 0.0F && (c.riverMask >= 0.98F || c.uncarved - c.height < CUT * unit) || RiverFalls.level(ctx, c) >= 0) {
            continue;
         }
         int x = x0 + (i & 15), z = z0 + (i >> 4), step = BankGround.step(ctx, c, x, z);
         if (step >= SHEER) {
            continue;
         }
         int top = chunk.getHeight(Types.OCEAN_FLOOR_WG, x & 15, z & 15);
         if (!BankGround.bare(chunk.getBlockState(at.set(x, top, z))) || !chunk.getBlockState(at.set(x, top + 1, z)).isAir()) {
            continue;
         }
         // all of a ledge, over half of an even slope, a little of what is nearly a wall
         if (BankGround.patch(x, z) < (step <= 1 ? 0.96F : step == 2 ? 0.62F : 0.26F)) {
            put[i] = cover(level, ctx, at, x, z, cx, cz);
         }
      }
      // (only then: laid at once, it was found again as the land's own a few blocks on)
      for (int i = 0; i < 256; i++) {
         if (put[i] == null) {
            continue;
         }
         int x = x0 + (i & 15), z = z0 + (i >> 4), top = chunk.getHeight(Types.OCEAN_FLOOR_WG, x & 15, z & 15);
         lay(chunk, at, x, top, z, put[i]);
      }
   }

   /** How far past a chunk's edge (blocks) its features may have laid rock. */
   private static final int PAST = 10;

   /**
    * The same once every feature is done: cliff features lay discs of rock about every steep place, over the soil at the top and foot of it
    * too, and the edges of every waterfall were bare again. A chunk's features reach into the ones beside it, so those are looked at as well.
    */
   static void again(WorldGenLevel level, ChunkAccess chunk, GeneratorContext ctx) {
      int cx = chunk.getPos().x, cz = chunk.getPos().z, x0 = cx << 4, z0 = cz << 4, n = 16 + 2 * PAST;
      boolean any = false;
      for (int k = 0; k < 9 && !any; k++) {
         for (Cell c : ctx.filteredChunkCache.getFilteredChunk(cx + k % 3 - 1, cz + k / 3 - 1)) {
            if (c.fall > 0.0F) {
               any = true;
               break;
            }
         }
      }
      if (!any) {
         return;
      }
      MutableBlockPos at = new MutableBlockPos();
      BlockState[] put = new BlockState[n * n];
      int[] tops = new int[n * n];
      for (int i = 0; i < put.length; i++) {
         int x = x0 - PAST + i % n, z = z0 - PAST + i / n;
         Cell c = BankGround.cell(ctx, x, z);
         if (c.fall <= 0.0F || c.ice != 0.0F || RiverFalls.level(ctx, c) >= 0) {
            continue;
         }
         if (c.rock && !flat(ctx, c, x, z)) {
            bare(level.getChunk(x >> 4, z >> 4), at, x, z, ctx.levels.scale(c.height));
            continue;
         }
         int step = BankGround.step(ctx, c, x, z);
         if (step >= SHEER || BankGround.patch(x, z) >= (step <= 1 ? 0.96F : step == 2 ? 0.62F : 0.26F)) {
            continue;
         }
         ChunkAccess there = level.getChunk(x >> 4, z >> 4);
         int top = ground(there, at, x, z, ctx.levels.scale(c.height));
         if (top != Integer.MIN_VALUE && BankGround.bare(there.getBlockState(at.set(x, top, z)))) {
            tops[i] = top;
            put[i] = cover(level, ctx, at, x, z, cx, cz);
         }
      }
      for (int i = 0; i < put.length; i++) {
         if (put[i] != null) {
            int x = x0 - PAST + i % n, z = z0 - PAST + i / n;
            lay(level.getChunk(x >> 4, z >> 4), at, x, tops[i], z, put[i]);
         }
      }
   }

   /** Whether a rock in a waterfall has a top here that soil could lie on: level with all round it but one side. */
   private static boolean flat(GeneratorContext ctx, Cell c, int x, int z) {
      int here = ctx.levels.scale(c.height), off = 0;
      for (int d = 0; d < 4; d++) {
         Cell o = BankGround.cell(ctx, x + (d == 0 ? 1 : d == 1 ? -1 : 0), z + (d == 2 ? 1 : d == 3 ? -1 : 0));
         off += Math.abs(here - ctx.levels.scale(o.height)) > 1 || RiverFalls.level(ctx, o) >= 0 ? 1 : 0;
      }
      return off <= 1;
   }

   /** The water has washed rocks that stand in a waterfall bare: soil and grass on every step of them hung down between the streams. */
   private static void bare(ChunkAccess chunk, MutableBlockPos at, int x, int z, int height) {
      int top = ground(chunk, at, x, z, height);
      if (top == Integer.MIN_VALUE) {
         return;
      }
      BlockState rock = Blocks.STONE.defaultBlockState();
      for (int y = top; y > top - 16; y--) {
         BlockState s = chunk.getBlockState(at.set(x, y, z));
         if (BankGround.bare(s) && !s.hasBlockEntity() && !s.is(BlockTags.TERRACOTTA)) {
            rock = s;
            break;
         }
      }
      for (int y = top; y > top - 16 && !BankGround.bare(chunk.getBlockState(at.set(x, y, z))) && chunk.getBlockState(at).blocksMotion(); y--) {
         chunk.setBlockState(at, rock, false);
      }
      for (int y = top + 1; y <= top + 2; y++) {
         // what grew on it
         BlockState s = chunk.getBlockState(at.set(x, y, z));
         if (!s.isAir() && !s.blocksMotion() && s.getFluidState().isEmpty()) {
            chunk.setBlockState(at, Blocks.AIR.defaultBlockState(), false);
         }
      }
   }

   /** The top of the ground near a height, with nothing but air and plants over it, or MIN_VALUE. */
   private static int ground(ChunkAccess chunk, MutableBlockPos at, int x, int z, int height) {
      if (chunk.getBlockState(at.set(x, height + 5, z)).canOcclude()) {
         return Integer.MIN_VALUE;
      }
      for (int y = height + 4; y >= height - 6; y--) {
         BlockState s = chunk.getBlockState(at.set(x, y, z));
         if (!s.getFluidState().isEmpty() || s.is(BlockTags.LOGS)) {
            return Integer.MIN_VALUE;
         }
         if (s.blocksMotion() && !s.is(BlockTags.LEAVES)) {
            return y;
         }
      }
      return Integer.MIN_VALUE;
   }

   private static void lay(ChunkAccess chunk, MutableBlockPos at, int x, int top, int z, BlockState put) {
      boolean grass = put.is(Blocks.GRASS_BLOCK) || put.is(Blocks.PODZOL) || put.is(Blocks.MYCELIUM);
      for (int deep = 0; deep < 3; deep++) {
         if (BankGround.bare(chunk.getBlockState(at.set(x, top - deep, z))) && chunk.getBlockState(at.set(x, top - deep - 1, z)).blocksMotion()) {
            chunk.setBlockState(at.set(x, top - deep, z), grass && deep > 0 ? Blocks.DIRT.defaultBlockState() : put, false);
         }
      }
   }

   /** What lies on the nearest land about that is not rock, as far as the chunks beside this one, or null. */
   private static BlockState cover(WorldGenLevel level, GeneratorContext ctx, MutableBlockPos at, int x, int z, int cx, int cz) {
      for (int out : OUT) {
         for (int k = 0; k < 8; k++) {
            // (each place looks in its own directions, so that no straight line shows between two kinds)
            double turn = (k + BankGround.patch(x + 37, z - 19)) * Math.PI / 4.0;
            int ox = x + (int)Math.round(out * Math.cos(turn)), oz = z + (int)Math.round(out * Math.sin(turn));
            if (Math.abs((ox >> 4) - cx) > 1 || Math.abs((oz >> 4) - cz) > 1) {
               continue;
            }
            Cell c = BankGround.cell(ctx, ox, oz);
            if (c.ice != 0.0F || c.terrain.isRiver() || RiverFalls.level(ctx, c) >= 0) {
               continue;
            }
            ChunkAccess there = level.getChunk(ox >> 4, oz >> 4);
            BlockState ground = there.getBlockState(at.set(ox, there.getHeight(Types.OCEAN_FLOOR_WG, ox & 15, oz & 15), oz));
            if (ground.is(Blocks.POWDER_SNOW)) {
               return Blocks.SNOW_BLOCK.defaultBlockState();
            }
            if (ground.is(Blocks.SNOW_BLOCK) || ground.is(BlockTags.SAND) || ground.is(BlockTags.DIRT) && !ground.is(Blocks.MUD)) {
               return ground;
            }
         }
      }
      return null;
   }
}
