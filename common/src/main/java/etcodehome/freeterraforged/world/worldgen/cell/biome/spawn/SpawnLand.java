package etcodehome.freeterraforged.world.worldgen.cell.biome.spawn;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * Dry, fairly level land near a point, worked out from the terrain alone. A preset's spawn point is picked on the map
 * of one seed; on any other it can lie in the middle of the sea.
 */
public final class SpawnLand {
   private static final int STEP = 64;
   /** How far to look, in steps. */
   private static final int RINGS = 480;

   private SpawnLand() {
   }

   /** Height above the sea in blocks, or a number below 0 in water. */
   private static float dry(GeneratorContext ctx, Cell cell, int x, int z) {
      cell.reset();
      if (ctx.filters != null && ctx.filters.stackTiles() != null) {
         ctx.filters.stackTiles().land(cell, x, z);
      } else {
         ctx.heightmap.applyRaw(cell, x, z, false);
      }
      if (cell.erosionMask || cell.terrain.isRiver() || cell.terrain.isLake() || cell.terrain.isWetland()) {
         return -1.0F;
      }
      return (cell.height - ctx.levels.water) / ctx.levels.unit;
   }

   private static boolean good(GeneratorContext ctx, Cell cell, int x, int z) {
      float here = dry(ctx, cell, x, z);
      if (here < 3.0F || here > 90.0F) {
         return false;
      }
      for (int k = 0; k < 4; k++) {
         float beside = dry(ctx, cell, x + (k == 0 ? 24 : k == 1 ? -24 : 0), z + (k == 2 ? 24 : k == 3 ? -24 : 0));
         if (beside < 2.0F || Math.abs(beside - here) > 9.0F) {
            return false;
         }
      }
      // not a speck in the sea: land most of the way round
      int land = 0;
      for (int k = 0; k < 8; k++) {
         land += dry(ctx, cell, x + (int)(220.0 * Math.cos(k * Math.PI / 4.0)), z + (int)(220.0 * Math.sin(k * Math.PI / 4.0))) > 0.0F ? 1 : 0;
      }
      return land >= 6;
   }

   /** Up to so many good places, the nearest first; the point itself is the first of them where it is on dry land. */
   public static List<BlockPos> near(GeneratorContext ctx, int x, int z, int count) {
      List<BlockPos> found = new ArrayList<>();
      Cell cell = new Cell();
      if (TestPlots.on(ctx) || dry(ctx, cell, x, z) >= 1.0F) {
         found.add(new BlockPos(x, 0, z));
      }
      for (int r = 1; r <= RINGS && found.size() < count; r++) {
         for (int i = -r; i < r && found.size() < count; i++) {
            for (int side = 0; side < 4 && found.size() < count; side++) {
               int dx = side == 0 ? i : side == 1 ? r : side == 2 ? -i : -r;
               int dz = side == 0 ? -r : side == 1 ? i : side == 2 ? r : -i;
               if (good(ctx, cell, x + dx * STEP, z + dz * STEP)) {
                  found.add(new BlockPos(x + dx * STEP, 0, z + dz * STEP));
               }
            }
         }
      }
      return found;
   }
}
