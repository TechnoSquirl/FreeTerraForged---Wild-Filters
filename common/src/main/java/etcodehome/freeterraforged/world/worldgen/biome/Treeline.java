package etcodehome.freeterraforged.world.worldgen.biome;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Glaciers;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;

/**
 * No forest above the tree line: some way under the snow line the woods give way to alpine tundra. Forest biomes chosen
 * higher up (tall trees stood among the glaciers by the peaks) take an alpine biome instead, whose own tree line
 * features thin the last trees out.
 */
public final class Treeline {
   private static final String[] WOODED = {"taiga", "forest", "wood", "grove", "jungle", "rainforest", "pine", "aspen", "larch", "conifer", "spruce",
      "birch", "cherry", "savanna", "highlands", "parkland", "thicket", "sugi", "wisteria", "redwood", "fir_", "maple", "cedar", "covert", "clearings"};
   private static final String[] OPEN = {"alpine", "tundra", "peaks", "barren", "slopes", "glacier", "desert", "beach", "river", "cave"};
   private static final Map<Holder<Biome>, Boolean> TREED = new ConcurrentHashMap<>();

   private Treeline() {
   }

   private static boolean treed(Holder<Biome> biome) {
      return TREED.computeIfAbsent(biome, b -> b.unwrapKey().map(k -> {
         String name = k.location().getPath();
         for (String open : OPEN) {
            if (name.contains(open)) {
               return false;
            }
         }
         for (String w : WOODED) {
            if (name.contains(w)) {
               return true;
            }
         }
         return false;
      }).orElse(false));
   }

   public static Holder<Biome> limit(GeneratorContext ctx, Holder<Biome> cold, Holder<Biome> mild, int quartX, int quartY, int quartZ, Holder<Biome> biome) {
      if (cold == null && mild == null || ctx == null || ctx.filters == null || ctx.filters.stackTiles() == null) {
         return biome;
      }
      int y = QuartPos.toBlock(quartY);
      if (y < ctx.levels.scale(ctx.levels.water) + 60 || !treed(biome)) {
         return biome;
      }
      Glaciers glaciers = ctx.filters.stackTiles().glaciers();
      int x = QuartPos.toBlock(quartX) + 2, z = QuartPos.toBlock(quartZ) + 2;
      float[] line = glaciers == null ? null : glaciers.treeline(x, z);
      if (line == null) {
         return biome;
      }
      // (a ragged edge, higher in sheltered hollows and lower on the ridges)
      float edge = line[0] + 20.0F * Themes.noise(x / 53.0F, z / 53.0F, 811) + 7.0F * Themes.noise(x / 13.0F, z / 13.0F, 812);
      if (y < edge) {
         return biome;
      }
      Holder<Biome> to = line[1] < -0.2F ? cold : mild;
      return to != null ? to : cold != null ? cold : mild;
   }
}
