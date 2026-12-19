package etcodehome.freeterraforged.world.worldgen.cell.filter;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;

/**
 * {@link Steepness} that goes by the surface of a river or lake and not by its bed: by the bed every bank is a cliff, and loses its
 * soil to bare rock.
 */
public record WaterlineSteepness(int radius, float scaler, float waterLevel) implements Filter, Filter.Visitor {

    @Override
    public void apply(FilterGrid cellMap, int seedX, int seedZ, int iterations) {
        this.iterate(cellMap, this);
    }

    @Override
    public void visit(FilterGrid cellMap, Cell cell, int cx, int cz) {
        float totalHeightDif = 0.0F;
        final float cellSpacing = cellMap.getCellSpacing() > 0.0F ? cellMap.getCellSpacing() : 1.0F;
        for (int dz = -1; dz <= 2; ++dz) {
            for (int dx = -1; dx <= 2; ++dx) {
                if (dx != 0 || dz != 0) {
                    int x = cx + dx * this.radius;
                    int z = cz + dz * this.radius;
                    Cell neighbour = cellMap.getCellRaw(x, z);
                    if (!neighbour.isAbsent()) {
                        float height = Math.max(neighbour.height, this.waterLevel);
                        if (neighbour.terrain.isRiver() || neighbour.terrain.isLake()) {
                            height = Math.max(height, neighbour.riverWaterLevel);
                        }
                        totalHeightDif += Math.abs(cell.height - height) / (this.radius * cellSpacing);
                    }
                }
            }
        }
        cell.gradient = totalHeightDif * this.scaler;
    }

    public static WaterlineSteepness make(int radius, float scaler, Levels levels) {
        return new WaterlineSteepness(radius, scaler, levels.water);
    }
}
