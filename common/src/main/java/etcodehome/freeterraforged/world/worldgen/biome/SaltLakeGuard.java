package etcodehome.freeterraforged.world.worldgen.biome;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.filter.ChunkFilterGrid;

/**
 * Salt lakes only on flat ground. Still Life places its salt lake biome for a whole dry climate band, whatever the
 * slope, so its crust and pools covered hillsides. Here a salt lake is kept only where the finished terrain (after
 * every filter) rises or falls by at most a few blocks over 32; elsewhere the biome is picked again with the climate's
 * erosion moved to rougher ground (WorldgenBiomeSelection does the picking: see its "finish").
 */
public final class SaltLakeGuard {
   /** Most rise or fall over 32 blocks of finished ground under a salt lake. */
   public static final float MAX_RELIEF = 4.0F;
   /** The erosion offsets tried in turn when a salt lake is refused. */
   public static final long[] EROSION_OFFSETS = {Climate.quantizeCoord(-0.25F), Climate.quantizeCoord(-0.5F), Climate.quantizeCoord(0.3F)};
   private static final int[] RX = {16, -16, 0, 0, 8, -8, 0, 0, 11, -11, 11, -11, 6, -6, 6, -6};
   private static final int[] RZ = {0, 0, 16, -16, 0, 0, 8, -8, 11, 11, -11, -11, 6, 6, -6, -6};
   private static final Map<Holder<Biome>, Boolean> SALT = new ConcurrentHashMap<>();

   private static final class Last {
      WeakReference<GeneratorContext> ctx = new WeakReference<>(null);
      long key = Long.MIN_VALUE;
      boolean finished;
      boolean flat;
   }

   // one entry for each of a chunk's 16 biome columns, which are asked in turn
   private static final ThreadLocal<Last[]> LAST = ThreadLocal.withInitial(() -> {
      Last[] all = new Last[16];
      for (int i = 0; i < 16; i++) {
         all[i] = new Last();
      }
      return all;
   });
   private static final ThreadLocal<Cell> RAW = ThreadLocal.withInitial(Cell::new);

   private SaltLakeGuard() {
   }

   public static boolean salt(Holder<Biome> biome) {
      return SALT.computeIfAbsent(biome, b -> b.unwrapKey().map(k -> {
         String p = k.location().getPath();
         return p.contains("salt_lake") || p.contains("salt_flat");
      }).orElse(false));
   }

   /**
    * Whether the ground round a biome cell is flat enough for a salt lake. finished: by the finished terrain (a chunk
    * being generated asks so); otherwise by the raw land, cheaply, with nothing built: a search for a biome (locate, a
    * preview, the spawn search) asks all over the world.
    */
   public static boolean flat(GeneratorContext ctx, int quartX, int quartZ, boolean finished) {
      if (ctx == null) {
         return true;
      }
      long key = ((long)quartX << 32) ^ (quartZ & 0xFFFFFFFFL);
      Last last = LAST.get()[(quartX & 3) | ((quartZ & 3) << 2)];
      if (last.key == key && last.finished == finished && last.ctx.get() == ctx) {
         return last.flat;
      }
      boolean built = finished && ctx.filteredChunkCache != null;
      int x = QuartPos.toBlock(quartX) + 2, z = QuartPos.toBlock(quartZ) + 2;
      float c = built ? height(ctx, x, z) : rawHeight(ctx, x, z), lo = c, hi = c;
      boolean flat = !Float.isNaN(c);
      for (int i = 0; flat && i < RX.length; i++) {
         float h = built ? height(ctx, x + RX[i], z + RZ[i]) : rawHeight(ctx, x + RX[i], z + RZ[i]);
         if (Float.isNaN(h)) {
            flat = true;
            break;
         }
         lo = Math.min(lo, h);
         hi = Math.max(hi, h);
         flat = hi - lo <= MAX_RELIEF;
      }
      if (last.ctx.get() != ctx) {
         last.ctx = new WeakReference<>(ctx);
      }
      last.key = key;
      last.finished = finished;
      last.flat = flat;
      return flat;
   }

   /** The raw height at a block (no filters), in blocks: cheap, nothing is built. */
   private static float rawHeight(GeneratorContext ctx, int x, int z) {
      Cell cell = RAW.get().reset();
      ctx.heightmap.applyRaw(cell, (float)x, (float)z, false);
      return cell.height / ctx.levels.unit;
   }

   /** Finished (filtered) height at a block, in blocks, or NaN where the chunk's cells cannot be had. */
   private static float height(GeneratorContext ctx, int x, int z) {
      try {
         Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(x >> 4, z >> 4);
         if (cells == null) {
            return Float.NaN;
         }
         Cell cell = ChunkFilterGrid.getPaddedCell(cells, x & 15, z & 15);
         return cell == null ? Float.NaN : cell.height / ctx.levels.unit;
      } catch (RuntimeException e) {
         return Float.NaN;
      }
   }
}
