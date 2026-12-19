package etcodehome.freeterraforged.world.worldgen.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * All biomes of a world must be able to place their features in one common order, or no chunk is ever finished. Biomes we add
 * ourselves (ThemeBiome) come from a mod that never meant them to lie beside the others, and other mods add features to any
 * of them while the game starts: what each places is put into the order the others have already. The order of a biome's own
 * list has no other effect: features are always placed by the common one.
 */
public final class FeatureOrder {
	private FeatureOrder() {
	}

	/** The lists of features (one for each step) of the biomes that were added, fitted to the others' order. */
	public static <T> Map<T, List<HolderSet<PlacedFeature>>> fit(List<T> others, List<T> added, Function<T, List<HolderSet<PlacedFeature>>> features) {
		List<Map<PlacedFeature, Integer>> order = new ArrayList<>();
		for (FeatureSorter.StepFeatureData step : FeatureSorter.buildFeaturesPerStep(others, features, true)) {
			Map<PlacedFeature, Integer> at = new HashMap<>();
			step.features().forEach(feature -> at.putIfAbsent(feature, at.size()));
			order.add(at);
		}
		Map<T, List<HolderSet<PlacedFeature>>> fitted = new LinkedHashMap<>();
		for (T biome : added) {
			List<HolderSet<PlacedFeature>> steps = new ArrayList<>();
			for (HolderSet<PlacedFeature> step : features.apply(biome)) {
				while (order.size() <= steps.size()) {
					order.add(new HashMap<>());
				}
				Map<PlacedFeature, Integer> at = order.get(steps.size());
				// (each once; what no other biome places goes after all the rest, in its own order)
				Map<PlacedFeature, Holder<PlacedFeature>> own = new LinkedHashMap<>();
				step.forEach(holder -> own.putIfAbsent(holder.value(), holder));
				new LinkedHashSet<>(own.keySet()).forEach(feature -> at.putIfAbsent(feature, at.size()));
				steps.add(HolderSet.direct(own.entrySet().stream()
					.sorted(Comparator.comparingInt(entry -> at.get(entry.getKey())))
					.map(Map.Entry::getValue)
					.toList()));
			}
			fitted.put(biome, List.copyOf(steps));
		}
		return fitted;
	}
}
