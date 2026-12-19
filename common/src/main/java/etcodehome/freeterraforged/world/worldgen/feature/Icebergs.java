package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.concurrent.ConcurrentHashMap;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Icebergs on cold open sea: broken slabs and leaning peaks, most of each under water. Only where the sea is deep all round
 * one: none in a river, a lake or a river's mouth (Still Life's ice lay across rivers like a dam).
 */
public final class Icebergs {
   /** The climate's temperature at sea level, -1 to 1. */
   public interface Warmth {
      float at(int x, int z);
   }

   private record Berg(float x, float z, float wide, float high, float turn, float lean, boolean flat, int salt) {
   }

   private static final Berg NONE = new Berg(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, 0);
   /** Squares this wide hold one at most. */
   private static final int EVERY = 136;

   private final GeneratorContext context;
   private final Warmth warmth;
   private final int seed;
   private final ConcurrentHashMap<Long, Berg> known = new ConcurrentHashMap<>();

   public Icebergs(GeneratorContext context, Warmth warmth, int seed) {
      this.context = context;
      this.warmth = warmth;
      this.seed = seed;
   }

   private Berg berg(int i, int j) {
      long key = (long)i << 32 ^ j & 0xFFFFFFFFL;
      Berg berg = this.known.get(key);
      if (berg == null) {
         if (this.known.size() > 20000) {
            this.known.clear();
         }
         berg = this.make(i, j);
         this.known.put(key, berg);
      }
      return berg;
   }

   private Berg make(int i, int j) {
      float x = (i + 0.2F + 0.6F * Themes.hash(i, j, this.seed + 1)) * EVERY, z = (j + 0.2F + 0.6F * Themes.hash(i, j, this.seed + 2)) * EVERY;
      float cold = (-0.60F - this.warmth.at((int)x, (int)z)) / 0.16F;
      // they drift together: many in one place, none in the next
      float drift = 0.5F + 0.9F * Themes.noise(x / 900.0F, z / 900.0F, this.seed + 3);
      if (!(cold > 0.0F) || Themes.hash(i, j, this.seed + 4) > 0.75F * Math.min(1.0F, cold) * Math.max(0.0F, drift)) {
         return NONE;
      }
      float size = Themes.hash(i, j, this.seed + 5), wide = 6.0F + 24.0F * size * size, high = (4.0F + 0.62F * wide) * (0.7F + 0.6F * Themes.hash(i, j, this.seed + 6));
      boolean flat = Themes.hash(i, j, this.seed + 7) < 0.35F;
      float deep = this.context.levels.water - (8.0F + 0.45F * wide) * this.context.levels.unit;
      Cell cell = new Cell();
      for (int k = 0; k < 17; k++) {
         double a = k * Math.PI / 4.0;
         float far = k == 0 ? 0.0F : k < 9 ? wide + 8.0F : wide + 46.0F;
         cell.reset();
         this.context.heightmap.sampleHydrologyTerrain(cell, x + far * (float)Math.cos(a), z + far * (float)Math.sin(a), this.context.heightmap.controlPoints().shallowOcean);
         if (cell.height > (k < 9 ? deep : this.context.levels.water - 5.0F * this.context.levels.unit)) {
            return NONE;
         }
      }
      return new Berg(x, z, wide, flat ? 0.45F * high : high, (float)(Math.PI * 2.0 * Themes.hash(i, j, this.seed + 8)), 0.5F * Themes.hash(i, j, this.seed + 9), flat, this.seed + i * 7919 + j * 104729);
   }

