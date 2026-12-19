package etcodehome.freeterraforged.world.worldgen.surface.rule;

import etcodehome.freeterraforged.platform.BiomeUtil;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Rock provinces in three dimensions. A land add-on may say which rock lies where on the map (LandAddon.Provinces). Read straight down
 * from the map alone, an edge between two provinces would run straight down every cliff. So each bed is shifted along a slowly
 * turning dip (contacts lean, and going down a column meets other provinces) and by a few blocks of its own (two provinces
 * interfinger bed by bed at an edge). The rock is then held to what the column's climate could have: no red beds in wet or cold
 * country, no diorite in badlands.
 */
public final class Provinces {
   /** How far a contact moves sideways per block down: 0 = vertical contacts. */
   static final float DIP = 0.8F;
   /** How far each bed's own sample point is moved, in blocks either way. */
   static final float JITTER = 14.0F;

   public static final int WET = 0, COLD = 1, DRY = 2, BADLANDS = 3;

   private static final TagKey<Biome> C_BADLANDS = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_badlands"));
   private static final TagKey<Biome> C_SANDY = TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath("c", "is_sandy"));
   private static final Map<Biome, Integer> CLIMATES = new ConcurrentHashMap<>();

   private Provinces() {
   }

   /** The climate class of a biome: what rocks its ground could show. */
   public static int climate(Holder<Biome> holder) {
      Biome b = holder.value();
      Integer c = CLIMATES.get(b);
      if (c == null) {
         String path = holder.unwrapKey().map(k -> k.location().getPath()).orElse("");
         float t = b.getBaseTemperature();
         float d = BiomeUtil.getDownfall(b);
         if (holder.is(BiomeTags.IS_BADLANDS) || holder.is(C_BADLANDS) || path.contains("badlands") || path.contains("painted") || path.contains("mesa")) {
            c = BADLANDS;
         } else if (t >= 0.9F && (d <= 0.35F || !b.hasPrecipitation()) || holder.is(C_SANDY) || path.contains("desert") || path.contains("xeric")
            || path.contains("arid") || path.contains("salt")) {
            c = DRY;
         } else if (t < 0.3F) {
            c = COLD;
         } else {
            c = WET;
         }
         CLIMATES.put(b, c);
      }
      return c;
   }

   /** A province rock held to what a climate could show. */
   public static Block fit(Block rock, int climate) {
      boolean red = rock == Blocks.TERRACOTTA || rock == Blocks.LIGHT_GRAY_TERRACOTTA;
      switch (climate) {
         case WET:
            if (rock == Blocks.TERRACOTTA) return Blocks.STONE;
            if (rock == Blocks.LIGHT_GRAY_TERRACOTTA) return Blocks.TUFF;
            return rock;
         case COLD:
            if (rock == Blocks.TERRACOTTA) return Blocks.ANDESITE;
            if (rock == Blocks.LIGHT_GRAY_TERRACOTTA) return Blocks.DEEPSLATE;
            return rock;
         case DRY:
            if (rock == Blocks.DIORITE) return Blocks.GRANITE;
            if (rock == Blocks.LIGHT_GRAY_TERRACOTTA) return Blocks.TERRACOTTA;
            return rock;
         default:
            if (red || rock == Blocks.STONE || rock == Blocks.GRANITE) return rock;
            if (rock == Blocks.DIORITE) return Blocks.GRANITE;
            if (rock == Blocks.ANDESITE || rock == Blocks.TUFF) return Blocks.ORANGE_TERRACOTTA;
            return Blocks.RED_SANDSTONE;
      }
   }
}
