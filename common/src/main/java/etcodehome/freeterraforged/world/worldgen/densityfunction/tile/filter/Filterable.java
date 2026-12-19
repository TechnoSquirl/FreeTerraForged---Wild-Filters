package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.Size;

/** A square of cells with a border, as the filter stack works on it. */
public interface Filterable {
   /** The block x of the first cell, the border included (as FreeTerraForged's grids count). */
   int getBlockX();

   int getBlockZ();

   Size getBlockSize();

   Cell[] getBacking();
}
