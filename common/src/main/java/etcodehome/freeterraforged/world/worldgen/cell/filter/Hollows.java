package etcodehome.freeterraforged.world.worldgen.cell.filter;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;

/**
 * The shape of the ground around each column, for surfaces that follow erosion: how far a column lies below the
 * ground around it (hollows and gullies above 0, ridges and spurs below), measured on two rings, 5 and 12 blocks out,
 * and how far the highest ground on those rings rises above it (a cliff or steep slope above). Both stay inside the
 * grid's 12-block border, so a grid needs nothing of its neighbours, and its edges blend with theirs like the slope.
 */
public record Hollows(float worldHeight, float waterLevel) implements Filter, Filter.Visitor {
   // worldHeight: blocks per unit of height
   private static final int[] NX = {1, 1, 0, -1, -1, -1, 0, 1};
   private static final int[] NZ = {0, 1, 1, 1, 0, -1, -1, -1};
   private static final float DIAG = 0.7071F;

   public static Hollows make(Levels levels) {
      return new Hollows(1.0F / levels.unit, levels.water);
   }

   @Override
   public void apply(FilterGrid map, int seedX, int seedZ, int iterations) {
      this.iterate(map, this);
   }

   @Override
   public void visit(FilterGrid map, Cell cell, int cx, int cz) {
      float h = Math.max(cell.height, this.waterLevel) * this.worldHeight;
      float[] out = new float[3];
      this.ring(map, cx, cz, 5, h, out);
      float near = out[1] > 0.0F ? out[0] / out[1] : Float.NaN;
      out[0] = 0.0F;
      out[1] = 0.0F;
      this.ring(map, cx, cz, 12, h, out);
      float far = out[1] > 0.0F ? out[0] / out[1] : Float.NaN;
      cell.hollow = Float.isNaN(near) ? 0.0F : (Float.isNaN(far) ? near : 0.6F * near + 0.4F * far);
      cell.above = out[2];
   }

   /** Adds the ring's ground less this column's (blocks) to out[0], its count to out[1], and keeps the highest in out[2]. */
   private void ring(FilterGrid map, int cx, int cz, int r, float h, float[] out) {
      for (int k = 0; k < 8; k++) {
         float d = (k & 1) == 1 ? r * DIAG : r;
         int x = cx + Math.round(NX[k] * d), z = cz + Math.round(NZ[k] * d), total = map.getTotalSize();
         if (x < 0 || z < 0 || x >= total || z >= total) {
            continue;
         }
         Cell c = map.getCellRaw(x, z);
         if (c == null || c.isAbsent()) {
            continue;
         }
         float o = Math.max(c.height, this.waterLevel) * this.worldHeight - h;
         out[0] += o;
         out[1] += 1.0F;
         out[2] = Math.max(out[2], o);
      }
   }
}