   /** {How many blocks it stands over the sea, how many it goes under it} at a column, or null. */
   public float[] at(int x, int z) {
      float[] out = null;
      int ci = Math.floorDiv(x, EVERY), cj = Math.floorDiv(z, EVERY);
      for (int j = cj - 1; j <= cj + 1; j++) {
         for (int i = ci - 1; i <= ci + 1; i++) {
            Berg b = this.berg(i, j);
            if (b == NONE || Math.abs(x - b.x) > 1.7F * b.wide + 4.0F || Math.abs(z - b.z) > 1.7F * b.wide + 4.0F) {
               continue;
            }
            float c = (float)Math.cos(b.turn), s = (float)Math.sin(b.turn), u = ((x - b.x) * c + (z - b.z) * s) / 1.25F, v = ((z - b.z) * c - (x - b.x) * s) / 0.8F;
            // broken, not round: its sides are cut by a few straight planes
            float edge = 0.0F;
            for (int k = 0; k < 7; k++) {
               double a = (k + 0.7 * Themes.hash(k, 1, b.salt)) / 7.0 * Math.PI * 2.0;
               edge = Math.max(edge, (u * (float)Math.cos(a) + v * (float)Math.sin(a)) / (b.wide * (0.72F + 0.4F * Themes.hash(k, 2, b.salt))));
            }
            edge += 0.10F * Themes.noise(x / 6.0F, z / 6.0F, b.salt + 3);
            if (edge >= 1.0F) {
               continue;
            }
            float in = 1.0F - Math.max(0.0F, edge), side = u / b.wide, up;
            if (b.flat) {
               up = b.high * Math.min(1.0F, 3.4F * in) * (1.0F + b.lean * side) + 1.1F * Themes.noise(x / 7.0F, z / 7.0F, b.salt + 4);
            } else {
               // a peak or two, off to one side, with a ridge between them
               float px = (Themes.hash(5, 5, b.salt) - 0.5F) * 0.7F * b.wide, pz = (Themes.hash(6, 5, b.salt) - 0.5F) * 0.7F * b.wide;
               float far = (float)Math.hypot(u - px, v - pz) / b.wide, two = (float)Math.hypot(u + 1.1F * px, v + 1.1F * pz) / b.wide;
               float peak = Math.max(1.0F - 1.25F * far, 0.68F * (1.0F - 1.5F * two));
               up = b.high * Math.min(0.18F + Math.max(0.0F, peak), 2.6F * in) + 2.4F * Themes.noise(x / 5.0F, z / 5.0F, b.salt + 5) * Math.min(1.0F, 2.0F * in);
            }
            float down = (2.0F + 1.5F * b.high + 0.25F * b.wide) * (float)Math.sqrt(in);
            if (out == null || up > out[0]) {
               out = new float[] {Math.max(0.0F, up), down};
            }
         }
      }
      return out;
   }

   /** Once the chunk's surface is laid. */
   public static void surface(ChunkAccess chunk, GeneratorContext ctx) {
      Icebergs bergs = ctx.filters == null || ctx.filters.stackTiles() == null ? null : ctx.filters.stackTiles().icebergs();
      if (bergs == null || ctx.filteredChunkCache == null) {
         return;
      }
      int cx = chunk.getPos().x, cz = chunk.getPos().z, sea = ctx.levels.scale(ctx.levels.water) - 1;
      boolean any = false;
      for (int k = 0; k < 9 && !any; k++) {
         Berg b = bergs.berg(Math.floorDiv((cx << 4) + 8, EVERY) + k % 3 - 1, Math.floorDiv((cz << 4) + 8, EVERY) + k / 3 - 1);
         any = b != NONE && Math.abs(b.x - (cx << 4) - 8) < 1.7F * b.wide + 14.0F && Math.abs(b.z - (cz << 4) - 8) < 1.7F * b.wide + 14.0F;
      }
      if (!any) {
         return;
      }
      Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(cx, cz);
      MutableBlockPos at = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         int x = (cx << 4) + (i & 15), z = (cz << 4) + (i >> 4), floor = ctx.levels.scale(cells[i].height);
         float[] ice = floor > sea - 3 || cells[i].terrain.isRiver() || cells[i].terrain.isLake() ? null : bergs.at(x, z);
         if (ice == null) {
            continue;
         }
         int top = sea + Math.round(ice[0]), low = Math.max(floor + 3, sea - Math.round(ice[1]));
         for (int y = low; y <= top; y++) {
            BlockState state = chunk.getBlockState(at.set(x, y, z));
            if (!state.isAir() && state.getFluidState().isEmpty() && !state.is(Blocks.ICE)) {
               continue;
            }
            // bands of old blue ice, bent a little; snow on what lies flat enough to hold it
            float band = Themes.noise((y + 3.0F * Themes.noise(x / 19.0F, z / 19.0F, 711)) / 3.1F, 0.5F, 712) + 0.35F * Themes.noise(x / 9.0F, z / 9.0F + y / 4.0F, 713);
            chunk.setBlockState(at, (y == top && top > sea + 1 && Themes.hash(x, z, 714) < 0.85F ? Blocks.SNOW_BLOCK : band > 0.16F || y < sea - 5 && band > -0.1F ? Blocks.BLUE_ICE : Blocks.PACKED_ICE).defaultBlockState(), false);
         }
      }
   }
}
