package etcodehome.freeterraforged.world.worldgen.structure;

import java.util.ArrayList;
import java.util.List;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.densityfunction.CellSampler;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * Villages on the land as it lies. Every house of a village stands on a floor of its own height, and the game heaps up rock under it: on a
 * hillside that became a shelf out in the air with a house on it. And each kind of structure is placed without a look at the others: pyramids
 * and ruins stood in the middle of villages.
 */
public final class VillageFit {
   /** How far over the ground, and how far under it (blocks) a house's floor may lie, and on how much of it. */
   private static final int OVER = 4, INTO = 6;
   private static final float SOME = 0.12F, MUCH = 0.3F;
   /** How far (chunks) other structures on the ground keep from where a village may stand. */
   private static final int AWAY = 9;
   /** How far (chunks) villages keep from each other: the largest reach out some seven. */
   private static final int APART = 14;
   /** The world whose chunk is being given its structures on this thread. */
   private static final ThreadLocal<World> WORLD = new ThreadLocal<>();

   private record World(ChunkGeneratorStructureState state, BiomeSource biomes, GeneratorContext context) {
   }

   /** Runs the placing of a chunk's structures. */
   public static void in(ChunkGeneratorStructureState state, BiomeSource biomes, GeneratorContext context, Runnable placing) {
      if (context == null) {
         placing.run();
         return;
      }
      World outer = WORLD.get();
      WORLD.set(new World(state, biomes, context));
      try {
         placing.run();
      } finally {
         if (outer == null) {
            WORLD.remove();
         } else {
            WORLD.set(outer);
         }
      }
   }

   private VillageFit() {
   }

   /** The village with the houses that fit, and how many of them (0 to 1) do; fits is 0 where its middle does not. */
   public record Fitted(StructurePiecesBuilder pieces, float fits) {
   }

   public static Fitted fit(StructurePiecesBuilder builder, GeneratorContext context) {
      List<StructurePiece> pieces = builder.build().pieces();
      boolean[] out = new boolean[pieces.size()];
      int houses = 0;
      for (int i = 0; i < out.length; i++) {
         if (house(pieces.get(i))) {
            houses++;
            out[i] = !stands((PoolElementStructurePiece)pieces.get(i), context);
         }
      }
      if (houses == 0) {
         return new Fitted(builder, 1.0F);
      }
      if (out[0]) {
         return new Fitted(builder, 0.0F);
      }
      // what is built onto a house that goes, goes with it
      for (boolean more = true; more; ) {
         more = false;
         for (int i = 1; i < out.length; i++) {
            for (int k = 1; !out[i] && k < out.length && house(pieces.get(i)); k++) {
               if (out[k] && onto(pieces.get(i).getBoundingBox(), pieces.get(k).getBoundingBox())) {
                  out[i] = more = true;
               }
            }
         }
      }
      int gone = 0;
      List<StructurePiece> kept = new ArrayList<>();
      for (int i = 0; i < out.length; i++) {
         if (out[i]) {
            gone++;
         } else {
            kept.add(pieces.get(i));
         }
      }
      if (gone == 0) {
         return new Fitted(builder, 1.0F);
      }
      StructurePiecesBuilder made = new StructurePiecesBuilder();
      kept.forEach(made::addPiece);
      return new Fitted(made, 1.0F - gone / (float)houses);
   }

   /** A piece with a floor of one height; streets follow the ground. */
   private static boolean house(StructurePiece piece) {
      return piece instanceof PoolElementStructurePiece pool && pool.getElement().getProjection() == StructureTemplatePool.Projection.RIGID;
   }

   /** Whether one box reaches into the other by more than its edge. */
   private static boolean onto(BoundingBox a, BoundingBox b) {
      return a.minX() < b.maxX() && b.minX() < a.maxX() && a.minZ() < b.maxZ() && b.minZ() < a.maxZ() && a.minY() <= b.maxY() && b.minY() <= a.maxY();
   }

   private static boolean stands(PoolElementStructurePiece piece, GeneratorContext context) {
      BoundingBox box = piece.getBoundingBox();
      int floor = box.minY() + piece.getGroundLevelDelta(), step = box.getXSpan() < 9 && box.getZSpan() < 9 ? 2 : 3, asked = 0, over = 0, into = 0;
      for (int x = box.minX(); x <= box.maxX(); x += step) {
         for (int z = box.minZ(); z <= box.maxZ(); z += step) {
            Cell cell = CellSampler.getCachedOrLookup(context.lookup, x, z, false);
            int above = floor - 1 - context.levels.scale(cell.height);
            asked++;
            over += above > OVER ? 1 : 0;
            into += -above > INTO ? 1 : 0;
         }
      }
      return over <= SOME * asked && into <= MUCH * asked;
   }

   /** Whether a structure on the ground would stand where a village may, or a village where another one does that comes first. */
   public static boolean inVillage(Holder<Structure> structure, int chunkX, int chunkZ) {
      World world = WORLD.get();
      if (world == null || structure.value().step() != GenerationStep.Decoration.SURFACE_STRUCTURES) {
         return false;
      }
      boolean village = structure.is(StructureTags.VILLAGE);
      int away = village ? APART : AWAY;
      long seed = world.state.getLevelSeed();
      for (Holder<StructureSet> set : world.state.possibleStructureSets()) {
         if (!(set.value().placement() instanceof RandomSpreadStructurePlacement spread) || set.value().structures().isEmpty()
            || !set.value().structures().stream().allMatch(entry -> entry.structure().is(StructureTags.VILLAGE))) {
            continue;
         }
         int side = spread.spacing(), x0 = Math.floorDiv(chunkX - away, side), z0 = Math.floorDiv(chunkZ - away, side);
         for (int rx = x0; rx * side <= chunkX + away; rx++) {
            for (int rz = z0; rz * side <= chunkZ + away; rz++) {
               ChunkPos at = spread.getPotentialStructureChunk(seed, rx * side, rz * side);
               if (Math.abs(at.x - chunkX) > away || Math.abs(at.z - chunkZ) > away || at.x == chunkX && at.z == chunkZ
                  || village && turn(seed, at.x, at.z) >= turn(seed, chunkX, chunkZ)) {
                  continue;
               }
               if (grows(world, set.value(), at)) {
                  return true;
               }
            }
         }
      }
      return false;
   }

   /** Which of two villages too near to each other stays: the same seen from both. */
   private static long turn(long seed, int x, int z) {
      long h = seed ^ x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
      h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
      return h ^ h >>> 29;
   }

   /** Whether a village of the set can stand in the biomes there (it looks for its place up to two chunks off). */
   private static boolean grows(World world, StructureSet set, ChunkPos at) {
      for (int k = 0; k < 5; k++) {
         int x = at.getMiddleBlockX() + (k == 1 ? 30 : k == 2 ? -30 : 0), z = at.getMiddleBlockZ() + (k == 3 ? 30 : k == 4 ? -30 : 0);
         Cell cell = CellSampler.getCachedOrLookup(world.context.lookup, x, z, false);
         if (cell.terrain.isRiver() || cell.height <= world.context.levels.water) {
            continue;
         }
         Holder<Biome> biome = world.biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(world.context.levels.scale(cell.height)), QuartPos.fromBlock(z), world.state.randomState().sampler());
         for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            if (entry.structure().value().biomes().contains(biome)) {
               return true;
            }
         }
      }
      return false;
   }
}
