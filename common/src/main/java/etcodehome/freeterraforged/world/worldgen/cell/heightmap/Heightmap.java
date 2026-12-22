package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import org.jetbrains.annotations.Nullable;

import etcodehome.freeterraforged.data.worldgen.preset.settings.WorldSettings.ControlPoints;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.Terrain;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.ZoneLand;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.ZoneMap;
import etcodehome.freeterraforged.world.worldgen.densityfunction.CellSampler;
import etcodehome.freeterraforged.data.worldgen.preset.PresetNoiseData;
import etcodehome.freeterraforged.data.worldgen.preset.PresetTerrainTypeNoise;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.data.worldgen.preset.settings.TerrainSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.WorldSettings;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.biome.ReferenceWeirdness;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.CellPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.climate.Climate;
import etcodehome.freeterraforged.world.worldgen.cell.continent.Continent;
import etcodehome.freeterraforged.world.worldgen.cell.continent.ContinentLerper2;
import etcodehome.freeterraforged.world.worldgen.cell.continent.ContinentLerper3;
import etcodehome.freeterraforged.data.worldgen.preset.settings.ContinentType;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.ContinentalHydrology;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.Rivermap;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.Blender;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.ClimateParameterSampler;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.IslandBlender;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.Populators;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.populator.ArchipelagoPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.populator.TerrainPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.populator.VariedMountainPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.populator.VolcanoPopulator;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.provider.TerrainProvider;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.RegionLerper;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.RegionModule;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.RegionSelector;
import etcodehome.freeterraforged.world.worldgen.noise.NoiseUtil;
import etcodehome.freeterraforged.world.worldgen.noise.function.DistanceFunction;
import etcodehome.freeterraforged.world.worldgen.noise.function.EdgeFunction;
import etcodehome.freeterraforged.world.worldgen.noise.function.Interpolation;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noises;
import etcodehome.freeterraforged.world.worldgen.util.Seed;
import net.minecraft.core.HolderGetter;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noise;
import etcodehome.freeterraforged.world.worldgen.perf.WorldgenPerfTracker;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

