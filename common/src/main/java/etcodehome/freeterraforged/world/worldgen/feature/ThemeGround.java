package etcodehome.freeterraforged.world.worldgen.feature;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.biome.ThemeBiome;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap.Types;

/** The ground of zones with a theme (Themes): its soil, the rock of its cliffs, its lava and its arches. */
public final class ThemeGround {
   private static final BlockState AIR = Blocks.AIR.defaultBlockState(), LAVA = Blocks.LAVA.defaultBlockState(), GRASS = Blocks.GRASS_BLOCK.defaultBlockState(), DIRT = Blocks.DIRT.defaultBlockState();
   /** How deep below the ground at most a cliff's own rock goes. */
   private static final int DEEP = 72;

   private static volatile BlockState[] white, bands;

   private ThemeGround() {
   }

   private static BlockState of(String id, Block other) {
      ResourceLocation key = ResourceLocation.tryParse(id);
      return (key != null && BuiltInRegistries.BLOCK.containsKey(key) ? BuiltInRegistries.BLOCK.get(key) : other).defaultBlockState();
   }

   private static BlockState[] white() {
      BlockState[] w = white;
      if (w == null) {
         BlockState calcite = Blocks.CALCITE.defaultBlockState(), chalk = of("natures_spirit:white_chalk", Blocks.CALCITE), pale = of("natures_spirit:travertine", Blocks.DIORITE), diorite = Blocks.DIORITE.defaultBlockState();
         white = w = new BlockState[] {chalk, calcite, chalk, calcite, diorite, chalk, pale, calcite};
      }
      return w;
   }

   private static BlockState[] bands() {
      BlockState[] b = bands;
      if (b == null) {
         BlockState[] of = {Blocks.TERRACOTTA.defaultBlockState(), Blocks.ORANGE_TERRACOTTA.defaultBlockState(), Blocks.RED_TERRACOTTA.defaultBlockState(), Blocks.BROWN_TERRACOTTA.defaultBlockState(),
            Blocks.YELLOW_TERRACOTTA.defaultBlockState(), Blocks.WHITE_TERRACOTTA.defaultBlockState(), Blocks.RED_SANDSTONE.defaultBlockState()};
         b = new BlockState[160];
         for (int i = 0, k = 0; i < b.length; k++) {
            float r = Themes.hash(k, 4, 611);
            int kind = r < 0.26F ? 1 : r < 0.48F ? 0 : r < 0.66F ? 2 : r < 0.80F ? 6 : r < 0.88F ? 4 : r < 0.95F ? 3 : 5;
            // pale and dark beds are thin
            int thick = kind >= 3 && kind <= 5 ? 1 + (int)(1.9F * Themes.hash(k, 5, 611)) : 2 + (int)(5.0F * Themes.hash(k, 5, 611));
            for (int j = 0; j < thick && i < b.length; j++) {
               b[i++] = of[kind];
            }
         }
         bands = b;
      }
      return b;
   }

   private static BlockState band(int x, int y, int z) {
      BlockState[] b = bands();
      return b[Math.floorMod(y + Math.round(5.0F * Themes.noise(x / 230.0F, z / 230.0F, 613)), b.length)];
   }

   private static BlockState chalk(int x, int y, int z) {
      int bed = Math.floorDiv(y + Math.round(4.0F * Themes.noise(x / 90.0F, z / 90.0F, 621) + 1.5F * Themes.noise(x / 17.0F, z / 17.0F, 622)), 3);
      return white()[(int)(Themes.hash(bed, 7, 623) * 8.0F) & 7];
   }

   private static int ground(GeneratorContext ctx, Cell[] own, int cx, int cz, int x, int z) {
      Cell cell = x >> 4 == cx && z >> 4 == cz ? own[(z & 15) * 16 + (x & 15)] : ctx.filteredChunkCache.getFilteredChunk(x >> 4, z >> 4)[(z & 15) * 16 + (x & 15)];
      return ctx.levels.scale(cell.height);
   }

   private static boolean wet(Cell cell) {
      return (cell.terrain.isRiver() || cell.terrain.isLake() || cell.terrain.isWetland()) && cell.riverWaterLevel > cell.height;
   }

   /** Whether a column belongs to a theme's ground. */
   public static boolean at(Themes themes, Cell cell, int x, int z) {
      return themes != null && themes.zone(cell).kind() != Themes.NONE && Themes.inside(cell, x, z);
   }

