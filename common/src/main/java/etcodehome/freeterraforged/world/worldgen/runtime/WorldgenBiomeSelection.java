package etcodehome.freeterraforged.world.worldgen.runtime;

import java.util.function.Predicate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.registries.FTFRegistries;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.concurrent.Resource;
import etcodehome.freeterraforged.world.worldgen.biome.BiomeColumnCache;
import etcodehome.freeterraforged.world.worldgen.biome.FTFClimateSampler;
import etcodehome.freeterraforged.world.worldgen.biome.ClimateQuerySemantics;
import etcodehome.freeterraforged.world.worldgen.biome.BiomeDither;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.biome.ThemeBiome;
import etcodehome.freeterraforged.world.worldgen.biome.SaltLakeGuard;
import etcodehome.freeterraforged.world.worldgen.biome.Treeline;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.FilteredChunkCache;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.StackTiles;
import org.jetbrains.annotations.Nullable;

public final class WorldgenBiomeSelection {
	private static final Set<WorldgenFacet> QUERY_FACETS = Set.of(
		WorldgenFacet.PROVIDER_SELECTION,
		WorldgenFacet.SELECTION_DECORATION,
		WorldgenFacet.SPATIAL_OWNERSHIP,
		WorldgenFacet.SAMPLER_DECORATION,
		WorldgenFacet.BIOME_REPLACEMENT
	);

	private WorldgenBiomeSelection() {
	}

	public static Set<Holder<Biome>> possibleBiomes(WorldgenPlan plan) {
		LinkedHashSet<Holder<Biome>> possible = new LinkedHashSet<>();
		plan.providerSelection().providers().forEach(domain -> domain.candidates().values()
			.forEach(entry -> possible.add(entry.getSecond())));
		plan.providerSelection().fallback().ifPresent(table -> table.values()
			.forEach(entry -> possible.add(entry.getSecond())));
		plan.biomeComposition().entries().forEach(entry -> possible.add(entry.getSecond()));
		plan.providerSelection().directInput().ifPresent(input -> possible.addAll(input.possibleOutputs()));
		possible.addAll(plan.selectionDecoration().possibleOutputs());
		Set<Holder<Biome>> transformed = plan.biomeReplacement().plan().transformPossible(possible);
		if (plan.owner().selectedStem().generator() instanceof TerraForgedChunkGenerator terraForged) {
			Set<Holder<Biome>> external = terraForged.externalPossibleBiomes();
			if (!external.isEmpty()) {
				LinkedHashSet<Holder<Biome>> merged = new LinkedHashSet<>(transformed);
				merged.addAll(external);
				transformed = merged;
			}
		}
		transformed = withLandBiomes(plan, transformed);
		if (transformed.isEmpty()) {
			throw new IllegalStateException(
				"FTF candidate-provider plan exposes no possible biomes; biome_composition="
					+ describe(plan.biomeComposition().descriptor()) + ", provider_selection="
					+ describe(plan.providerSelection().descriptor()) + ", selection_decoration="
					+ describe(plan.selectionDecoration().descriptor())
			);
		}
		return Collections.unmodifiableSet(transformed);
	}


	/**
	 * The biomes of land add-ons and themes are placed by the land, not by any climate, so no candidate table need hold them:
	 * they are added to the possible biomes from the biome registry (when the add-on that defines them is there), for
	 * their features, carvers and spawns to be part of the plan.
	 */
	private static Set<Holder<Biome>> withLandBiomes(WorldgenPlan plan, Set<Holder<Biome>> possible) {
		if (plan.providerSelection().directInput().isPresent()) {
			return possible;
		}
		LinkedHashSet<Holder<Biome>> merged = null;
		List<String> ids = new ArrayList<>(preset(plan, preset -> preset.filters().enabled) ? LandAddons.biomes() : List.of());
		if (fantasy(plan)) {
			ids.addAll(List.of(ThemeBiome.IDS));
		}
		for (String id : ids) {
			if (findBiome(possible, id) != null) {
				continue;
			}
			Holder<Biome> holder = registryBiome(plan, id);
			if (holder != null) {
				if (merged == null) {
					merged = new LinkedHashSet<>(possible);
				}
				merged.add(holder);
			}
		}
		return merged == null ? possible : merged;
	}

