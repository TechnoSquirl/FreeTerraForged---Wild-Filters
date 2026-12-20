package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap.Types;

import etcodehome.freeterraforged.data.worldgen.preset.settings.SurfaceSettings;
import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.biome.ThemeBiome;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;
import etcodehome.freeterraforged.world.worldgen.surface.rule.RockFamilies;
import etcodehome.freeterraforged.world.worldgen.surface.rule.StrataRule;

/**
 * Our passes over a chunk's blocks, round the game's own decoration (MixinPlanBackedBiomeDecoration), so only in worlds this
 * mod generates, on the worldgen thread of the chunk, before lighting: early before any feature is placed (ground as erosion
 * left it, land add-ons, river bars), late once every feature has done its cutting (glaciers, land add-ons, falls, themes).
 * The world is found from the level each time: nothing is kept in static state.
 */
public final class ChunkPasses {
   private ChunkPasses() {
   }

   /** The world a level is generated from, or null where FTF does not generate it. */
   static GeneratorContext context(WorldGenLevel level) {
      Object randomState = level.getLevel().getChunkSource().randomState();
      return randomState instanceof FTFRandomState ftf ? ftf.generatorContext() : null;
   }

   /** Before the chunk's features: a failure must never cost the chunk. */
   public static void early(WorldGenLevel level, ChunkAccess chunk) {
      try {
         GeneratorContext ctx = context(level);
         if (ctx != null) {
            if (ctx.preset.filters().extras.gullies && ctx.preset.miscellaneous().screeDecorator) {
               erodedGround(level, chunk, ctx);
            }
            if (ctx.preset.filters().enabled) {
               LandAddons.early(level, chunk, ctx);
            }
            if (ctx.preset.filters().extras.rivers && ctx.filteredChunkCache != null) {
               BankGround.place(level, chunk, ctx);
               ValleyGround.place(level, chunk, ctx);
               RiverBars.place(chunk, ctx);
            }
         }
      } catch (RuntimeException e) {
         // a finish: a failure must never cost the chunk
      }
   }

   /** After the chunk's features: a failure must never cost the chunk. */
   public static void late(WorldGenLevel level, ChunkAccess chunk) {
      try {
         GeneratorContext ctx = context(level);
         if (ctx != null) {
            GlacierBlocks.thaw(chunk, ctx);
            if (ctx.preset.filters().testPlots) {
               testPlotBorder(level, chunk);
            }
            if (ctx.preset.filters().enabled) {
               LandAddons.late(level, chunk, ctx);
            }
            if (ctx.preset.filters().enabled || ctx.preset.filters().extras.rivers || ctx.preset.filters().glaciers.on) {
               LoneSnow.clear(chunk);
            }
            GlacierBlocks.again(level, chunk, ctx);
            if (ctx.preset.filters().extras.rivers) {
               if (ctx.filteredChunkCache != null) {
                  ValleyGround.again(level, chunk, ctx);
               }
               RiverFalls.clear(level, chunk, ctx);
               RiverFalls.place(chunk, ctx);
               if (ctx.filteredChunkCache != null && !TestPlots.on(ctx)) {
                  FallRocks.place(chunk, ctx);
                  MossyStone.place(level, chunk, ctx);
               }
            }
            ThemeGround.late(chunk, ctx);
         }
      } catch (RuntimeException e) {
         // a finish: a failure must never cost the chunk
      }
   }

