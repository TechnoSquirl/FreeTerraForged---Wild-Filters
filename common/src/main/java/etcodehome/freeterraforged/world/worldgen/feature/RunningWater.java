package etcodehome.freeterraforged.world.worldgen.feature;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;

/**
 * Rivers and their lakes run free of ice in cold lands, when they are made (RiverFalls.clear) and later: the game freezes water from its edges inward, and
 * every step of a river is an edge, so ice lay across it in bars. Told by its height, which costs nothing: above the sea's water lies only a river's or a lake's.
 */
public final class RunningWater {

   private RunningWater() {
   }

   public static boolean runs(ServerLevel level, BlockPos pos) {
      if (!((Object) level.getChunkSource().randomState() instanceof FTFRandomState state)) {
         return false;
      }
      GeneratorContext ctx = state.generatorContext();
      return ctx != null && ctx.heightmap.extras().rivers && (pos.getY() > ctx.levels.scale(ctx.levels.water) || river(level, pos));
   }

   private static boolean river(ServerLevel level, BlockPos pos) {
      return level.getBiome(pos).unwrapKey().map(key -> key.location().getPath().contains("river")).orElse(false);
   }
}