   /** Once the chunk's surface is laid, before caves and plants. */
   public static void surface(ChunkAccess chunk, GeneratorContext ctx) {
      Themes themes = ThemeBiome.themes(ctx);
      if (themes == null || ctx.filteredChunkCache == null) {
         return;
      }
      int cx = chunk.getPos().x, cz = chunk.getPos().z, sea = ctx.levels.scale(ctx.levels.water);
      Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(cx, cz);
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         Cell cell = cells[i];
         int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4);
         if (!at(themes, cell, x, z)) {
            continue;
         }
         Themes.Zone zone = themes.zone(cell);
         int top = chunk.getHeight(Types.OCEAN_FLOOR_WG, i & 15, i >> 4);
         boolean wet = wet(cell) || cell.height < ctx.levels.water;
         if (wet && zone.kind() == Themes.GLOWCAP && cell.ice <= 0.0F) {
            // the floor of the pools: mud, with clay in the deepest
            BlockState floor = (Themes.noise(x / 12.0F, z / 12.0F, 661) > 0.2F ? Blocks.CLAY : Blocks.MUD).defaultBlockState();
            for (int y = top; y > top - 3; y--) {
               chunk.setBlockState(at.set(x, y, z), floor, false);
            }
            // (low land inland gets no water by itself everywhere: some pools stood dry)
            for (int y = top + 1; !wet(cell) && y <= sea; y++) {
               if (chunk.getBlockState(at.set(x, y, z)).isAir()) {
                  chunk.setBlockState(at, Blocks.WATER.defaultBlockState(), false);
               }
            }
            continue;
         }
         if (wet || cell.ice > 0.0F || !chunk.getBlockState(at.set(x, top + 1, z)).getFluidState().isEmpty()) {
            continue;
         }
         int low = top, high = top;
         for (int d = 0; d < 4; d++) {
            int there = ground(ctx, cells, cx, cz, x + (d == 0 ? 1 : d == 1 ? -1 : 0), z + (d == 2 ? 1 : d == 3 ? -1 : 0));
            low = Math.min(low, there);
            high = Math.max(high, there);
         }
         int bottom = Math.max(top - DEEP, Math.max(chunk.getMinBuildHeight() + 8, low - 5));
         // (the top of a cliff is still the ground above it)
         boolean steep = top - low >= 3, face = steep && high - top >= 3 || top - low >= 2 && high - top >= 2;
         switch (zone.kind()) {
            case Themes.BLOSSOM -> {
               boolean moss = Themes.noise(x / 9.0F, z / 9.0F, 631) > 0.24F;
               for (int y = top; y >= bottom; y--) {
                  BlockState put = !face && y == top ? GRASS : !face && y > top - (steep ? 2 : 4) ? DIRT : face && y == top && moss ? Blocks.MOSS_BLOCK.defaultBlockState() : chalk(x, y, z);
                  chunk.setBlockState(at.set(x, y, z), put, false);
               }
            }
            case Themes.GLOOM, Themes.ELDER, Themes.GLOWCAP -> {
               if (!face && top - low < 4) {
                  chunk.setBlockState(at.set(x, top, z), floor(zone.kind(), themes, zone, x, z), false);
                  for (int y = top - 1; y > top - 4; y--) {
                     chunk.setBlockState(at.set(x, y, z), (zone.kind() == Themes.GLOWCAP && y > top - 2 ? Blocks.MUD : Blocks.DIRT).defaultBlockState(), false);
                  }
               }
            }
            case Themes.GOLD -> {
               // red rock on the cliffs and the needles, woodland soil on the benches
               for (int y = top; y >= bottom; y--) {
                  if (face || steep || y < top - 3) {
                     chunk.setBlockState(at.set(x, y, z), red(x, y, z), false);
                  } else {
                     chunk.setBlockState(at.set(x, y, z), y == top ? floor(Themes.GOLD, themes, zone, x, z) : DIRT, false);
                  }
               }
            }
            case Themes.ASHEN -> ashes(chunk, at, ctx, themes, zone, cell, x, z, sea, top, bottom, face || steep);
            default -> {
               boolean sand = themes.dunes(zone, x, z) + 0.5F * Themes.noise(x / 14.0F, z / 14.0F, 641) > 0.5F;
               boolean soil = !sand && Themes.noise(x / 33.0F, z / 33.0F, 642) + 0.4F * Themes.noise(x / 8.0F, z / 8.0F, 643) > 0.2F;
               for (int y = top; y >= bottom; y--) {
                  BlockState put;
                  if (sand) {
                     put = (y > top - 5 ? Blocks.SAND : Blocks.SANDSTONE).defaultBlockState();
                  } else if (face || steep || y < top - 2) {
                     put = band(x, y, z);
                  } else {
                     put = (soil ? Blocks.COARSE_DIRT : Blocks.RED_SAND).defaultBlockState();
                  }
                  chunk.setBlockState(at.set(x, y, z), put, false);
               }
               // (nothing that falls without something under it)
               BlockState under = chunk.getBlockState(at.set(x, bottom - 1, z));
               if (sand && !under.blocksMotion()) {
                  chunk.setBlockState(at.set(x, bottom, z), Blocks.SANDSTONE.defaultBlockState(), false);
               }
            }
         }
      }
   }

   private static volatile BlockState[] reds;

   /** The red rock of the golden vale: thick beds of red and orange with a thin pale one here and there. */
   private static BlockState red(int x, int y, int z) {
      BlockState[] r = reds;
      if (r == null) {
         BlockState terracotta = Blocks.TERRACOTTA.defaultBlockState(), red = Blocks.RED_TERRACOTTA.defaultBlockState(), stone = Blocks.RED_SANDSTONE.defaultBlockState(), smooth = Blocks.SMOOTH_RED_SANDSTONE.defaultBlockState();
         r = new BlockState[] {red, red, red, terracotta, terracotta, stone, stone, smooth, red, red, Blocks.ORANGE_TERRACOTTA.defaultBlockState(), stone, terracotta, red, red, red, smooth, stone, Blocks.BROWN_TERRACOTTA.defaultBlockState(), red, terracotta, terracotta};
         reds = r;
      }
      return r[Math.floorMod(y + Math.round(6.0F * Themes.noise(x / 180.0F, z / 180.0F, 671) + 1.2F * Themes.noise(x / 14.0F, z / 14.0F, 672)), r.length)];
   }

   /** The top of the ground in the woods and the marsh: patches of one soil running into the next. */
   private static BlockState floor(int kind, Themes themes, Themes.Zone zone, int x, int z) {
      float n = Themes.noise(x / 27.0F, z / 27.0F, 681) + 0.45F * Themes.noise(x / 8.0F, z / 8.0F, 682), m = Themes.noise(x / 41.0F, z / 41.0F, 683) + 0.4F * Themes.noise(x / 10.0F, z / 10.0F, 684), speck = Themes.hash(x, z, 685);
      int part = Themes.part(zone, x, z);
      boolean open = part == Themes.OPEN, grove = part == Themes.GROVE;
      switch (kind) {
         case Themes.GLOOM:
            if (themes.far(zone, x, z) < Themes.KNOLL * 0.55F) {
               // the bare hill: trodden earth, dead roots, hardly any grass
               return (n > 0.22F ? GRASS : speck < 0.55F ? Blocks.COARSE_DIRT.defaultBlockState() : speck < 0.8F ? Blocks.ROOTED_DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState());
            }
            if (open) {
               return m > 0.34F ? of("minecraft:pale_moss_block", Blocks.MOSS_BLOCK) : n < -0.4F ? Blocks.COARSE_DIRT.defaultBlockState() : GRASS;
            }
            if (grove) {
               return n > -0.1F ? Blocks.PODZOL.defaultBlockState() : m > 0.2F ? Blocks.MOSS_BLOCK.defaultBlockState() : speck < 0.3F ? Blocks.ROOTED_DIRT.defaultBlockState() : GRASS;
            }
            return m > 0.3F ? of("minecraft:pale_moss_block", Blocks.MOSS_BLOCK) : n > 0.12F ? Blocks.PODZOL.defaultBlockState() : n < -0.34F ? Blocks.COARSE_DIRT.defaultBlockState() : GRASS;
         case Themes.ELDER:
            if (open) {
               return m > 0.42F ? Blocks.MOSS_BLOCK.defaultBlockState() : GRASS;
            }
            return m > (grove ? -0.02F : 0.24F) ? Blocks.MOSS_BLOCK.defaultBlockState() : n > 0.2F ? Blocks.PODZOL.defaultBlockState() : GRASS;
         case Themes.GOLD:
            if (open) {
               return n > 0.44F ? Blocks.COARSE_DIRT.defaultBlockState() : GRASS;
            }
            return n > (grove ? -0.05F : 0.18F) ? Blocks.PODZOL.defaultBlockState() : m > 0.4F ? Blocks.COARSE_DIRT.defaultBlockState() : GRASS;
         default:
            if (open) {
               return n > 0.2F ? Blocks.MUD.defaultBlockState() : m > 0.38F ? Blocks.MOSS_BLOCK.defaultBlockState() : GRASS;
            }
            return m > (grove ? -0.04F : 0.2F) ? Blocks.MYCELIUM.defaultBlockState() : n > 0.26F ? Blocks.MUD.defaultBlockState() : n < -0.2F ? Blocks.MOSS_BLOCK.defaultBlockState() : GRASS;
      }
   }

   /** Whether a stream of lava runs through a place (none where a river has cut its valley). */
   private static boolean runs(Themes themes, Themes.Zone zone, Cell cell, int x, int z) {
      return cell.riverMask >= 1.0F && cell.zoneInner > 0.9F && themes.stream(zone, x, z) > 0.35F;
   }

   private static void ashes(ChunkAccess chunk, MutableBlockPos at, GeneratorContext ctx, Themes themes, Themes.Zone zone, Cell cell, int x, int z, int sea, int top, int bottom, boolean steep) {
      float far = themes.far(zone, x, z), foot = themes.foot(zone), stream = themes.stream(zone, x, z);
      int lake = sea + (int)themes.lake(zone);
      boolean crater = far < themes.rim(zone) && top < lake;
      // (no lava where a river has cut its valley)
      boolean runs = runs(themes, zone, cell, x, z);
      int bank = top;
      for (int d = 0; stream > -2.0F && !runs && !crater && d < 4; d++) {
         int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
         Cell there = ctx.filteredChunkCache.getFilteredChunk(nx >> 4, nz >> 4)[(nz & 15) * 16 + (nx & 15)];
         if (runs(themes, zone, there, nx, nz)) {
            bank = Math.max(bank, ctx.levels.scale(there.height) + 1);
         }
      }
      for (int y = Math.min(bank, top + 12); y > top; y--) {
         chunk.setBlockState(at.set(x, y, z), (Themes.hash(x, z + y, 657) < 0.6F ? Blocks.BASALT : Blocks.BLACKSTONE).defaultBlockState(), false);
      }
      float rough = Themes.noise(x / 24.0F, z / 24.0F, 651) + 0.5F * Themes.noise(x / 7.0F, z / 7.0F, 652), speck = Themes.hash(x, z, 653);
      float out = far / foot + 0.12F * rough;
      boolean soil = !steep && out > 0.78F && Themes.noise(x / 46.0F, z / 46.0F, 654) + 0.3F * rough > -0.06F;
      for (int y = top; y >= bottom; y--) {
         Block put;
         if (crater || stream > 0.0F && cell.riverMask >= 1.0F) {
            put = y == top && speck < 0.4F ? Blocks.MAGMA_BLOCK : Themes.hash(x * 3 + y, z, 655) < 0.5F ? Blocks.BASALT : Blocks.BLACKSTONE;
         } else if (soil && y > top - 3) {
            put = speck < 0.75F ? Blocks.COARSE_DIRT : Blocks.GRAVEL;
         } else if (out > 0.62F && !steep && y > top - 3) {
            // ash, lying in drifts on the plain
            put = rough > 0.12F ? Blocks.GRAVEL : rough > -0.16F ? Blocks.TUFF : speck < 0.6F ? Blocks.SMOOTH_BASALT : Blocks.COBBLED_DEEPSLATE;
         } else {
            float r = rough + 0.5F * (Themes.hash(x, z + y / 2 * 57, 656) - 0.5F);
            put = r > 0.22F ? Blocks.BLACKSTONE : r > -0.05F ? Blocks.BASALT : r > -0.3F ? Blocks.SMOOTH_BASALT : Blocks.COBBLED_DEEPSLATE;
         }
         chunk.setBlockState(at.set(x, y, z), put.defaultBlockState(), false);
      }
      if (crater) {
         for (int y = top + 1; y <= lake; y++) {
            chunk.setBlockState(at.set(x, y, z), LAVA, false);
         }
      } else if (runs) {
         chunk.setBlockState(at.set(x, top + 1, z), LAVA, false);
      }
   }

   /** When a chunk and all its features are done: no snow lies on the mountain of fire. */
   public static void late(ChunkAccess chunk, GeneratorContext ctx) {
      Themes themes = ThemeBiome.themes(ctx);
      if (themes == null || ctx.filteredChunkCache == null) {
         return;
      }
      int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
      Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(chunk.getPos().x, chunk.getPos().z);
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         if (themes.zone(cells[i]).kind() != Themes.ASHEN || !Themes.inside(cells[i], x0 + (i & 15), z0 + (i >> 4))) {
            continue;
         }
         int y = chunk.getHeight(Types.MOTION_BLOCKING, i & 15, i >> 4) + 1;
         for (int k = 0; k < 4; k++, y--) {
            BlockState state = chunk.getBlockState(at.set(x0 + (i & 15), y, z0 + (i >> 4)));
            if (state.is(Blocks.SNOW) || state.is(Blocks.POWDER_SNOW)) {
               chunk.setBlockState(at, AIR, false);
            } else if (state.is(Blocks.SNOW_BLOCK)) {
               chunk.setBlockState(at, Blocks.SMOOTH_BASALT.defaultBlockState(), false);
            }
         }
      }
   }
}