	@Nullable
	private static Holder<Biome> findBiome(Set<Holder<Biome>> biomes, String id) {
		for (Holder<Biome> holder : biomes) {
			if (holder.unwrapKey().map(key -> key.location().toString().equals(id)).orElse(false)) {
				return holder;
			}
		}
		return null;
	}

	/** Each land add-on's biomes, in LandAddons' order; null where the world has not got one. */
	@SuppressWarnings("unchecked")
	private static Holder<Biome>[][] addonBiomes(Set<Holder<Biome>> possible) {
		return LandAddons.all().stream()
			.map(addon -> addon.biomes().stream().map(id -> findBiome(possible, id)).toArray(Holder[]::new))
			.toArray(Holder[][]::new);
	}

	/** Whether the world's preset has zones with a theme (Themes). */
	private static boolean fantasy(WorldgenPlan plan) {
		return preset(plan, preset -> preset.terrain().general.zones != null && preset.terrain().general.zones.fantasy());
	}

	private static boolean preset(WorldgenPlan plan, Predicate<Preset> asked) {
		try {
			return plan.owner().registries().registry(FTFRegistries.PRESET)
				.map(presets -> presets.get(Preset.KEY))
				.map(preset -> asked.test(preset.acting()))
				.orElse(false);
		} catch (RuntimeException unavailable) {
			return false;
		}
	}

	@SuppressWarnings("unchecked")
	@Nullable
	private static Holder<Biome>[] themeBiomes(WorldgenPlan plan, Set<Holder<Biome>> possible) {
		if (!fantasy(plan)) {
			return null;
		}
		Holder<Biome>[] table = new Holder[ThemeBiome.IDS.length];
		for (int i = 0; i < table.length; i++) {
			table[i] = findBiome(possible, ThemeBiome.IDS[i]);
		}
		return table;
	}

	@Nullable
	private static Holder<Biome> registryBiome(WorldgenPlan plan, String id) {
		try {
			ResourceLocation location = ResourceLocation.tryParse(id);
			if (location == null) {
				return null;
			}
			return plan.owner().registries().registryOrThrow(Registries.BIOME)
				.getHolder(ResourceKey.create(
					Registries.BIOME, location
				))
				.<Holder<Biome>>map(holder -> holder)
				.orElse(null);
		} catch (RuntimeException unavailable) {
			return null;
		}
	}

	private static String describe(PlanDescriptor descriptor) {
		return descriptor.state() + "/" + descriptor.mechanism()
			+ descriptor.firstCause().map(cause -> "[" + cause.code() + ": " + cause.message() + "]")
				.orElse("");
	}

	public static void requireExecutablePlan(WorldgenPlan plan) {
		requireAvailable(plan.providerSelection().descriptor());
		requireAvailable(plan.selectionDecoration().descriptor());
		requireAvailable(plan.spatialOwnership().descriptor());
		requireAvailable(plan.samplerDecoration().descriptor());
		requireAvailable(plan.biomeReplacement().descriptor());
		if (plan.providerSelection().directInput().isPresent()) {
			if (!plan.providerSelection().providers().isEmpty()
				|| !plan.selectionDecoration().stages().isEmpty()
				|| plan.spatialOwnership().resolver().isPresent()) {
				throw new IllegalStateException(
					"A direct custom source root cannot share provider, spatial, or decorator execution"
				);
			}
			return;
		}
		if (plan.providerSelection().providers().isEmpty()) {
			throw new IllegalStateException("FTF biome selection has no candidate-provider domains");
		}
	}

	private static void requireAvailable(PlanDescriptor descriptor) {
		if (descriptor.state() != CapabilityState.UNAVAILABLE) {
			return;
		}
		CapabilityFailure cause = descriptor.firstCause().orElseThrow();
		throw new IllegalStateException(
			"FTF biome selection facet " + descriptor.facet() + " is unavailable ["
				+ cause.code() + "]: " + cause.message()
		);
	}

