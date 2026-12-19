package etcodehome.freeterraforged.world.worldgen.cell.terrain.region;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.CellPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Themes;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;

/** The land of zones (ZoneMap): each zone's own in its middle, and mountains on top of it along its borders. */
public record ZoneLand(CellPopulator zones, CellPopulator borders, float wallHeight, float across) implements CellPopulator {
    @Override
    public void apply(Cell cell, float x, float z) {
        float wall = 1.0F - cell.terrainRegionEdge;
        float inner = cell.zoneInner;
        if (inner >= 1.0F) {
            this.zones.apply(cell, x, z);
        } else {
            // the same low land on both sides of a border: the zones' own would meet there in a step
            this.borders.apply(cell, x, z);
            float height = cell.height, weirdness = cell.weirdness, erosion = cell.erosion;
            if (inner > 0.0F) {
                this.zones.apply(cell, x, z);
                cell.height = height + (cell.height - height) * inner;
                cell.weirdness = weirdness + (cell.weirdness - weirdness) * inner;
                cell.erosion = erosion + (cell.erosion - erosion) * inner;
            }
        }
        if (wall <= 0.0F) {
            return;
        }
        // a body that is always there, so that a wall stays a wall, and the mountains' own ridges and peaks on it
        float crest = ZoneMap.crest(x * this.across, z * this.across);
        // spurs and gullies down its sides, and no smooth body under them (it stood as one great smooth slope)
        float spurs = ZoneMap.crest(x * this.across * 2.6F + 977.0F, z * this.across * 2.6F - 311.0F);
        float fine = ZoneMap.crest(x * this.across * 6.1F - 433.0F, z * this.across * 6.1F + 157.0F);
        float body = 0.45F * (0.45F + 1.1F * Themes.noise(x * this.across / 340.0F, z * this.across / 340.0F, 991) + 0.55F);
        cell.height += this.wallHeight * wall * (Math.max(0.1F, body - 0.12F) + 0.95F * crest + 0.3F * (spurs - 0.3F) + 0.1F * (fine - 0.3F));
        if (wall >= 0.28F) {
            cell.terrain = TerrainType.MOUNTAIN_CHAIN;
        }
    }
}