public record Heightmap(
    CellPopulator terrain,
    CellPopulator region,
    Continent continent,
    Climate climate,
    Levels levels,
    ControlPoints controlPoints,
    float terrainFrequency,
    @Nullable TerrainCeiling terrainCeiling,
    /** Which water is the open sea (OpenSea), made when first asked. */
    OpenSea[] sea,
	Shape[] shape,
	FilterSettings.Extras extras
) implements AutoCloseable {
	public Heightmap(CellPopulator terrain, CellPopulator region, Continent continent, Climate climate, Levels levels, ControlPoints controlPoints, float terrainFrequency, @Nullable TerrainCeiling terrainCeiling) {
		this(terrain, region, continent, climate, levels, controlPoints, terrainFrequency, terrainCeiling, new OpenSea[1], new Shape[1], new FilterSettings.Extras(false));
	}

	
	/**
	 * The world's finished land (our filter stack's tiles, which FreeTerraForged's own height filters run in), given to
	 * other mods that plan on the land ahead of it being generated (Streams Reflowing's planning threads): without it they
	 * read the land as it is before any filter, and their streams float where the filters lowered it and cut gorges
	 * (leaving spires) where they raised it. Registered by StackTiles (a record has no field for it), matched by identity.
	 */
	public interface FinishedLand {
		Heightmap heightmap();

		boolean wanted();

		void applyPoint(Cell cell, float x, float z);
	}

	@SuppressWarnings("unchecked")
	static volatile WeakReference<FinishedLand>[] FINISHED = new WeakReference[0];

	@SuppressWarnings("unchecked")
	public static synchronized void registerFinished(FinishedLand land) {
		List<WeakReference<FinishedLand>> kept = new ArrayList<>();
		for (WeakReference<FinishedLand> ref : FINISHED) {
			FinishedLand other = ref.get();
			if (other != null && other != land && other.heightmap() != land.heightmap()) {
				kept.add(ref);
			}
		}
		kept.add(new WeakReference<>(land));
		FINISHED = kept.toArray(new WeakReference[0]);
	}

	@SuppressWarnings("unchecked")
	public static synchronized void unregisterFinished(FinishedLand land) {
		List<WeakReference<FinishedLand>> kept = new ArrayList<>();
		for (WeakReference<FinishedLand> ref : FINISHED) {
			FinishedLand other = ref.get();
			if (other != null && other != land) {
				kept.add(ref);
			}
		}
		FINISHED = kept.toArray(new WeakReference[0]);
	}

	private boolean openSea(float x, float z) {
		OpenSea open = this.sea[0];
		if (open == null) {
			open = this.sea[0] = new OpenSea(this, this.levels.water);
		}
		return open.at(x, z);
	}

	public void apply(Cell cell, float x, float z, boolean applyClimate) {
		this.apply0(cell, x, z, applyClimate);
		WeakReference<FinishedLand>[] finished = FINISHED;
		for (int i = 0; i < finished.length; i++) {
			FinishedLand land = finished[i].get();
			if (land != null && land.heightmap() == this) {
				if (land.wanted()) {
					land.applyPoint(cell, x, z);
				}
				return;
			}
		}
	}

	/** The land as it is before any filter, whichever thread asks (apply may give a planner the finished land). */
	public void applyRaw(Cell cell, float x, float z, boolean applyClimate) {
		this.apply0(cell, x, z, applyClimate);
	}

	private void apply0(Cell cell, float x, float z, boolean applyClimate) {
		if (!WorldgenPerfTracker.ACTIVE) {
			this.applyTerrain(cell, x, z);
			this.applyRivers(cell, x, z, this.continent.getRivermap(cell));
			this.applyClimate(cell, x, z, applyClimate);
			return;
		}
		WorldgenPerfTracker.ThreadStats ts = WorldgenPerfTracker.stats();
		long t0 = System.nanoTime();
		this.applyTerrain(cell, x, z);
		long t1 = System.nanoTime();
		this.applyRivers(cell, x, z, this.continent.getRivermap(cell));
		long t2 = System.nanoTime();
		this.applyClimate(cell, x, z, applyClimate);
		long t3 = System.nanoTime();
		ts.heightmapApplyCount++;
		ts.heightmapApplyNanos += (t3 - t0);
		ts.cellTerrainNanos += (t1 - t0);
		ts.cellRiverNanos += (t2 - t1);
		ts.cellClimateNanos += (t3 - t2);
	}
	
	public void applyTerrain(Cell cell, float x, float z) {
        if (this.terrain instanceof TestPlots) {
            x = TestPlots.land(x);
            z = TestPlots.land(z);
        }
        cell.terrain = TerrainType.FLATS;
        this.continent.apply(cell, x, z);
        this.region.apply(cell, x, z);
        this.terrain.apply(cell, x * this.terrainFrequency, z * this.terrainFrequency);
        if (this.terrainCeiling != null) {
            cell.height = this.terrainCeiling.apply(cell.height);
        }
	}

	/**
	 * Fast terrain elevation probe for Voronoi hydrology solving: short-circuits open-ocean nodes
	 * ({@code controlPoint <= shallowOceanCP}) before evaluating region selection, mountain chains,
	 * and terrain populators.
	 *
	 * @return {@code true} if the sample was short-circuited as guaranteed ocean
	 */
	public boolean sampleHydrologyTerrain(Cell cell, float x, float z, float shallowOceanCP) {
        cell.terrain = TerrainType.FLATS;
        this.continent.apply(cell, x, z);
        if (cell.controlPoint <= shallowOceanCP) {
            float cpFrac = shallowOceanCP > 1.0e-4F
                    ? Math.clamp(cell.controlPoint / shallowOceanCP, 0.0F, 1.0F)
                    : 0.0F;
            cell.height = Math.max(0.0F, this.levels.water - this.levels.unit * (6.0F + 28.0F * (1.0F - cpFrac)));
            return !this.island(cell, x, z);
        }
        this.region.apply(cell, x, z);
        this.terrain.apply(cell, x * this.terrainFrequency, z * this.terrainFrequency);
        if (this.terrainCeiling != null) {
            cell.height = this.terrainCeiling.apply(cell.height);
        }
        Shape s = this.shape[0];
        if (s != null) {
            s.apply(cell, x, z);
        }
        return false;
	}

	/**
	 * Islands lie in the open sea, where no land was looked for: none had a river or a lake. Gives the cell an island's land where
	 * there is some (with Finished rivers).
	 */
	private boolean island(Cell cell, float x, float z) {
        if (!this.extras.rivers || !(this.terrain instanceof IslandBlender islands) || !islands.near(x * this.terrainFrequency, z * this.terrainFrequency)) {
            return false;
        }
        float sea = cell.height;
        this.region.apply(cell, x, z);
        this.terrain.apply(cell, x * this.terrainFrequency, z * this.terrainFrequency);
        if (this.terrainCeiling != null) {
            cell.height = this.terrainCeiling.apply(cell.height);
        }
        Shape s = this.shape[0];
        if (s != null) {
            s.apply(cell, x, z);
        }
        if (cell.height <= this.levels.water) {
            cell.height = Math.min(cell.height, this.levels.water - this.levels.unit);
            cell.terrain = TerrainType.FLATS;
            return false;
        }
        return true;
	}

	/** What the terrain's own land is given before any river is carved into it (real places' land): rivers are planned on it. */
	public interface Shape {
		void apply(Cell cell, float x, float z);

		/** Whether it can tell yet what lies where (the world's climate may not be known at first). */
		boolean known();

		/** Sees to it that it can tell (a world's climate is asked for), waiting a little while; whether it can. */
		default boolean learn() {
			return this.known();
		}

		/** Works out beforehand, on all cores, what it needs to know about the land of an area. */
		default void prepare(int x0, int z0, int x1, int z1) {
		}

		/** How much higher (below 0: lower) erosion and the filters leave the land at large here: rivers are planned on that land. */
		default float sunk(float x, float z) {
			return 0.0F;
		}
	}

	/** The land and its climate with no river in it: for what the planning of rivers itself rests on. */
	public void applyDry(Cell cell, float x, float z) {
		this.applyTerrain(cell, x, z);
		cell.terrainErosion = cell.erosion;
		this.applyClimate(cell, x, z, true);
	}
	
	public void applyRivers(Cell cell, float x, float z, Rivermap rivermap) {
        if (this.terrain instanceof TestPlots) {
            x = TestPlots.land(x);
            z = TestPlots.land(z);
        }
		cell.terrainErosion = cell.erosion;
        cell.uncarved = cell.height;
        cell.uncarvedErosion = cell.erosion;
        rivermap.apply(cell, x, z);
        VolcanoPopulator.modifyVolcanoType(cell, this.levels);
	}
	
	public void applyClimate(Cell cell, float x, float z, boolean applyClimate) {
        boolean plots = this.terrain instanceof TestPlots;
        if (plots) {
            x = TestPlots.land(x);
            z = TestPlots.land(z);
        }
        Terrain plotTerrain = cell.terrain;
        this.climate.apply(cell, x, z, applyClimate);
        if (plots) {
            // the climate step would turn land near the real coast into coast; a plot keeps the land it was given
            cell.terrain = plotTerrain;
            TestPlots.climate(cell, x);
        }
        if (applyClimate) {
            this.applyRiparianErosion(cell);
        }
        CellSampler.classifySubmergedInland(cell, this.levels, this.controlPoints);
        cell.terrainErosion = cell.erosion;
        if (this.extras.landFixes && !plots && cell.height <= this.levels.water && cell.terrain != null
                && !cell.terrain.isRiver() && !cell.terrain.isLake() && !cell.terrain.isWetland() && !this.openSea(x, z)) {
            // a hollow that reaches below the sea's level but is cut off from the sea: a lake or lagoon, not a piece of ocean
            cell.terrain = TerrainType.LAKE;
            cell.riverWaterLevel = Math.max(cell.riverWaterLevel, this.levels.water);
        }
        float waterLevel = cell.riverWaterLevel > 0.0F ? cell.riverWaterLevel : this.levels.water;
        boolean isHydrology = cell.terrain.isRiver() || cell.terrain.isLake() || cell.terrain.isWetland();
        boolean isWater = cell.erosionMask || cell.height <= this.levels.ground
                || (isHydrology && cell.height <= waterLevel);
        if (isWater) {
            cell.sediment = -0.5F;
            cell.weirdness = 0.0F;
            // In vanilla OverworldBiomeBuilder, Mid/Far-Inland valleys (W in [-0.05, 0.05]) only map to
            // river/frozen_river when erosion >= -0.375 (E2..E6); E0/E1 valleys resolve to inland biomes.
            if (isHydrology && cell.erosion < -0.37F) {
                cell.erosion = -0.37F;
            }
        } else {
            cell.weirdness = ReferenceWeirdness.fromSediment(cell.sediment, cell.macroBiomeId);
        }
        cell.continentalness = CellSampler.computeContinentalness(cell, this.levels, this.controlPoints);
	}

    private static final float MAX_RIPARIAN_EROSION_BOOST = 0.20F;

    private void applyRiparianErosion(Cell cell) {
        if (!Float.isFinite(cell.riverMask) || cell.riverMask >= 1.0F || cell.height < this.levels.water) {
            return;
        }

        // River valley influence: 0.0 at outer valley boundary, smoothly rising to 1.0 at river channel center
        float valleyAlpha = 1.0F - cell.riverMask;
        if (valleyAlpha <= 0.0F) {
            return;
        }

        // Smooth quadratic falloff: strongest along immediate riverbanks and floodplain,
        // softly and continuously tapering off across the valley
        float weight = valleyAlpha * valleyAlpha;

        // Smooth fade at the sea level waterline to avoid any abrupt coast step
        if (cell.height < this.levels.water + 2.0F * this.levels.unit) {
            float waterFade = Math.max(0.0F, (cell.height - this.levels.water) / (2.0F * this.levels.unit));
            weight *= waterFade;
        }

        // Purely additive gentle bias: never overwrites or blats existing macro noise variation
        float boost = weight * MAX_RIPARIAN_EROSION_BOOST;
        cell.erosion = NoiseUtil.clamp(cell.erosion - boost, -1.0F, 1.0F);
    }

	public void applyBiomeRegion(Cell cell, float x, float z) {
        if (this.terrain instanceof TestPlots) {
            x = TestPlots.land(x);
            z = TestPlots.land(z);
        }
		if (!this.climate.applyInitialRegion(cell, x, z)) {
			return;
		}
		this.applyTerrain(cell, x, z);
		this.applyRivers(cell, x, z, this.continent.getRivermap(cell));
		if (cell.height > this.levels.water) {
			this.climate.applyEdgeRegion(cell, x, z);
		}
	}
	
	public static Heightmap make(GeneratorContext ctx) {
    	HolderGetter<Noise> noiseLookup = ctx.noiseLookup;
    	
        Preset preset = ctx.preset;
        WorldSettings world = ctx.preset.world();
        WorldSettings.ControlPoints controlPoints = world.controlPoints;

        TerrainSettings terrainSettings = preset.terrain();
        TerrainSettings.General general = terrainSettings.general;
        float globalVerticalScale = general.globalVerticalScale;
        
        Seed regionWarp = ctx.seed.offset(8934);
        int regionWarpScale = 400;
        int regionWarpStrength = 200;
        
        RegionConfig regionConfig = new RegionConfig(
            Seed.toInt(ctx.seed.root() + 789124L),
            general.terrainRegionSize,
            Noises.simplex(regionWarp.next(), regionWarpScale, 1),
            Noises.simplex(regionWarp.next(), regionWarpScale, 1),
            regionWarpStrength
        );
        Levels levels = ctx.levels;
        float terrainFrequency = 1.0F / terrainSettings.general.globalHorizontalScale;
        CellPopulator region = general.zones == null ? new RegionModule(regionConfig)
            : new ZoneMap(Seed.toInt(ctx.seed.root() + 789125L), general.zones);

        Seed mountainSeed = ctx.seed.offset(general.terrainSeedOffset);
        int mountainShapeScale = general.legacyMountainScaling
            ? 1000
            : Math.max(1, Math.round(1000 * Math.max(0.1F, terrainSettings.mountains.horizontalScale) * 2.25F));
        Noise mountainShape = Noises.worleyEdge(mountainSeed.next(), mountainShapeScale, EdgeFunction.DISTANCE_2_ADD, DistanceFunction.EUCLIDEAN);
        mountainShape = Noises.warpPerlin(mountainShape, mountainSeed.next(), 333, 2, 250.0F);
        mountainShape = Noises.curve(mountainShape, Interpolation.CURVE3);
        mountainShape = Noises.clamp(mountainShape, 0.0F, 0.9F);
        mountainShape = Noises.map(mountainShape, 0.0F, 1.0F);

        Noise ground = PresetNoiseData.getNoise(noiseLookup, PresetTerrainTypeNoise.GROUND);
        
        FilterSettings.Extras extras = preset.filters().extras;
        CellPopulator terrainRegions = new RegionSelector(TerrainProvider.generateTerrain(ctx.seed, terrainSettings, regionConfig, levels, noiseLookup, extras.landFixes));
        CellPopulator terrainRegionBorders = Populators.makeBorder(ctx.seed, ground, terrainSettings.plains, terrainSettings.steppe, globalVerticalScale);
        CellPopulator terrainBlend = new RegionLerper(terrainRegionBorders, terrainRegions);
        CellPopulator mountains;
        if (general.mountainVariety > 0.0F) {
        	float variety = general.mountainVariety;
        	TerrainSettings.Terrain mtnSettings = terrainSettings.mountains;
        	boolean legacy = general.legacyMountainScaling;
        	float chainHScale = legacy ? 1.0F : mtnSettings.horizontalScale * 2.25F;
        	float chainVScale = legacy ? globalVerticalScale : globalVerticalScale * mtnSettings.verticalScale;

        	TerrainPopulator chainCenter = Populators.makeMountainChain(mountainSeed, ground, mtnSettings, chainHScale, chainVScale, general.fancyMountains, legacy);

        	Seed chainVarietySeed = mountainSeed.offset(719);

        	TerrainSettings.Terrain lowSettings = new TerrainSettings.Terrain(
        		mtnSettings.weight,
        		mtnSettings.baseScale * (1.0F - 0.15F * variety),
        		mtnSettings.verticalScale * (1.0F - 0.20F * variety),
        		mtnSettings.horizontalScale * (1.0F + 0.35F * variety)
        	);
        	float lowChainHScale = legacy ? 1.0F : lowSettings.horizontalScale * 2.25F;
        	float lowChainVScale = legacy ? globalVerticalScale : globalVerticalScale * lowSettings.verticalScale;
        	float lowErosion = 0.65F + 0.20F * variety;
        	TerrainPopulator chainLow = Populators.makeMountainChain(chainVarietySeed, ground, lowSettings, lowChainHScale, lowChainVScale, general.fancyMountains, legacy, lowErosion);

        	TerrainSettings.Terrain highSettings = new TerrainSettings.Terrain(
        		mtnSettings.weight,
        		mtnSettings.baseScale * (1.0F + 0.15F * variety),
        		mtnSettings.verticalScale * (1.0F + 0.20F * variety),
        		mtnSettings.horizontalScale * (1.0F - 0.35F * variety)
        	);
        	float highChainHScale = legacy ? 1.0F : highSettings.horizontalScale * 2.25F;
        	float highChainVScale = legacy ? globalVerticalScale : globalVerticalScale * highSettings.verticalScale;
        	float highErosion = 0.65F - 0.25F * variety;
        	TerrainPopulator chainHigh = Populators.makeMountainChain(chainVarietySeed, ground, highSettings, highChainHScale, highChainVScale, general.fancyMountains, legacy, highErosion);

        	mountains = new VariedMountainPopulator(new TerrainPopulator[]{chainLow, chainCenter, chainHigh}, chainCenter, mtnSettings.weight);
        } else {
        	mountains = Populators.makeMountainChain(mountainSeed, ground, terrainSettings.mountains, terrainSettings.general.legacyMountainScaling ? 1.0F : terrainSettings.mountains.horizontalScale * 2.25F, terrainSettings.general.legacyMountainScaling ? globalVerticalScale : globalVerticalScale * terrainSettings.mountains.verticalScale, general.fancyMountains, general.legacyMountainScaling);
        }
        Continent continent = world.continent.continentType.create(ctx.seed, ctx);
        Climate climate;
		try {
			climate = Climate.make(continent, ctx);
		} catch (RuntimeException | Error failure) {
			continent.close();
			throw failure;
		}
        CellPopulator land = general.zones == null ? new Blender(mountainShape, terrainBlend, mountains, 0.3F, 0.8F, 0.575F)
            : new ZoneLand(terrainRegions, terrainRegionBorders, general.zones.wallHeight() * levels.unit, general.globalHorizontalScale);
        
        // Keep existing terrain/noise seed draws unchanged.
        ClimateParameterSampler oceanClimate = ClimateParameterSampler.make(
            ctx.seed.offset(89031), preset.climate().biomeShape.biomeSize, general.globalHorizontalScale
        );
        CellPopulator deepOcean = Populators.makeDeepOcean(ctx.seed.next(), ctx.levels, world.properties.oceanDepth, oceanClimate);
        CellPopulator shallowOcean = Populators.makeShallowOcean(ctx.levels, world.properties.oceanDepth, oceanClimate);
        CellPopulator coast = Populators.makeCoast(ctx.levels, oceanClimate);

        CellPopulator oceans = new ContinentLerper3(deepOcean, shallowOcean, coast, controlPoints.deepOcean, controlPoints.shallowOcean, controlPoints.coast);

        CellPopulator terrain = new ContinentLerper2(oceans, (cell, x, z) -> {
            land.apply(cell, x, z);
            // the owner's uplift height for the Uplift continents; the others keep the banded water table (0 but where glacier lakes set one)
            cell.upliftVerticalScale = world.continent.continentType == ContinentType.UPLIFT ? world.continent.upliftVerticalScale : 0.0F;
            cell.globalContinentScale = world.continent.continentScale;
            cell.height += ContinentalHydrology.waterTableHeight(cell, levels);
        }, controlPoints.shallowOcean, controlPoints.inland);
        
        // Wrap with archipelago layer if enabled
        if (ctx.preset.island().spawnIslands) {
            terrain = new IslandBlender(terrain, new ArchipelagoPopulator(ctx.preset.island(), ctx.levels, controlPoints, ctx.seed, world.properties.oceanDepth).beachesByTheShore(extras.landFixes), ctx.levels);
        }

        if (preset.filters().testPlots) {
            terrain = new TestPlots(mountains, terrainBlend, terrainFrequency);
        }

        TerrainCeiling terrainCeiling = TerrainCeiling.isEnabled(preset)
            ? TerrainCeiling.make(world.properties)
            : null;
        Heightmap heightmap = new Heightmap(terrain, region, continent, climate, levels, controlPoints, terrainFrequency, terrainCeiling, new OpenSea[1], new Shape[1], extras);
        continent.bindHeightmap(heightmap, preset.rivers(), ctx.seed.root());
        return heightmap;
	}

	@Override
	public void close() {
		this.continent.close();
	}
}