	public static Holder<Biome> resolve(
		WorldgenPlan plan,
		int quartX,
		int quartY,
		int quartZ,
		Climate.Sampler sampler
	) {
		return prepare(plan).resolve(quartX, quartY, quartZ, sampler);
	}

	public static Holder<Biome> resolveInCell(
		WorldgenPlan plan,
		int quartX,
		int quartY,
		int quartZ,
		Climate.Sampler sampler,
		long biomeCellX,
		long biomeCellZ
	) {
		return prepare(plan).resolveInCell(
			quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ
		);
	}

	public static Executable prepare(WorldgenPlan plan) {
		requireExecutablePlan(plan);
		return new Executable(plan, possibleBiomes(plan));
	}

	static Executable prepare(WorldgenPlan plan, Set<Holder<Biome>> possibleBiomes) {
		requireExecutablePlan(plan);
		return new Executable(plan, possibleBiomes, null, null);
	}

	static Executable prepare(
		WorldgenPlan plan,
		Set<Holder<Biome>> possibleBiomes,
		@Nullable ClimateQuerySemantics fallbackSemantics,
		@Nullable WorldgenRuntimeBinding ownerBinding
	) {
		requireExecutablePlan(plan);
		return new Executable(plan, possibleBiomes, fallbackSemantics, ownerBinding);
	}

	public static final class Executable {
		private final WorldgenPlan plan;
		private final BiomeSourcePlanInput directInput;
		private final WorldgenPlans.ProviderSelection providers;
		private final WorldgenPlans.SelectionDecoration decoration;
		private final WorldgenPlans.SpatialResolver spatialResolver;
		private final WorldgenPlans.SamplerDecoration samplerDecoration;
		private final BiomeReplacementPlan replacement;
		private final WorldgenExecution execution;
		private final boolean isolatedParallelRead;
		private final Set<Holder<Biome>> possibleBiomes;

		@Nullable
		private final ClimateQuerySemantics fallbackSemantics;
		@Nullable
		private final WorldgenRuntimeBinding ownerBinding;
		/** Whether "finish" runs (never over a direct custom source), and the biomes land places itself if the world has them. */
		private final boolean domainHooks;
		/** Whether biome borders are ragged, and salt lakes and the tree line kept to their places (FilterSettings.Extras). */
		private final boolean touches;
		@Nullable
		private final Holder<Biome>[][] addonBiomes;
		@Nullable
		private final Holder<Biome>[] themeBiomes;
		private final Holder<Biome> alpineCold, alpineMild;

		private Executable(WorldgenPlan plan, Set<Holder<Biome>> possibleBiomes) {
			this(plan, possibleBiomes, null, null);
		}

		private Executable(
			WorldgenPlan plan,
			Set<Holder<Biome>> possibleBiomes,
			@Nullable ClimateQuerySemantics fallbackSemantics,
			@Nullable WorldgenRuntimeBinding ownerBinding
		) {
			this.fallbackSemantics = fallbackSemantics;
			this.ownerBinding = ownerBinding;
			this.plan = plan;
			this.directInput = plan.providerSelection().directInput().orElse(null);
			this.providers = plan.providerSelection();
			this.decoration = plan.selectionDecoration();
			this.spatialResolver = plan.spatialOwnership().resolver().orElse(null);
			this.samplerDecoration = plan.samplerDecoration();
			this.replacement = plan.biomeReplacement().plan();
			this.execution = plan.execution();
			this.isolatedParallelRead = this.execution.supportsIsolatedParallelRead(QUERY_FACETS);
			this.possibleBiomes = Set.copyOf(possibleBiomes);
			this.domainHooks = this.directInput == null;
			this.touches = this.domainHooks && preset(plan, preset -> preset.filters().extras.biomes);
			this.addonBiomes = this.domainHooks ? addonBiomes(this.possibleBiomes) : null;
			this.themeBiomes = this.domainHooks ? themeBiomes(plan, this.possibleBiomes) : null;
			this.alpineCold = this.domainHooks ? findBiome(this.possibleBiomes, "still_life:boreal_alpine_tundra") : null;
			this.alpineMild = this.domainHooks ? findBiome(this.possibleBiomes, "still_life:alpine_tundra") : null;
		}

