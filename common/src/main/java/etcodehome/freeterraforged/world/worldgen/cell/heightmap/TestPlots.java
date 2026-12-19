package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.CellPopulator;

/**
 * A world laid out for trying settings: squares of 800 blocks (50 chunks), one climate per column going east and
 * mountains / other land alternating going south, with no transition between them. The pattern repeats for ever.
 * The first chunk of every plot along each side is a border, flattened to y 63 and laid in pink wool once the chunk
 * is otherwise done (see ChunkPasses), so where one plot ends and the next begins is plain to see.
 *
 * Every plot is a sample of its own: its 800 blocks are cut from the middle of a square of land 8,192 blocks wide that
 * no other plot uses, far out (from BASE) where nobody goes. Whatever shapes the land (noise, rivers, filters, land add-ons)
 * is worked out there, where the plot's own climate and kind of land carry on for thousands of blocks past its edges,
 * so nothing runs on from one plot into the next and nothing at an edge comes from the neighbour. land() gives the far
 * place of a block; a place that is far already is left as it is, so it may be asked more than once.
 * After GRID plots (100,800 blocks) the samples repeat.
 */
public final class TestPlots implements CellPopulator {
   public static final int SIZE = 800;
   /** How wide the border strip at the start of each plot is (one chunk). */
   public static final int BORDER = 16;
   /** The height the border is laid at. */
   public static final int BORDER_Y = 63;
   /** How many plots each way before the samples repeat (even, and a multiple of 6: the climates and kinds still fit). */
   private static final int GRID = 126;
   /** How far apart the plots' samples are taken, and where a plot lies in its square (whole chunks). */
   private static final int SPACING = 8192;
   private static final int MARGIN = (SPACING - SIZE) / 2;
   /** Where the samples begin: places from here on are samples' already. Single blocks are still exact in a float here. */
   private static final int BASE = 1 << 20;
   /** Whether the world the Still Life bridge was last asked about is a test-plots world (MixinLifeforgedClimate). */
   public static volatile boolean bridgeOnPlots;
   public static final String[] CLIMATES = {"cold_dry", "cold_wet", "temperate_dry", "temperate_wet", "hot_dry", "hot_wet"};
   // the middles of the game's own climate bands (frozen, temperate, hot; arid, humid), so the usual biomes grow there
   // (hot_wet in the hottest of its band: the Still Life add-on's karst grows nowhere cooler)
   private static final float[] TEMPERATURE = {-0.7F, -0.7F, 0.0F, 0.0F, 0.75F, 0.95F};
   private static final float[] MOISTURE = {-0.6F, 0.6F, -0.6F, 0.6F, -0.6F, 0.6F};
   private final CellPopulator mountains;
   private final CellPopulator lowlands;
   private final float frequency;

   public TestPlots(CellPopulator mountains, CellPopulator lowlands, float frequency) {
      this.mountains = mountains;
      this.lowlands = lowlands;
      this.frequency = frequency;
   }

   public static boolean on(GeneratorContext context) {
      return context != null && context.preset != null && context.preset.filters() != null && context.preset.filters().testPlots;
   }

   /** Where the land of this block (its x or its z) is taken from. */
   public static int land(int v) {
      if (v >= BASE) {
         return v;
      }
      int plot = Math.floorDiv(v, SIZE);
      return BASE + Math.floorMod(plot, GRID) * SPACING + MARGIN + v - plot * SIZE;
   }

   public static float land(float v) {
      if (v >= BASE) {
         return v;
      }
      int block = (int)Math.floor(v);
      return land(block) + (v - block);
   }

   /** The same for a chunk (plots are whole chunks, and so is the way to their land). */
   public static int landChunk(int chunk) {
      return land(chunk << 4) >> 4;
   }

   /** Which plot along its axis a block is in, for a block of the world or of a plot's land. */
   public static int plotOf(int v) {
      return plot(v);
   }

   private static int plot(float v) {
      return v >= BASE ? (int)Math.floor((v - BASE) / SPACING) : Math.floorDiv((int)Math.floor(v), SIZE);
   }

   /** Whether this block column is in the border between plots. */
   public static boolean border(int x, int z) {
      return Math.floorMod(x, SIZE) < BORDER || Math.floorMod(z, SIZE) < BORDER;
   }

   /** 0 to 5: which climate the column of plots at this block has. */
   public static int climate(float x) {
      return Math.floorMod(plot(x), 6);
   }

   public static boolean mountains(float z) {
      return Math.floorMod(plot(z), 2) == 0;
   }

   public static String name(float x, float z) {
      return CLIMATES[climate(x)] + (mountains(z) ? " mountains" : " lowlands");
   }

   @Override
   public void apply(Cell cell, float x, float z) {
      // inland everywhere: no coast or ocean cuts into a plot
      cell.controlPoint = 1.0F;
      cell.waterTable = 0.0F;
      if (mountains(z / this.frequency)) {
         this.mountains.apply(cell, x, z);
      } else {
         this.lowlands.apply(cell, x, z);
      }
   }

   /** Gives the column its plot's climate, in place of the world's. */
   public static void climate(Cell cell, float x) {
      int c = climate(x);
      cell.temperature = TEMPERATURE[c];
      cell.moisture = MOISTURE[c];
      cell.biomeRegionEdge = 1.0F;
   }
}
