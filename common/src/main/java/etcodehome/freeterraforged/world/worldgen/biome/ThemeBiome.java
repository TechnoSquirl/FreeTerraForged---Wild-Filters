package etcodehome.freeterraforged.world.worldgen.biome;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;

/**
 * The biomes of zones with a theme (Themes). Worked out from the theme's own land alone, no terrain is built for it: biomes
 * are asked for all over the world. Water, shores and caves keep theirs.
 */
public final class ThemeBiome {
   private static final int WISTERIA = 0, CHERRY = 1, SUGI = 2, CARNATION = 3, CLIFFS = 4, SCORCHED = 5, CINDERS = 6, STRATIFIED = 7, PEAKS = 8, DUNES = 9, FLOWERS = 10;
   /** (In this order by the numbers above; where one is not installed the land keeps its own biome.) */
   public static final String[] IDS = {
      // (only biomes the world has already: any other could put the features of all biomes out of order)
      "wythers:flower_forest", "wythers:cherry_grove", "still_life:temperate_mixed_forest", "still_life:montane_meadows", "wythers:cherry_grove", "still_life:scorched_taiga", "still_life:barren_peaks", "still_life:painted_basin", "still_life:painted_peaks", "still_life:arid_desert", "still_life:blooming_desert"
   };

   private static final Map<Holder<Biome>, Boolean> BELOW = new ConcurrentHashMap<>();

   private static final class Last {
      WeakReference<GeneratorContext> ctx = new WeakReference<>(null);
      long key = Long.MIN_VALUE;
      int kind;
   }

   private static final ThreadLocal<Last[]> LAST = ThreadLocal.withInitial(() -> {
      Last[] all = new Last[16];
      for (int i = 0; i < 16; i++) {
         all[i] = new Last();
      }
      return all;
   });

   private ThemeBiome() {
   }

   public static Themes themes(GeneratorContext ctx) {
      return ctx == null || ctx.filters == null || ctx.filters.stackTiles() == null ? null : ctx.filters.stackTiles().themes();
   }

   private static boolean below(Holder<Biome> biome) {
      return BELOW.computeIfAbsent(biome, b -> b.unwrapKey().map(k -> {
         String name = k.location().getPath();
         return name.contains("cave") || name.contains("depths") || name.contains("tunnels") || name.contains("buried") || name.contains("deep_dark");
      }).orElse(false));
   }

   public static Holder<Biome> limit(GeneratorContext ctx, Holder<Biome>[] table, int quartX, int quartZ, Holder<Biome> biome) {
      Themes themes = table == null ? null : themes(ctx);
      if (themes == null || BiomeDither.water(biome) || below(biome)) {
         return biome;
      }
      int x = QuartPos.toBlock(quartX) + 2, z = QuartPos.toBlock(quartZ) + 2;
      long key = (long)x << 32 ^ z & 0xFFFFFFFFL;
      Last last = LAST.get()[quartX & 3 | (quartZ & 3) << 2];
      if (last.key != key || last.ctx.get() != ctx) {
         int kind = kind(themes, x, z);
         if (kind == Integer.MIN_VALUE) {
            // the climate is not known yet
            return biome;
         }
         last.ctx = new WeakReference<>(ctx);
         last.key = key;
         last.kind = kind;
      }
      return last.kind < 0 || table[last.kind] == null ? biome : table[last.kind];
   }

   /** Which of the biomes lies at a place, or -1. */
   public static int kind(Themes themes, int x, int z) {
      if (!themes.known()) {
         return Integer.MIN_VALUE;
      }
      Cell cell = themes.look(x, z);
      if (!Themes.inside(cell, x, z)) {
         return -1;
      }
      Themes.Zone zone = themes.zone(cell);
      float n = Themes.noise(x / 190.0F, z / 190.0F, zone.salt() + 200) + 0.3F * Themes.noise(x / 60.0F, z / 60.0F, zone.salt() + 201);
      switch (zone.kind()) {
         case Themes.BLOSSOM: {
            float at = themes.stair(zone, x, z), part = at - (int)at;
            // (a patch on one terrace ends with it)
            n += 0.35F * (Themes.hash((int)at, 11, zone.salt() + 202) - 0.5F);
            return part > 0.86F && part < 0.97F ? CLIFFS : n < -0.10F ? WISTERIA : n < 0.16F ? CHERRY : n < 0.30F ? SUGI : CARNATION;
         }
         case Themes.ASHEN:
            return themes.far(zone, x, z) > themes.foot(zone) * (0.74F + 0.2F * n) && n > -0.1F ? SCORCHED : CINDERS;
         case Themes.RED:
            return themes.dunes(zone, x, z) > 0.5F ? n > 0.1F ? FLOWERS : DUNES : themes.land(zone, x, z) > 75.0F ? PEAKS : STRATIFIED;
         default:
            return -1;
      }
   }
}