		public WorldgenPlan plan() {
			return this.plan;
		}

		public boolean supportsIsolatedParallelRead() {
			return this.isolatedParallelRead;
		}

		public Set<Holder<Biome>> possibleBiomes() {
			return this.possibleBiomes;
		}

		public Holder<Biome> resolve(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler
		) {
			return this.resolve(quartX, quartY, quartZ, sampler, false);
		}

		/**
		 * generating: the biome is for a chunk being made (or a single spot of the world), so a salt lake is judged
		 * by the finished terrain; a search (locate, preview, spawn) passes false and is judged by the raw land.
		 */
		public Holder<Biome> resolve(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			boolean generating
		) {
			if (this.isolatedParallelRead) {
				return this.resolveOwned(quartX, quartY, quartZ, sampler, generating);
			}
			return this.execution.execute(
				QUERY_FACETS, () -> this.resolveOwned(quartX, quartY, quartZ, sampler, generating)
			);
		}

		private Holder<Biome> resolveOwned(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			boolean generating
		) {
			boolean was = FilteredChunkCache.quick(this.quickLook(sampler, quartX, quartZ));
			try {
				return this.resolveOwned0(quartX, quartY, quartZ, sampler, generating);
			} finally {
				FilteredChunkCache.quick(was);
			}
		}

		private Holder<Biome> resolveOwned0(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			boolean generating
		) {
			if (this.directInput != null) {
				return this.replacement.apply(
					this.directInput.resolve(quartX, quartY, quartZ, sampler), null
				);
			}
			FTFClimateSampler rtfSampler = requireOwnedSampler(sampler);
			ClimateQuerySemantics querySemantics = rtfSampler.climateQuerySemantics();
			GeneratorContext generatorContext = querySemantics.surfaceContext();
			if (generatorContext == null) {
				generatorContext = this.adoptFallbackSemantics(rtfSampler, "FTF biome selection sampler has no generator context");
			}

			WorldgenPlans.SpatialResult spatial = this.spatialAt(rtfSampler, generatorContext, quartX, quartZ);
			Climate.TargetPoint target = this.samplerDecoration.sample(sampler, quartX, quartY, quartZ);
			return this.finish(
				this.select(spatial, target, quartX, quartY, quartZ, sampler, generatorContext),
				spatial, target, quartX, quartY, quartZ, sampler, rtfSampler, generatorContext, generating
			);
		}

		/** Whether this place is only asked about, not made: see FilteredChunkCache.quick. */
		private boolean quickLook(Climate.Sampler sampler, int quartX, int quartZ) {
			if ((Object)sampler instanceof FTFClimateSampler own) {
				ClimateQuerySemantics semantics = own.climateQuerySemantics();
				GeneratorContext context = semantics == null ? null : semantics.surfaceContext();
				if (context != null && context.filters != null && context.filters.stackTiles() != null) {
					return !context.filters.stackTiles().isMaking(quartX, quartZ);
				}
			}
			return false;
		}

		/** The biome cell that owns a quart: from the sampler's cache, else worked out and kept there. */
		private WorldgenPlans.SpatialResult spatialAt(
			FTFClimateSampler rtfSampler,
			GeneratorContext generatorContext,
			int quartX,
			int quartZ
		) {
			WorldgenPlans.SpatialResult spatial = rtfSampler.getBiomeCellCache()
				.find(this.plan, quartX, quartZ);
			if (spatial == null) {
				BiomeColumnCache colCache =
					BiomeColumnCache.get();
				if (colCache.matches(generatorContext.cacheGenerationId(), quartX, quartZ)) {
					spatial = this.requireSpatialResolver().resolve(
						colCache.regionX, colCache.regionZ
					);
				} else try (Resource<Cell> resource = Cell.getResource()) {
					Cell cell = resource.get().reset();
					generatorContext.lookup.applyBiomeRegion(
						cell, QuartPos.toBlock(quartX), QuartPos.toBlock(quartZ)
					);
					spatial = this.requireSpatialResolver().resolve(
						cell.biomeRegionX, cell.biomeRegionZ
					);
				}
				rtfSampler.getBiomeCellCache().store(this.plan, quartX, quartZ, spatial);
			}
			return spatial;
		}