   /**
    * The border strips of a test-plots world: dead flat at y 63, pink wool on top, everything above cleared and
    * everything below filled, so the plots stand apart at a glance.
    */
   private static void testPlotBorder(WorldGenLevel level, ChunkAccess chunk) {
      ChunkPos cp = chunk.getPos();
      int bx = cp.getMinBlockX(), bz = cp.getMinBlockZ();
      int y0 = TestPlots.BORDER_Y;
      BlockState wool = Blocks.PINK_WOOL.defaultBlockState(), stone = Blocks.STONE.defaultBlockState(), air = Blocks.AIR.defaultBlockState();
      MutableBlockPos at = new MutableBlockPos();
      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            if (!TestPlots.border(bx + x, bz + z)) {
               continue;
            }
            int top = Math.max(chunk.getHeight(Types.WORLD_SURFACE_WG, x, z), y0) + 40;
            for (int y = Math.min(top, chunk.getMaxBuildHeight() - 1); y > y0; y--) {
               at.set(bx + x, y, bz + z);
               if (!chunk.getBlockState(at).isAir()) {
                  chunk.setBlockState(at, air, false);
               }
            }
            at.set(bx + x, y0, bz + z);
            chunk.setBlockState(at, wool, false);
            for (int y = y0 - 1; y > y0 - 64; y--) {
               at.set(bx + x, y, bz + z);
               BlockState s = chunk.getBlockState(at);
               if (s.isSolid() && s.getFluidState().isEmpty() && !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS)) {
                  break;
               }
               chunk.setBlockState(at, stone, false);
            }
         }
      }
   }

   /** How much the ground's shape moves the slope at which rock shows: ridges bare sooner, hollows keep soil. */
   static final float SHAPE_STEEP = 0.12F;
   /** How far the outcrop line wanders with the smooth noise: the scree feature's own slope modifier. */
   private static final float SLOPE_MODIFIER = 3.0F / 255.0F;

   /** The slope added by the ground's shape: a ridge or spur steepens it, a hollow or gully eases it. */
   static float shapeSteep(Cell cell) {
      return -SHAPE_STEEP * Math.max(-1.0F, Math.min(1.0F, cell.hollow / 4.0F));
   }

   /** Loose natural ground an outcrop strips: soil (the dirt tag) and gravel. Not snow, sand, water or anything built. */
   private static boolean loose(BlockState s) {
      return s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL);
   }

   /**
    * The ground as erosion left it, before any feature of the chunk: outcrops of the hard rock beds where the ground
    * slopes, and talus, gully beds and fans (erosionCover). They take their slopes from the same preset
    * values the scree feature uses (surface.scree rockSteepness and dirtSteepness, against Cell.gradient), and run on the same columns it
    * does (ground at or under the terrain's own height, from just below sea level up, no badlands or desert, no river,
    * wetland or volcano pipe), leaving the land of add-ons alone. Only
    * a top block of natural loose ground is touched: water, snow, rock and anything else is left.
    */
   private static void erodedGround(WorldGenLevel level, ChunkAccess chunk, GeneratorContext ctx) {
      ChunkPos cp = chunk.getPos();
      Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(cp.x, cp.z);
      Themes themes = ThemeBiome.themes(ctx);
      SurfaceSettings.Scree scree = ctx.preset.surface().scree();
      float rockSteepness = scree.rockSteepness, dirtSteepness = scree.dirtSteepness;
      float blocks = 1.0F / ctx.levels.unit;
      int sea = level.getSeaLevel();
      boolean outcrops = StrataRule.bedsOn(ctx);
      MutableBlockPos pos = new MutableBlockPos();
      for (int z = 0; z < 16; z++) {
         for (int x = 0; x < 16; x++) {
            Cell cell = cells[z * 16 + x];
            if (ThemeGround.at(themes, cell, cp.getBlockX(x), cp.getBlockZ(z))) {
               continue;
            }
            if (cell.addon >= LandAddons.MARK || cell.terrain.isRiver() || cell.terrain.isWetland()
               || cell.terrain == TerrainType.VOLCANO_PIPE) {
               continue;
            }
            int surfaceY = chunk.getHeight(Types.WORLD_SURFACE_WG, x, z);
            if (surfaceY > ctx.levels.scale(cell.height) || surfaceY < sea - 1) {
               continue;
            }
            int wx = cp.getBlockX(x), wz = cp.getBlockZ(z);
            pos.set(wx, surfaceY, wz);
            BlockState top = chunk.getBlockState(pos);
            boolean soil = loose(top);
            if (!soil && !top.is(BlockTags.SAND) && !top.is(Blocks.MUD) && !top.is(Blocks.PACKED_MUD)) {
               continue;
            }
            Holder<Biome> biome = level.getBiome(pos);
            if (biome.is(Biomes.BADLANDS) || biome.is(Biomes.WOODED_BADLANDS)
               || biome.is(Biomes.DESERT)) {
               continue;
            }
            pos.set(wx, surfaceY, wz);
            if (outcrops && soil && outcrop(ctx, rockSteepness, dirtSteepness, chunk, cell, pos, surfaceY, biome, top)) {
               continue;
            }
            pos.set(wx, surfaceY, wz);
            erosionCover(rockSteepness, dirtSteepness, blocks, chunk, cell, pos, surfaceY);
         }
      }
   }

   /**
    * Ground laid by erosion, as hillsides show it: talus (gravel, cobbles and the local rock) at the foot of a cliff,
    * gravel and coarse soil down the bottoms of gullies, and coarse soil and gravel on the fans where the water dropped
    * its load. Each comes in patches that thicken with its cause, so the cover follows the land's drainage rather than
    * a noise of its own. Only on loose ground (soil, sand, gravel); rock and snow are left.
    */
   private static void erosionCover(float rockSteepness, float dirtSteepness, float blocks, ChunkAccess chunk, Cell cell, MutableBlockPos pos, int surfaceY) {
      pos.setY(surfaceY);
      BlockState top = chunk.getBlockState(pos);
      boolean sandy = top.is(BlockTags.SAND);
      if (!(sandy || top.is(BlockTags.DIRT) || top.is(Blocks.GRAVEL) || top.is(Blocks.MUD) || top.is(Blocks.PACKED_MUD))) {
         return;
      }
      int x = pos.getX(), z = pos.getZ();
      float steep = Math.min(1.0F, cell.gradient) + shapeSteep(cell);
      float patch = smooth(x, z);
      float speck = cellHash(x * 7 + 3, z * 13 - 5);
      float lowSteep = dirtSteepness;
      BlockState put = null;
      int depth = 1;
      float talus = clamp01((cell.above - 10.0F) / 14.0F);
      float channel = clamp01((cell.hollow - 1.0F) / 2.0F);
      float fan = clamp01((cell.sediment * blocks - 0.08F) / 0.52F);
      if (talus > 0.0F && steep > lowSteep * 0.6F && steep < rockSteepness && cell.hollow > -1.5F && patch * 0.6F + speck * 0.4F < talus * 0.85F) {
         // below a cliff: the rock that fell from it, finer at the edge of the pile
         float pick = cellHash(x * 31 + 11, z * 17 + 29);
         BlockState[] family = family(chunk, pos, surfaceY);
         put = pick < 0.45F ? Blocks.GRAVEL.defaultBlockState() : (pick < 0.65F ? Blocks.COBBLESTONE.defaultBlockState() : family[pick < 0.9F ? 0 : 1]);
         depth = 2;
      } else if (channel > 0.0F && steep > lowSteep * 0.5F && patch < channel * 0.9F) {
         // the bed of a gully: washed gravel, coarse soil at its sides, cobbles where it runs deep
         float pick = cellHash(x * 5 - 7, z * 11 + 3);
         put = sandy || pick < 0.5F ? Blocks.GRAVEL.defaultBlockState()
            : (cell.hollow > 6.0F && pick > 0.85F ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState());
         depth = 2;
      } else if (!sandy && fan > 0.0F && steep < lowSteep && cell.hollow > -0.5F && fan + (smooth(x + 517, z - 211) - 0.5F) * 0.5F > 0.45F) {
         // a fan: what the water left where the slope eased
         put = speck < 0.6F ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
      }
      pos.setY(surfaceY);
      if (put != null) {
         ColumnDecorator.fillDownSolid(chunk, pos, surfaceY, surfaceY - depth, put);
      }
   }

   private static float clamp01(float v) {
      return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
   }

   /**
    * Where rock shows, decided by the rock beds the way real hillsides show it. A hard bed stands out as a ledge
    * wherever the ground slopes past the outcrop line (between the soil and rock steepness); soft beds weather back
    * under soil and show only where the ground is as steep as the rock steepness. As the beds lie at heights in the
    * world, the bare rock runs round a hill along its contours in bands and ledges, with soil slopes between, and a
    * bare face shows each bed's rock at its own height, striped. The slope wanders with a smooth noise, not a noise
    * of its own per block, so an outcrop's edge is clean. Returns false (nothing done) where the beds are not known.
    */
   /**
    * How much less steep a place counts for bare rock where the slope is a short one: all of it up to some eight blocks of
    * height, nothing from thirteen on. Banks and small steps keep their soil (the hard beds ran along every river as a line of
    * bare rock).
    */
   static float shortSlope(GeneratorContext ctx, int x, int z) {
      float most = 0.0F;
      for (int d = 0; d < 4; d++) {
         int dx = d == 1 ? 0 : d == 0 ? 7 : 5, dz = d == 0 ? 0 : d == 1 ? 7 : d == 2 ? 5 : -5;
         most = Math.max(most, Math.abs(top(ctx, x + dx, z + dz) - top(ctx, x - dx, z - dz)));
      }
      return 1.0F - clamp01((most - 8.0F - 3.0F * (smooth(x + 311, z - 97) - 0.5F)) / 5.0F);
   }

   private static float top(GeneratorContext ctx, int x, int z) {
      Cell cell = ctx.filteredChunkCache.getFilteredChunk(x >> 4, z >> 4)[(z & 15) * 16 + (x & 15)];
      boolean water = cell.terrain.isRiver() || cell.terrain.isLake();
      return (water ? Math.max(cell.height, cell.riverWaterLevel) : cell.height) / ctx.levels.unit;
   }

   private static boolean outcrop(GeneratorContext ctx, float rockSteepness, float dirtSteepness, ChunkAccess chunk, Cell cell, MutableBlockPos pos, int surfaceY, Holder<Biome> biome, BlockState top) {
      StrataRule.Source beds = StrataRule.probe();
      if (beds == null) {
         return false;
      }
      int x = pos.getX();
      int z = pos.getZ();
      beds.column(x, z, surfaceY, biome);
      if (beds.rockAt(surfaceY) == null) {
         return false;
      }
      BlockState[] family = family(chunk, pos, surfaceY);
      pos.setY(surfaceY);
      float steep = Math.min(1.0F, cell.gradient) + shapeSteep(cell) + (smooth(x, z) - 0.5F) * 2.0F * SLOPE_MODIFIER;
      float outcropLine = dirtSteepness + (rockSteepness - dirtSteepness) * 0.35F;
      boolean bare = steep > rockSteepness || (steep > outcropLine && beds.hardAt(surfaceY));
      if (bare) {
         steep -= shortSlope(ctx, x, z);
         bare = steep > rockSteepness || (steep > outcropLine && beds.hardAt(surfaceY));
      }
      if (!bare) {
         // soil stays; FTF's scree feature still decides between grass, coarse soil and scree below (no rock from it here)
         return false;
      }
      // strip the loose ground down to the rock, each block taking the bed at its own height
      for (int dy = 0; dy < 12; dy++) {
         pos.setY(surfaceY - dy);
         BlockState state = chunk.getBlockState(pos);
         if (dy > 0 && !loose(state)) {
            break;
         }
         BlockState rock = RockFamilies.pick(family, beds.stackSeed(), beds.bedIndex(surfaceY - dy));
         if (rock != null) {
            chunk.setBlockState(pos, rock, false);
         }
      }
      pos.setY(surfaceY);
      return true;
   }

   /**
    * The rock family of a column, read from the rock already under its soil (laid in beds of one family by the surface
    * rules): the family that holds most of the rock in the top two dozen blocks.
    */
   private static BlockState[] family(ChunkAccess chunk, MutableBlockPos pos, int surfaceY) {
      Map<BlockState, Integer> seen = new HashMap<>();
      for (int dy = 1; dy < 24; dy++) {
         BlockState state = chunk.getBlockState(pos.setY(surfaceY - dy));
         if (RockFamilies.isRock(state)) {
            seen.merge(state, 1, Integer::sum);
         }
      }
      BlockState[] best = RockFamilies.family(null);
      int bestCount = -1;
      for (BlockState candidate : seen.keySet()) {
         BlockState[] f = RockFamilies.family(candidate);
         int count = 0;
         for (BlockState member : f) {
            count += seen.getOrDefault(member, 0);
         }
         // a family led by the rock seen most wins a tie, so the main rock stays the main rock
         count = count * 1000 + seen.get(candidate);
         if (count > bestCount) {
            bestCount = count;
            best = f;
         }
      }
      return best;
   }

   /** Smooth noise 0..1 over about 10 blocks, turned off the block grid. */
   private static float smooth(int bx, int bz) {
      float x = (bx * 0.8090F - bz * 0.5878F) / 10.0F;
      float z = (bx * 0.5878F + bz * 0.8090F) / 10.0F;
      int x0 = (int)Math.floor(x);
      int z0 = (int)Math.floor(z);
      float fx = x - x0;
      float fz = z - z0;
      fx = fx * fx * (3.0F - 2.0F * fx);
      fz = fz * fz * (3.0F - 2.0F * fz);
      float a = cellHash(x0, z0);
      float b = cellHash(x0 + 1, z0);
      float c = cellHash(x0, z0 + 1);
      float d = cellHash(x0 + 1, z0 + 1);
      return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
   }

   private static float cellHash(int x, int z) {
      long h = (long)x * 341873128712L + (long)z * 132897987541L + 9713L;
      h ^= h >>> 33;
      h *= -49064778989728563L;
      h ^= h >>> 33;
      return (float)(h >>> 40) / (float)(1L << 24);
   }
}
