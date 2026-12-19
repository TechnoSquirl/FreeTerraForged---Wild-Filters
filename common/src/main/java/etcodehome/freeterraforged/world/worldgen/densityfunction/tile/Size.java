package etcodehome.freeterraforged.world.worldgen.densityfunction.tile;

/** The width of a square of cells: "size" inside its border, "total" with the border on both sides. */
public record Size(int size, int border, int total) {
   public static Size of(int size, int border) {
      return new Size(size, border, size + 2 * border);
   }
}