		/**
		 * Our last word on a biome FreeTerraForged's plan has picked (after its sampler decoration, provider
		 * selection, selection decoration and replacement, so after anything hooked into those): ragged biome edges
		 * (BiomeDither: the lookup moved a little, never into or out of water), salt lakes only on flat ground
		 * (SaltLakeGuard: else picked again with the erosion moved), and the biomes of land add-ons and themes.
		 */
		private Holder<Biome> finish(
			Holder<Biome> biome,
			WorldgenPlans.SpatialResult spatial,
			Climate.TargetPoint target,
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			FTFClimateSampler rtfSampler,
			GeneratorContext generatorContext,
			boolean generating
		) {
			if (!this.domainHooks) {
				return biome;
			}
			long t0 = System.nanoTime();
			int useX = quartX;
			int useZ = quartZ;
			// ragged edges cost a second biome choice per lookup; Streams Reflowing asks millions while it plans its
			// streams (the game waits for that land), and an edge moved by a few blocks changes nothing it plans by:
			// on its threads they are left out
			if (this.touches && !BiomeDither.water(biome)
				&& !StackTiles.plannerThread()) {
				int dx = BiomeDither.offset(quartX, quartZ, 0);
				int dz = BiomeDither.offset(quartX, quartZ, 1);
				if (dx != 0 || dz != 0) {
					WorldgenPlans.SpatialResult movedSpatial = this.spatialAt(
						rtfSampler, generatorContext, quartX + dx, quartZ + dz
					);
					Climate.TargetPoint movedTarget = this.samplerDecoration.sample(
						sampler, quartX + dx, quartY, quartZ + dz
					);
					Holder<Biome> moved = this.select(
						movedSpatial, movedTarget, quartX + dx, quartY, quartZ + dz, sampler, generatorContext
					);
					if (moved != biome && !BiomeDither.water(moved)) {
						biome = moved;
						spatial = movedSpatial;
						target = movedTarget;
						useX = quartX + dx;
						useZ = quartZ + dz;
					}
				}
			}
			long t1 = System.nanoTime();
			if (this.touches && SaltLakeGuard.salt(biome)
				&& !SaltLakeGuard.flat(generatorContext, useX, useZ, generating)) {
				for (long erosion : SaltLakeGuard.EROSION_OFFSETS) {
					Holder<Biome> other = this.select(
						spatial,
						new Climate.TargetPoint(
							target.temperature(), target.humidity(), target.continentalness(),
							target.erosion() + erosion, target.depth(), target.weirdness()
						),
						useX, quartY, useZ, sampler, generatorContext
					);
					if (!SaltLakeGuard.salt(other)) {
						biome = other;
						break;
					}
				}
			}
			long t2 = System.nanoTime();
			Holder<Biome> result = biome;
			if (this.addonBiomes.length > 0 && generatorContext != null && generatorContext.filters != null && generatorContext.filters.stackTiles() != null) {
				List<LandAddon.World> addons = generatorContext.filters.stackTiles().stack().addons();
				for (int i = 0; i < Math.min(addons.size(), this.addonBiomes.length); i++) {
					result = addons.get(i).biome(generatorContext, this.addonBiomes[i], useX, useZ, result);
				}
			}
			if (this.themeBiomes != null) {
				result = ThemeBiome.limit(generatorContext, this.themeBiomes, useX, useZ, result);
			}
			if (this.touches) {
				result = Treeline.limit(generatorContext, this.alpineCold, this.alpineMild, useX, quartY, useZ, result);
			}
			HookTiming.add(t1 - t0, t2 - t1, System.nanoTime() - t2);
			return result;
		}

		public Holder<Biome> resolveInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			long biomeCellX,
			long biomeCellZ
		) {
			return this.resolveInCell(quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ, false);
		}

