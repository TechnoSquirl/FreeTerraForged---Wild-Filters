package etcodehome.freeterraforged.world.worldgen.biome;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;

/**
 * The biomes of zones with a theme (Themes). Worked out from the theme's own land alone, no terrain is built for it: biomes
 * are asked for all over the world. Water, shores and caves keep theirs.
 */
public final class ThemeBiome {
   private static final int WISTERIA = 0, CHERRY = 1, SUGI = 2, CARNATION = 3, CLIFFS = 4, SCORCHED = 5, CINDERS = 6, STRATIFIED = 7, PEAKS = 8, DUNES = 9, FLOWERS = 10, GLOOM = 11, ELDER = 12, GOLD = 13, GLOWCAP = 14, HILL = 15, PARTS = 16, EDGES = 24;
   /** (In this order by the numbers above; where one is not installed the land keeps its own biome.) */
   public static final String[] IDS = {
      // (only biomes the world has already: any other could put the features of all biomes out of order)
      "wythers:flower_forest", "wythers:cherry_grove", "still_life:temperate_mixed_forest", "still_life:montane_meadows", "wythers:cherry_grove", "still_life:scorched_taiga", "still_life:barren_peaks", "still_life:painted_basin", "still_life:painted_peaks", "still_life:arid_desert", "still_life:blooming_desert",
      // (the moods' own, from the Still Life add-on)
      "still_life_wythers:gloomwood", "still_life_wythers:violet_elderwood", "still_life_wythers:goldleaf_vale", "still_life_wythers:glowcap_marsh", "still_life_wythers:gloomwood_hill",
      // (from PARTS on: the open land and the grove in each of the four, in their order)
      "still_life_wythers:gloomwood_hollow", "still_life_wythers:blackthorn_thicket", "still_life_wythers:violet_glade", "still_life_wythers:moonlit_grove", "still_life_wythers:goldleaf_meadow", "still_life_wythers:crimson_grove", "still_life_wythers:glowcap_fen", "still_life_wythers:glowcap_hollow",
      // (from EDGES on: the fringe round each of the four, where the country around turns into it)
      "still_life_wythers:gloomwood_edge", "still_life_wythers:elderwood_edge", "still_life_wythers:goldleaf_edge", "still_life_wythers:glowcap_edge"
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
      boolean water = BiomeDither.water(biome);
      // (pools in the glowing marsh lie as low as the sea: a beach is not what is wanted there)
      if (themes == null || water && !(themes.moods() && biome.is(BiomeTags.IS_BEACH)) || below(biome)) {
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
      boolean marsh = last.kind == GLOWCAP || last.kind == PARTS + 6 || last.kind == PARTS + 7;
      if (last.kind < 0 || water && !marsh || last.kind >= table.length) {
         return biome;
      }
      Holder<Biome> own = table[last.kind];
      // (an add-on that knows only the four woods: their parts are the wood, their fringes the country as it is)
      return own != null ? own : last.kind >= PARTS && last.kind < EDGES && table[GLOOM + (last.kind - PARTS) / 2] != null ? table[GLOOM + (last.kind - PARTS) / 2] : biome;
   }

   /** Which of the biomes lies at a place, or -1. */
   public static int kind(Themes themes, int x, int z) {
      if (!themes.known()) {
         return Integer.MIN_VALUE;
      }
      Cell cell = themes.look(x, z);
      float edge = Themes.edge(cell, x, z);
      Themes.Zone zone = themes.zone(cell);
      boolean mood = zone.kind() >= Themes.GLOOM && zone.kind() <= Themes.GLOWCAP;
      if (edge <= 0.0F) {
         // the country round a mood turns into it: a fringe of its own first
         return mood && cell.zoneInner > 0.0F && edge > -Themes.FRINGE ? EDGES + zone.kind() - Themes.GLOOM : -1;
      }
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
         case Themes.GLOOM:
            // (the hill under the dead tree is bare)
            return themes.far(zone, x, z) < Themes.KNOLL * (0.66F + 0.16F * n) ? HILL : part(zone, x, z, GLOOM, edge);
         case Themes.ELDER:
            return part(zone, x, z, ELDER, edge);
         case Themes.GOLD:
            return part(zone, x, z, GOLD, edge);
         case Themes.GLOWCAP:
            return part(zone, x, z, GLOWCAP, edge);
         default:
            return -1;
      }
   }

   private static int part(Themes.Zone zone, int x, int z, int wood) {
      return part(zone, x, z, wood, 1.0F);
   }

   private static int part(Themes.Zone zone, int x, int z, int wood, float edge) {
      // (just inside the fringe its open land, then the rest)
      int part = edge < Themes.OPENING ? Themes.OPEN : Themes.part(zone, x, z);
      return part == Themes.WOOD ? wood : PARTS + 2 * (wood - GLOOM) + part - 1;
   }
}
