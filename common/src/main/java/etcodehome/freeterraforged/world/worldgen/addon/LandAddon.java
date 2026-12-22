package etcodehome.freeterraforged.world.worldgen.addon;

import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.block.Block;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jetbrains.annotations.Nullable;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.Filterable;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack;

/**
 * Land another mod adds to every world: its own shapes on the finished land, with biomes, rock and blocks to go with them.
 * Registered once, while the game starts (LandAddons.register). Where none is registered nothing of this runs.
 *
 * What an add-on's land covers it says in Cell.addon (0: none of it, 1 and over: wholly its own; from 0.05 on the generator's
 * own ground cover keeps off), and where its own water stands in Cell.addonWater.
 */
public interface LandAddon {
   /** Reads the land before any filter, its rivers in it, at any spot. */
   interface Ground {
      void sample(Cell cell, float x, float z);
   }

   /**
    * What one world (or one picture in the editor) is made of. seed: the filters' own; climate and ground: null where there
    * is only a piece of sample land; unit: the height of a block; sea: the sea's level in blocks.
    */
   record Land(int seed, @Nullable TerrainStack.ClimateSource climate, @Nullable Ground ground, float unit, float sea) {
   }

   /** The add-on's land in one world; asked by many threads at once. */
   interface World {
      /** Shapes a tile of finished land, after all filters. Neighbouring tiles must agree. */
      void shape(Filterable tile);

      /** The biome for a spot (in fours of blocks) that is getting the one given; mine: those of biomes(), null where missing. */
      default Holder<Biome> biome(GeneratorContext context, Holder<Biome>[] mine, int quartX, int quartZ, Holder<Biome> given) {
         return given;
      }

      /**
       * Whether biome() may give any of these (ids of biomes()) somewhere in a box of blocks; true where it cannot tell. Locate passes over the
       * rest without making their land, so it must be cheap and never false where one of them may lie.
       */
      default boolean mayPlace(Set<String> biomes, int minX, int minZ, int maxX, int maxZ) {
         return true;
      }

      /**
       * The biomes of the climate tables that biome() may turn into one of these (ids of biomes()), or null where it cannot tell: locate then looks
       * only where the climate may give one of them.
       */
      @Nullable
      default Set<String> hosts(Set<String> biomes) {
         return null;
      }

      /** The nearest place to one where its land is (x, y, z to stand at), or null where there is none far and wide; may take a while. */
      @Nullable
      default int[] nearest(int x, int z) {
         return null;
      }

      /** The same, passing over the places that were given before ({x, y, z} each); without more to it, the nearest one whatever was given. */
      @Nullable
      default int[] nearest(int x, int z, List<int[]> given) {
         return this.nearest(x, z);
      }
   }

   /** One column's rock. */
   interface Rock {
      BlockState at(int x, int z, int bed, long seed);
   }

   /** Which rock lies where in the land at large, for the rock beds. */
   interface Provinces {
      /** The rock of the province at a point of the map. */
      Block rock(double x, double z);

      /** Which way the contacts between provinces dip here, as an angle: it turns slowly, over thousands of blocks. */
      double dipAngle(int x, int z);

      /** A smooth 0 to 1 for depths that vary along the ground (how thick a cap of sand is). */
      double wobble(int x, int z);
   }

   /** The rock provinces of a world, or null: each column's rock then goes by the first rock met in it. */
   @Nullable
   default Provinces provinces(RandomState world) {
      return null;
   }

   World open(Land land);

   /** Biomes the land places itself, which no climate table need hold. */
   default List<String> biomes() {
      return List.of();
   }

   /** The rock of a column in this biome with this much of Cell.addon, or null for the generator's own. */
   @Nullable
   default Rock rock(Holder<Biome> biome, float mark) {
      return null;
   }

   /** On a chunk's blocks before any feature is placed. */
   default void early(WorldGenLevel level, ChunkAccess chunk, GeneratorContext context) {
   }

   /** On a chunk's blocks once every feature is. */
   default void late(WorldGenLevel level, ChunkAccess chunk, GeneratorContext context) {
   }

   /** What its land is called, in one word: /ftf and that word find the nearest of it. Empty: it is not looked for. */
   default String name() {
      return "";
   }

   /** What /ftf info says of a spot; empty: nothing. */
   default String info(Cell cell) {
      return "";
   }
}
