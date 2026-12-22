package etcodehome.freeterraforged.world.worldgen.search;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;

/**
 * For a locate of biomes that only land add-ons place: where they may lie at all, as the add-ons tell it. Those biomes are in no climate table, so no
 * climate check can pass over any land for them, and the search made the finished land of every place it looked at (lands of an add-on 2 km off took
 * 10 s, those further off were not found in time).
 */
final class LandAddonLocateFilter {
	/** How far (blocks) a biome edge may be moved from where the add-on lays it (the ragged edges of BiomeDither, and more). */
	private static final int MARGIN = 64;

	private final List<LandAddon.World> worlds;
	private final List<Set<String>> wanted;

	private LandAddonLocateFilter(List<LandAddon.World> worlds, List<Set<String>> wanted) {
		this.worlds = worlds;
		this.wanted = wanted;
	}

	/** The filter for a target, or null where any biome it takes is not an add-on's own (or the world has no add-on). */
	@Nullable
	static LandAddonLocateFilter of(Predicate<Holder<Biome>> target, Set<Holder<Biome>> possible, GeneratorContext context) {
		if (context == null || context.filters == null || context.filters.stackTiles() == null) {
			return null;
		}
		List<LandAddon.World> worlds = context.filters.stackTiles().stack().addons();
		List<LandAddon> addons = LandAddons.all();
		if (worlds.isEmpty() || worlds.size() > addons.size()) {
			return null;
		}
		List<Set<String>> wanted = new ArrayList<>();
		for (int i = 0; i < worlds.size(); i++) {
			wanted.add(new HashSet<>());
		}
		boolean any = false;
		for (Holder<Biome> biome : possible) {
			if (!target.test(biome)) {
				continue;
			}
			String id = biome.unwrapKey().map(k -> k.location().toString()).orElse(null);
			boolean own = false;
			for (int i = 0; i < worlds.size() && id != null; i++) {
				if (addons.get(i).biomes().contains(id)) {
					wanted.get(i).add(id);
					own = true;
				}
			}
			if (!own) {
				return null;
			}
			any = true;
		}
		return any ? new LandAddonLocateFilter(worlds, wanted) : null;
	}

	/** The climate tables' biomes the add-ons may turn into the biomes looked for, or null where one of them cannot tell. */
	@Nullable
	Predicate<Holder<Biome>> hosts() {
		Set<String> all = new HashSet<>();
		for (int i = 0; i < this.worlds.size(); i++) {
			if (this.wanted.get(i).isEmpty()) {
				continue;
			}
			Set<String> some = this.worlds.get(i).hosts(this.wanted.get(i));
			if (some == null) {
				return null;
			}
			all.addAll(some);
		}
		return biome -> biome.unwrapKey().map(k -> all.contains(k.location().toString())).orElse(false);
	}

	/** Whether one of the biomes may lie in this box of blocks. */
	boolean may(int minX, int minZ, int maxX, int maxZ) {
		for (int i = 0; i < this.worlds.size(); i++) {
			Set<String> ids = this.wanted.get(i);
			if (!ids.isEmpty() && this.worlds.get(i).mayPlace(ids, minX - MARGIN, minZ - MARGIN, maxX + MARGIN, maxZ + MARGIN)) {
				return true;
			}
		}
		return false;
	}
}