		/** generating: see resolve. */
		public Holder<Biome> resolveInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			long biomeCellX,
			long biomeCellZ,
			boolean generating
		) {
			// (round resolveOwnedInCell, not in it: Worldgen Accelerator hooks into that method)
			boolean was = FilteredChunkCache.quick(this.quickLook(sampler, quartX, quartZ));
			try {
				if (this.isolatedParallelRead) {
					return this.resolveOwnedInCell(
						quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ, generating
					);
				}
				return this.execution.execute(
					QUERY_FACETS,
					() -> this.resolveOwnedInCell(
						quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ, generating
					)
				);
			} finally {
				FilteredChunkCache.quick(was);
			}
		}

		private Holder<Biome> resolveOwnedInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			long biomeCellX,
			long biomeCellZ,
			boolean generating
		) {
			if (this.directInput != null) {
				return this.replacement.apply(
					this.directInput.resolve(quartX, quartY, quartZ, sampler), null
				);
			}
			FTFClimateSampler rtfSampler = requireOwnedSampler(sampler);
			ClimateQuerySemantics querySemantics = rtfSampler.climateQuerySemantics();
			GeneratorContext generatorContext = querySemantics.surfaceContext();
			if (generatorContext == null) {
				generatorContext = this.adoptFallbackSemantics(rtfSampler, "FTF biome selection requires its owned sampler context");
			}
			WorldgenPlans.SpatialResult spatial = this.requireSpatialResolver()
				.resolve(biomeCellX, biomeCellZ);
			Climate.TargetPoint target = this.samplerDecoration.sample(sampler, quartX, quartY, quartZ);
			return this.finish(
				this.select(spatial, target, quartX, quartY, quartZ, sampler, generatorContext),
				spatial, target, quartX, quartY, quartZ, sampler, rtfSampler, generatorContext, generating
			);
		}

		/**
		 * Resolves an FTF candidate from a target already produced by this plan's sampler-decoration stage.
		 * Locate uses this to classify a cave stage and select its biome without sampling every coordinate twice.
		 */
		public Holder<Biome> resolveSampledInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			Climate.TargetPoint target,
			long biomeCellX,
			long biomeCellZ
		) {
			if (this.directInput != null) {
				throw new IllegalStateException(
					"A direct custom biome source cannot resolve from a pre-sampled FTF target"
				);
			}
			if (this.isolatedParallelRead) {
				return this.resolveSampledOwnedInCell(
					quartX, quartY, quartZ, sampler, target, biomeCellX, biomeCellZ
				);
			}
			return this.execution.execute(
				QUERY_FACETS,
				() -> this.resolveSampledOwnedInCell(
					quartX, quartY, quartZ, sampler, target, biomeCellX, biomeCellZ
				)
			);
		}

		private Holder<Biome> resolveSampledOwnedInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			Climate.TargetPoint target,
			long biomeCellX,
			long biomeCellZ
		) {
			boolean was = FilteredChunkCache.quick(this.quickLook(sampler, quartX, quartZ));
			try {
				return this.resolveSampledOwnedInCell0(quartX, quartY, quartZ, sampler, target, biomeCellX, biomeCellZ);
			} finally {
				FilteredChunkCache.quick(was);
			}
		}

		private Holder<Biome> resolveSampledOwnedInCell0(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			Climate.TargetPoint target,
			long biomeCellX,
			long biomeCellZ
		) {
			FTFClimateSampler rtfSampler = requireOwnedSampler(sampler);
			GeneratorContext generatorContext = rtfSampler.climateQuerySemantics().surfaceContext();
			if (generatorContext == null) {
				throw new IllegalStateException("FTF biome selection requires its owned sampler context");
			}
			WorldgenPlans.SpatialResult spatial = this.requireSpatialResolver()
				.resolve(biomeCellX, biomeCellZ);
			Objects.requireNonNull(target, "sampled climate target");
			return this.finish(
				this.select(spatial, target, quartX, quartY, quartZ, sampler, generatorContext),
				spatial, target, quartX, quartY, quartZ, sampler, rtfSampler, generatorContext, false
			);
		}

		public BiomeReplacementPlan.PreviewSelection resolveDetailedInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			long biomeCellX,
			long biomeCellZ
		) {
			if (this.isolatedParallelRead) {
				return this.resolveDetailedOwnedInCell(
					quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ
				);
			}
			return this.execution.execute(
				QUERY_FACETS,
				() -> this.resolveDetailedOwnedInCell(
					quartX, quartY, quartZ, sampler, biomeCellX, biomeCellZ
				)
			);
		}

		private BiomeReplacementPlan.PreviewSelection resolveDetailedOwnedInCell(
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			long biomeCellX,
			long biomeCellZ
		) {
			if (this.directInput != null) {
				return this.replacement.describe(
					this.directInput.resolve(quartX, quartY, quartZ, sampler), null
				);
			}
			FTFClimateSampler rtfSampler = requireOwnedSampler(sampler);
			GeneratorContext generatorContext = rtfSampler.climateQuerySemantics().surfaceContext();
			if (generatorContext == null) {
				generatorContext = this.adoptFallbackSemantics(rtfSampler, "FTF biome selection requires its owned sampler context");
			}
			WorldgenPlans.SpatialResult spatial = this.requireSpatialResolver()
				.resolve(biomeCellX, biomeCellZ);
			Climate.TargetPoint target = this.samplerDecoration.sample(
				sampler, quartX, quartY, quartZ
			);
			WorldgenPlans.ProviderResult selection = this.providerSelection(spatial, target);
			Holder<Biome> decorated = this.decoration.apply(
				selection, spatial, selection.target(), quartX, quartY, quartZ, sampler, generatorContext
			);
			return this.replacement.describe(decorated, selection.baseBiome());
		}

		private Holder<Biome> select(
			WorldgenPlans.SpatialResult spatial,
			Climate.TargetPoint target,
			int quartX,
			int quartY,
			int quartZ,
			Climate.Sampler sampler,
			GeneratorContext generatorContext
		) {
			WorldgenPlans.ProviderResult selection = this.providerSelection(spatial, target);
			Holder<Biome> decorated = this.decoration.apply(
				selection, spatial, selection.target(), quartX, quartY, quartZ, sampler, generatorContext
			);
			return this.replacement.apply(decorated, selection.baseBiome());
		}

		private WorldgenPlans.ProviderResult providerSelection(
			WorldgenPlans.SpatialResult spatial,
			Climate.TargetPoint target
		) {
			ResourceLocation spatialDomain = spatial.domain();
			WorldgenPlans.ProviderResult selection;
			try {
				selection = this.providers.resolveRequired(spatialDomain, target);
			} catch (IllegalArgumentException failure) {
				throw new IllegalStateException(
					"Spatial provider plan selected unknown domain " + spatialDomain, failure
				);
			}
			if (!spatialDomain.equals(selection.domain())) {
				throw new IllegalStateException(
					"Spatial and provider plans disagree for FTF cell "
						+ spatial.cellX() + "," + spatial.cellZ()
				);
			}
			return selection;
		}

		private WorldgenPlans.SpatialResolver requireSpatialResolver() {
			if (this.spatialResolver == null) {
				throw new IllegalStateException("FTF biome selection has no spatial resolver");
			}
			return this.spatialResolver;
		}

		private GeneratorContext adoptFallbackSemantics(FTFClimateSampler rtfSampler, String missingMessage) {
			if (this.fallbackSemantics != null) {
				if (this.ownerBinding != null && rtfSampler.getWorldgenPlan() == null) {
					rtfSampler.setWorldgenBinding(this.ownerBinding);
				}
				rtfSampler.adoptClimateQuerySemantics(this.fallbackSemantics);
				GeneratorContext adopted = rtfSampler.climateQuerySemantics().surfaceContext();
				if (adopted != null) {
					return adopted;
				}
			}
			throw new IllegalStateException(missingMessage);
		}

		private static FTFClimateSampler requireOwnedSampler(Climate.Sampler sampler) {
			if (!((Object) sampler instanceof FTFClimateSampler rtfSampler)) {
				throw new IllegalStateException("FTF biome selection requires its owned climate sampler");
			}
			return rtfSampler;
		}
	}

}
