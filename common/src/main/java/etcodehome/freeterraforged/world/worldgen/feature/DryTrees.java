package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.trunkplacers.DarkOakTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.GiantTrunkPlacer;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;

/**
 * Trees stand on land. The game lets a trunk take the place of water, and what scatters trees round a point does not look
 * whether one falls into a river. Only wetlands (mangroves, swamps, bayous) keep trees that stand in water.
 */
public final class DryTrees {
   private static final Set<String> WETLANDS = Set.of("mangrove", "mangroves", "swamp", "swamps", "bayou", "marsh", "wetland", "wetlands", "bog", "fen", "mire");

   private DryTrees() {
   }

   /** Whether a tree about to grow would stand in water where none should: only while a world is made, with finished rivers on. */
   public static boolean inWater(FeaturePlaceContext<TreeConfiguration> tree) {
      WorldGenLevel level = tree.level();
      if (level instanceof ServerLevel) {
         // (a sapling somebody planted)
         return false;
      }
      GeneratorContext ctx = ChunkPasses.context(level);
      if (ctx == null || !ctx.preset.filters().extras.rivers) {
         return false;
      }
      BlockPos at = tree.origin();
      var trunk = tree.config().trunkPlacer;
      boolean wide = trunk instanceof DarkOakTrunkPlacer || trunk instanceof GiantTrunkPlacer;
      return wet(level, at, wide) && !wetland(level, at);
   }

   /**
    * Water where the trunk begins, just over it (some begin in the ground) or right under it (some are set on the water's top, and
    * put soil in place of the water below them); for trunks two blocks wide at any of their four.
    */
   private static boolean wet(WorldGenLevel level, BlockPos at, boolean wide) {
      MutableBlockPos p = new MutableBlockPos();
      for (int i = 0; i < (wide ? 4 : 1); i++) {
         for (int y = -1; y < 4; y++) {
            p.set(at.getX() + (i & 1), at.getY() + y, at.getZ() + (i >> 1));
            if (level.getFluidState(p).is(FluidTags.WATER)) {
               return true;
            }
         }
      }
      return false;
   }

   private static boolean wetland(WorldGenLevel level, BlockPos at) {
      ResourceKey<Biome> biome = level.getBiome(at).unwrapKey().orElse(null);
      if (biome != null) {
         for (String word : biome.location().getPath().split("[/_]")) {
            if (WETLANDS.contains(word)) {
               return true;
            }
         }
      }
      return false;
   }
}
