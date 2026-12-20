package etcodehome.freeterraforged.world.worldgen.addon;

import net.minecraft.world.level.levelgen.RandomState;
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.jetbrains.annotations.Nullable;
import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;

/** The land add-ons there are (LandAddon), in the order they were registered. */
public final class LandAddons {
   /** From this much of Cell.addon on, ground is an add-on's. */
   public static final float MARK = 0.05F;
   private static volatile List<LandAddon> all = List.of();
   private static volatile boolean said;

   private LandAddons() {
   }

   public static synchronized void register(LandAddon addon) {
      if (!all.contains(addon)) {
         List<LandAddon> more = new ArrayList<>(all);
         more.add(addon);
         all = List.copyOf(more);
      }
   }

   public static List<LandAddon> all() {
      return all;
   }

   public static List<LandAddon.World> open(LandAddon.Land land) {
      return all.stream().map(addon -> addon.open(land)).toList();
   }

   /** An add-on's own among the lands of a world (in the order they were registered), or null. */
   @Nullable
   public static LandAddon.World world(LandAddon addon, List<LandAddon.World> worlds) {
      int at = all.indexOf(addon);
      return at >= 0 && at < worlds.size() ? worlds.get(at) : null;
   }

   public static List<String> biomes() {
      return all.stream().flatMap(addon -> addon.biomes().stream()).toList();
   }

   /** The provinces of the last world asked for: the surface rule asks once a chunk. */
   private static volatile Last last;

   private record Last(RandomState world, LandAddon.Provinces provinces) {
   }

   /** The first add-on's rock provinces for a world, or null where none has any. */
   @Nullable
   public static LandAddon.Provinces provinces(RandomState world) {
      Last known = last;
      if (known == null || known.world() != world) {
         known = new Last(world, all.stream().map(addon -> addon.provinces(world)).filter(Objects::nonNull).findFirst().orElse(null));
         last = known;
      }
      return known.provinces();
   }

   @Nullable
   public static LandAddon.Rock rock(Holder<Biome> biome, float mark) {
      for (LandAddon addon : all) {
         LandAddon.Rock rock = addon.rock(biome, mark);
         if (rock != null) {
            return rock;
         }
      }
      return null;
   }

   public static void early(WorldGenLevel level, ChunkAccess chunk, GeneratorContext context) {
      each(chunk, addon -> addon.early(level, chunk, context));
   }

   public static void late(WorldGenLevel level, ChunkAccess chunk, GeneratorContext context) {
      each(chunk, addon -> addon.late(level, chunk, context));
   }

   /** A failure must never cost the chunk; the first is told. */
   private static void each(ChunkAccess chunk, Consumer<LandAddon> work) {
      for (LandAddon addon : all) {
         try {
            work.accept(addon);
         } catch (RuntimeException e) {
            if (!said) {
               said = true;
               FTFCommon.LOGGER.warn("{} could not finish the chunk {} (further ones are not logged)", addon.getClass().getName(), chunk.getPos(), e);
            }
         }
      }
   }
}
