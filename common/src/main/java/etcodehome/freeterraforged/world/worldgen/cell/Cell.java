package etcodehome.freeterraforged.world.worldgen.cell;

import etcodehome.freeterraforged.concurrent.Resource;
import etcodehome.freeterraforged.concurrent.SimpleResource;
import etcodehome.freeterraforged.concurrent.pool.ThreadLocalPool;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.river.RiverCarverSettings;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.Terrain;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;

public class Cell {
    private static final Cell DEFAULTS = new Cell();
    private static final Cell EMPTY = new Cell() {

        @Override
        public boolean isAbsent() {
            return true;
        }
    };
    private static final ThreadLocalPool<Cell> POOL = new ThreadLocalPool<>(32, Cell::new, Cell::reset);
    public static final ThreadLocal<Resource<Cell>> LOCAL = ThreadLocal.withInitial(() -> {
        return new SimpleResource<>(new Cell(), Cell::reset);
    });

    /// Surface height represented as a terrainScaler factor.
    /// Range -X.XF to +X.XF
    public float height;

    /// Surface height change caused by erosion filter pass represented as a terrainscaler factor
    /// Range -X.XF to +X.XF
    public float heightErosion;

    /// Surface height before the erosion pass runs (pre-filter) represented as a terrainScaler factor
    /// Range -X.XF to +X.XF
    public float preErosionHeight;
    public float sediment;
    public float gradient;
    public float continentId;
    public float continentSizeModifier;

    /// Relative position inside the presets control point bands.
    /// Control point preset band values alter what the empirical value conceptually maps to.
    /// Range | 0.0F to 1.0F (Normalized)
    public float controlPoint;

    public float waterTable;
    /** The land's height and erosion before any river was carved into it (Heightmap.applyRivers): a real place's land starts from there. */
    public float uncarved;
    public float uncarvedErosion;
    /** How much this is the side of a gorge below a waterfall, 0 to 1. */
    public float gorge;
    /** By a waterfall, land that stays as it is carved: the rock that divides it, and the bowl a tall one has worn. */
    public boolean rock;
    /** How near this is to a waterfall, 0 to 1. */
    public float fall;
    public float continentDistance;
    public float terrainRegionId;
    public float terrainRegionEdge;
    /** In a land of zones: 0 on the border between two, 1 where the zone is all its own. */
    public float zoneInner;
    public float terrainRegionCenterX;
    public float terrainRegionCenterZ;
    public float biomeRegionId;
    public float biomeRegionEdge;
    public float biomeRegionCenterX;
    public float biomeRegionCenterZ;
    public long biomeRegionX;
    public long biomeRegionZ;
    public float macroBiomeId;
    public float riverMask;
    public float riverWaterLevel = 0.0F;
    public int continentX;
    public int continentZ;
    public float upliftVerticalScale;
    public float globalContinentScale;
    public boolean erosionMask;
    public Terrain terrain;
    public float erosion;
    public float weirdness;
    /// Vanilla continentalness parameter assigned by the remap.
    /// Range: -1.20F (C0 Island Inland) to +1.00F (C7 Continental Interior Peak)
    public float continentalness;
    // Terrain-selected erosion before rivers and climate apply biome-specific overrides.
    public float terrainErosion;
    public float temperature;
    public float moisture;

    public RiverCarverSettings.RiverZone riverZone = RiverCarverSettings.RiverZone.None;
    public byte flowAngle;
    public boolean hasFlow;
    /** How far the ground lies below the ground around it, in blocks: above 0 in hollows and gullies, below 0 on ridges and spurs (see Hollows). */
    public float hollow;
    /** How far the highest ground within about 12 blocks rises above this column, in blocks: a cliff or steep slope above it. */
    public float above;
    /** How much of this column's land is an add-on's (LandAddon): 0 none of it, 1 and over wholly. */
    public float addon;
    /** The water surface (block y) of an add-on's own water here, or 0 where there is none. */
    public float addonWater;
    /** The height (blocks) of the rock under a glacier's ice here, whose surface is the cell's height; below 0 in its meltwater; 0 elsewhere. */
    public float ice;

    public Cell() {
        this.biomeRegionEdge = 1.0F;
        this.riverMask = 1.0F;
        this.erosionMask = false;
        this.terrain = TerrainType.NONE;
        this.waterTable = 0.0F;
        this.continentSizeModifier = 1.0F;
    }

    public void copyFrom(Cell other) {
        this.height = other.height;
        this.heightErosion = other.heightErosion;
        this.sediment = other.sediment;
        this.gradient = other.gradient;
        this.continentId = other.continentId;
        this.controlPoint = other.controlPoint;
        this.continentDistance = other.continentDistance;
        this.terrainRegionId = other.terrainRegionId;
        this.terrainRegionEdge = other.terrainRegionEdge;
        this.zoneInner = other.zoneInner;
        this.terrainRegionCenterX = other.terrainRegionCenterX;
        this.terrainRegionCenterZ = other.terrainRegionCenterZ;
        this.biomeRegionId = other.biomeRegionId;
        this.biomeRegionEdge = other.biomeRegionEdge;
        this.biomeRegionCenterX = other.biomeRegionCenterX;
        this.biomeRegionCenterZ = other.biomeRegionCenterZ;
        this.biomeRegionX = other.biomeRegionX;
        this.biomeRegionZ = other.biomeRegionZ;
        this.macroBiomeId = other.macroBiomeId;
        this.riverMask = other.riverMask;
        this.continentX = other.continentX;
        this.continentZ = other.continentZ;
        this.erosionMask = other.erosionMask;
        this.terrain = other.terrain;
        this.erosion = other.erosion;
        this.weirdness = other.weirdness;
        this.continentalness = other.continentalness;
        this.terrainErosion = other.terrainErosion;
        this.temperature = other.temperature;
        this.moisture = other.moisture;
        this.continentSizeModifier = other.continentSizeModifier;
        this.riverWaterLevel = other.riverWaterLevel;
        this.riverZone = other.riverZone;
        this.waterTable = other.waterTable;
        this.uncarved = other.uncarved;
        this.uncarvedErosion = other.uncarvedErosion;
        this.gorge = other.gorge;
        this.rock = other.rock;
        this.fall = other.fall;
        this.flowAngle = other.flowAngle;
        this.hasFlow = other.hasFlow;
        this.globalContinentScale = other.globalContinentScale;
        this.hollow = other.hollow;
        this.above = other.above;
        this.addon = other.addon;
        this.addonWater = other.addonWater;
        this.ice = other.ice;
        this.upliftVerticalScale = other.upliftVerticalScale;
    }

    public Cell reset() {
        this.copyFrom(Cell.DEFAULTS);
        return this;
    }

    public boolean isAbsent() {
        return false;
    }

    public static Cell empty() {
        return Cell.EMPTY;
    }

    public static Resource<Cell> getResource() {
        Resource<Cell> resource = Cell.LOCAL.get();
        if (resource.isOpen()) {
            return Cell.POOL.get();
        }
        return resource;
    }

    public interface Visitor {
        void visit(Cell cell, int x, int z);
    }
}
