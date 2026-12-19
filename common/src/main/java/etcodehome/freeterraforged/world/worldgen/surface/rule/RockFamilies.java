package etcodehome.freeterraforged.world.worldgen.surface.rule;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import etcodehome.freeterraforged.tags.FTFBlockTags;

/**
 * Rock families. A column's beds are all of one family, set by the rock its biome (or region) would have had there: the
 * main rock in most beds, with two related rocks between. Real ground shows a few rocks of a kind in one place, not
 * every rock at once, and a ridge whose two sides lie in different biomes but on the same rock stays the same rock.
 */
public final class RockFamilies {
   /** Shares of the beds: the main rock, then the two others. */
   private static final float MAIN = 0.6F;
   private static final float SECOND = 0.25F;
   private static volatile Map<Block, BlockState[]> FAMILIES;

   private RockFamilies() {
   }

   private static Map<Block, BlockState[]> families() {
      Map<Block, BlockState[]> f = FAMILIES;
      if (f == null) {
         f = new HashMap<>();
         put(f, Blocks.STONE, Blocks.ANDESITE, Blocks.TUFF);
         put(f, Blocks.ANDESITE, Blocks.STONE, Blocks.TUFF);
         put(f, Blocks.DIORITE, Blocks.CALCITE, Blocks.STONE);
         put(f, Blocks.GRANITE, Blocks.STONE, Blocks.DIORITE);
         put(f, Blocks.CALCITE, Blocks.DIORITE, Blocks.STONE);
         put(f, Blocks.TUFF, Blocks.ANDESITE, Blocks.DEEPSLATE);
         put(f, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.STONE);
         put(f, Blocks.SMOOTH_BASALT, Blocks.BASALT, Blocks.TUFF);
         put(f, Blocks.BASALT, Blocks.SMOOTH_BASALT, Blocks.TUFF);
         put(f, Blocks.BLACKSTONE, Blocks.BASALT, Blocks.TUFF);
         put(f, Blocks.SMOOTH_STONE, Blocks.STONE, Blocks.ANDESITE);
         put(f, Blocks.DRIPSTONE_BLOCK, Blocks.STONE, Blocks.TUFF);
         put(f, Blocks.SANDSTONE, Blocks.SMOOTH_SANDSTONE, Blocks.STONE);
         put(f, Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.STONE);
         put(f, Blocks.RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, Blocks.TERRACOTTA);
         put(f, Blocks.SMOOTH_RED_SANDSTONE, Blocks.RED_SANDSTONE, Blocks.TERRACOTTA);
         put(f, Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA, Blocks.RED_TERRACOTTA);
         put(f, Blocks.ORANGE_TERRACOTTA, Blocks.TERRACOTTA, Blocks.YELLOW_TERRACOTTA);
         put(f, Blocks.RED_TERRACOTTA, Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA);
         put(f, Blocks.YELLOW_TERRACOTTA, Blocks.TERRACOTTA, Blocks.ORANGE_TERRACOTTA);
         put(f, Blocks.BROWN_TERRACOTTA, Blocks.TERRACOTTA, Blocks.RED_TERRACOTTA);
         put(f, Blocks.WHITE_TERRACOTTA, Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.TERRACOTTA);
         put(f, Blocks.LIGHT_GRAY_TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.TERRACOTTA);
         FAMILIES = f;
      }
      return f;
   }

   private static void put(Map<Block, BlockState[]> f, Block main, Block second, Block third) {
      f.put(main, new BlockState[]{main.defaultBlockState(), second.defaultBlockState(), third.defaultBlockState()});
   }

   /** Whether a block is bare rock a family can come from (not soil, sand, snow or anything placed on top). */
   public static boolean isRock(BlockState state) {
      return state != null && (families().containsKey(state.getBlock()) || state.is(FTFBlockTags.ROCK) || state.is(BlockTags.BASE_STONE_OVERWORLD));
   }

   /** The family a rock belongs to, with it as the main rock; plain stone's for rocks no family names. */
   public static BlockState[] family(BlockState rock) {
      BlockState[] f = rock == null ? null : families().get(rock.getBlock());
      if (f == null) {
         f = families().get(Blocks.STONE);
         if (rock != null && !rock.is(Blocks.STONE) && isRock(rock)) {
            // a rock of another mod: it stays the main rock, with stone and andesite between
            f = new BlockState[]{rock, Blocks.STONE.defaultBlockState(), Blocks.ANDESITE.defaultBlockState()};
         }
      }
      return f;
   }

   /** The rock of a bed (index from the strata stack; negative for a pocket) in a family. */
   public static BlockState pick(BlockState[] family, long stackSeed, int bed) {
      if (bed < 0) {
         return family[2];
      }
      float r = hash01(stackSeed * 0x9E3779B97F4A7C15L + (long)bed * 7919L);
      return r < MAIN ? family[0] : (r < MAIN + SECOND ? family[1] : family[2]);
   }

   private static float hash01(long v) {
      v = (v ^ (v >>> 33)) * -49064778989728563L;
      v = (v ^ (v >>> 33)) * -4265267296055464877L;
      v ^= v >>> 33;
      return (float)(v >>> 40) / (float)(1L << 24);
   }
}
