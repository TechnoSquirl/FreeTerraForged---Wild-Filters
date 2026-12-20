package etcodehome.freeterraforged.server.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;

import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi.FallFinder;

/**
 * /ftf info: where you stand, as the generator sees it: the climate and zone whose filters shape the land here (the
 * names the editor uses, as "cold_dry mountains"), the test plot on a test-plots world, the terrain type, the height,
 * what land add-ons have there and the biome. /ftf info world: a short summary of the world's preset.
 */
public final class InfoCommand {
	private static final String NOT_FTF = "[FTF world] not a FreeTerraForged world";

	private InfoCommand() {
	}

	public static LiteralArgumentBuilder<CommandSourceStack> build() {
		return Commands.literal("info")
			.executes(context -> here(context.getSource()))
			.then(Commands.literal("world").executes(context -> world(context.getSource())));
	}

	/** What a player has been shown already, each kind of thing by itself, so that asking again goes on to the next; gone when the game is closed. */
	private static final Map<String, List<int[]>> GIVEN = new ConcurrentHashMap<>();
	/** Waterfalls this near (blocks) to each other are one place to go and see, and glaciers by their mouths. */
	private static final double SAME_PLACE = 96.0, SAME_GLACIER = 250.0;
	/** How many are remembered of each kind. */
	private static final int REMEMBERED = 200;

	private static List<int[]> given(CommandSourceStack source, GeneratorContext generator, String what) {
		// (each world by itself)
		return GIVEN.computeIfAbsent(source.getTextName() + "/" + System.identityHashCode(generator) + "/" + what, k -> new CopyOnWriteArrayList<>());
	}

	private static boolean near(List<int[]> given, int x, int z, double within) {
		for (int[] at : given) {
			if (Math.hypot(at[0] - x, at[at.length - 1] - z) < within) {
				return true;
			}
		}
		return false;
	}

	private static void give(List<int[]> given, int... at) {
		given.add(at);
		if (given.size() > REMEMBERED) {
			given.remove(0);
		}
	}

	/**
	 * Finds the nearest of something not shown yet, and not what one stands at already. When all there are have been shown, it starts over.
	 */
	private static <T> T next(List<int[]> given, int x, int z, Function<List<int[]>, T> finder) {
		List<int[]> over = new ArrayList<>(given);
		over.add(new int[] {x, 0, z});
		T found = finder.apply(over);
		if (found == null && !given.isEmpty()) {
			given.clear();
			found = finder.apply(over.subList(over.size() - 1, over.size()));
		}
		return found == null ? finder.apply(List.of()) : found;
	}

	/** /ftf glacier: the nearest glacier to where you stand, with a link to go there, the next one when asked again; found even where no one has been. */
	public static LiteralArgumentBuilder<CommandSourceStack> glacier() {
		return Commands.literal("glacier").executes(context -> {
			CommandSourceStack source = context.getSource();
			GeneratorContext generator = context(source);
			if (generator == null) {
				source.sendFailure(Component.literal(NOT_FTF));
				return 0;
			}
			var glaciers = generator.filters == null || generator.filters.stackTiles() == null ? null : generator.filters.stackTiles().glaciers();
			if (glaciers == null || TestPlots.on(generator)) {
				source.sendFailure(Component.literal(glaciers == null ? "Glaciers are switched off in this world's preset (Additional Filters, World)"
					: "Not on a test-plots world"));
				return 0;
			}
			int x = (int) Math.floor(source.getPosition().x), z = (int) Math.floor(source.getPosition().z);
			source.sendSuccess(() -> Component.literal("Looking for the nearest glacier..."), false);
			List<int[]> given = given(source, generator, "glacier");
			CompletableFuture.supplyAsync(() -> Optional.ofNullable(next(given, x, z, over -> glaciers.nearest(x, z, 8, g -> near(over, g.snoutX, g.snoutZ, SAME_GLACIER)))), Util.backgroundExecutor())
				.whenComplete((found, failure) -> source.getServer().execute(() -> {
					if (failure != null) {
						source.sendFailure(Component.literal("Could not look for glaciers: " + failure));
					} else if (found.isEmpty()) {
						source.sendFailure(Component.literal("No glacier within about 50,000 blocks"));
					} else {
						var g = found.get();
						int[] at = g.view();
						give(given, g.snoutX, g.snoutZ);
						String go = "/tp @s " + at[0] + " " + at[1] + " " + at[2];
						source.sendSuccess(() -> Component.literal(String.format(
							Locale.ROOT, "Glacier %,d blocks away: mouth at %d, %d, ice from y %.0f down to y %.0f ",
							Math.round(Math.hypot(g.snoutX - x, g.snoutZ - z)), g.snoutX, g.snoutZ, g.top, g.bottom
						)).append(Component.literal("[Go there]").withStyle(style -> style.withColor(ChatFormatting.GREEN)
							.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, go))
							.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(go))))), false);
					}
				}));
			return 1;
		});
	}

	/** /ftf waterfall: the nearest one of some height, with a link to go there, the next one when asked again; tall: one over a great cliff; split: one that rock divides; horseshoe: one worn back like Niagara. */
	public static LiteralArgumentBuilder<CommandSourceStack> waterfall() {
		return Commands.literal("waterfall").executes(context -> waterfall(context.getSource(), FallFinder.Kind.ANY))
			.then(Commands.literal("tall").executes(context -> waterfall(context.getSource(), FallFinder.Kind.TALL)))
			.then(Commands.literal("split").executes(context -> waterfall(context.getSource(), FallFinder.Kind.SPLIT)))
			.then(Commands.literal("horseshoe").executes(context -> waterfall(context.getSource(), FallFinder.Kind.HORSESHOE)));
	}

	private static int waterfall(CommandSourceStack source, FallFinder.Kind kind) {
		GeneratorContext generator = context(source);
		if (generator == null || generator.preset == null) {
			source.sendFailure(Component.literal(NOT_FTF));
			return 0;
		}
		if (!generator.preset.filters().extras.rivers || TestPlots.on(generator)) {
			source.sendFailure(Component.literal(TestPlots.on(generator) ? "Not on a test-plots world"
				: "Finished rivers are switched off in this world's preset, and with them its waterfalls"));
			return 0;
		}
		String name = kind == FallFinder.Kind.TALL ? "tall waterfall" : kind == FallFinder.Kind.SPLIT ? "divided waterfall" : kind == FallFinder.Kind.HORSESHOE ? "horseshoe waterfall" : "waterfall";
		int x = (int) Math.floor(source.getPosition().x), z = (int) Math.floor(source.getPosition().z);
		source.sendSuccess(() -> Component.literal("Looking for the nearest " + name + "... (up to a minute or two where no one has been)"), false);
		look(source, name + "s", () -> {
			// (one list for all kinds: a tall one that was shown is no news as "a waterfall"; and those right by it are the same place)
			List<int[]> given = given(source, generator, "waterfall");
			FallFinder.Fall fall = next(given, x, z, over -> FallFinder.nearest(generator, x, z, kind, (fx, fz) -> near(over, fx, fz, SAME_PLACE)));
			if (fall == null) {
				return Optional.empty();
			}
			give(given, fall.x(), fall.z());
			int[] at = FallFinder.view(generator, fall);
			String go = "/tp @s " + at[0] + " " + at[1] + " " + at[2] + " facing " + fall.x() + " " + Math.round(0.5F * (fall.top() + fall.bottom())) + " " + fall.z();
			return Optional.of(Component.literal(String.format(
				Locale.ROOT, "%s %,d blocks away at %d, %d: %.0f blocks tall, from y %.0f down to y %.0f%s ",
				fall.tall() ? "Tall waterfall" : "Waterfall", Math.round(Math.hypot(fall.x() - x, fall.z() - z)), fall.x(), fall.z(),
				fall.height(), fall.top(), fall.bottom(), fall.split() ? ", divided by rock" : fall.horseshoe() ? ", a horseshoe" : ""
			)).append(go(go)));
		}, "No " + name + " on the continents round here");
		return 1;
	}

	/** The land of each land add-on that has a name: /ftf karst finds the nearest of it, with a link to go there, the next when asked again. */
	public static List<LiteralArgumentBuilder<CommandSourceStack>> lands() {
		List<LiteralArgumentBuilder<CommandSourceStack>> all = new ArrayList<>();
		for (LandAddon addon : LandAddons.all()) {
			if (!addon.name().isEmpty()) {
				all.add(Commands.literal(addon.name()).executes(context -> land(context.getSource(), addon)));
			}
		}
		return all;
	}

	private static int land(CommandSourceStack source, LandAddon addon) {
		GeneratorContext generator = context(source);
		if (generator == null) {
			source.sendFailure(Component.literal(NOT_FTF));
			return 0;
		}
		boolean off = generator.preset == null || !generator.preset.filters().enabled || generator.filters == null || generator.filters.stackTiles() == null || TestPlots.on(generator);
		LandAddon.World world = off ? null : LandAddons.world(addon, generator.filters.stackTiles().stack().addons());
		if (world == null) {
			source.sendFailure(Component.literal("There is no " + addon.name() + " in this world: Additional Filters are switched off"));
			return 0;
		}
		int x = (int) Math.floor(source.getPosition().x), z = (int) Math.floor(source.getPosition().z);
		String name = addon.name().substring(0, 1).toUpperCase(Locale.ROOT) + addon.name().substring(1);
		source.sendSuccess(() -> Component.literal("Looking for the nearest " + addon.name() + "..."), false);
		look(source, addon.name(), () -> {
			List<int[]> given = given(source, generator, addon.name());
			int[] at = next(given, x, z, over -> world.nearest(x, z, over));
			if (at != null) {
				give(given, at);
			}
			return at == null ? Optional.empty() : Optional.of(Component.literal(String.format(
				Locale.ROOT, "%s %,d blocks away at %d, %d ", name, Math.round(Math.hypot(at[0] - x, at[2] - z)), at[0], at[2]
			)).append(go("/tp @s " + at[0] + " " + at[1] + " " + at[2])));
		}, "No " + addon.name() + " within about 50,000 blocks");
		return 1;
	}

	/** Looks for something away from the server's own thread, and says what was found. */
	private static void look(CommandSourceStack source, String what, Supplier<Optional<Component>> finder, String none) {
		CompletableFuture.supplyAsync(finder, Util.backgroundExecutor()).whenComplete((found, failure) -> source.getServer().execute(() -> {
			if (failure != null) {
				source.sendFailure(Component.literal("Could not look for " + what + ": " + failure));
			} else if (found.isEmpty()) {
				source.sendFailure(Component.literal(none));
			} else {
				source.sendSuccess(found::get, false);
			}
		}));
	}

	private static Component go(String command) {
		return Component.literal("[Go there]").withStyle(style -> style.withColor(ChatFormatting.GREEN)
			.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
			.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
	}

	/** The generator context of the level the command is run in, else the overworld's. */
	private static GeneratorContext context(CommandSourceStack source) {
		GeneratorContext context = context(source.getLevel());
		return context != null || source.getServer() == null ? context : context(source.getServer().overworld());
	}

	private static GeneratorContext context(ServerLevel level) {
		return level != null && (Object) level.getChunkSource().randomState() instanceof FTFRandomState state
			? state.generatorContext() : null;
	}

	private static int here(CommandSourceStack source) {
		GeneratorContext context = context(source);
		if (context == null) {
			source.sendFailure(Component.literal(NOT_FTF));
			return 0;
		}
		int x = (int) Math.floor(source.getPosition().x);
		int z = (int) Math.floor(source.getPosition().z);
		// the finished land (filters included)
		Cell cell = new Cell();
		context.lookup.applyCell(cell, x, z, true, true);
		// the climate, which a finished cell need not carry; FreeTerraForged's runs -1..1, the filters class it 0..1
		Cell climateCell = new Cell();
		context.heightmap.apply(climateCell, (float) x, (float) z, true);
		float temperature = 0.5F + 0.5F * climateCell.temperature;
		float moisture = 0.5F + 0.5F * climateCell.moisture;
		Levels levels = context.levels;
		float above = (cell.height - levels.water) / levels.unit;
		String zone = above < 2.0F ? "water"
			: above >= 130.0F ? "mountains"
			: above <= 95.0F ? "lowlands"
			: "between lowlands and mountains";
		int heat = temperature < 0.335F ? 0 : (temperature <= 0.665F ? 1 : 2);
		String climate = TestPlots.CLIMATES[heat * 2 + (moisture < 0.5F ? 0 : 1)];
		int ground = levels.scale(cell.height);
		List<String> lines = new ArrayList<>();
		lines.add("At " + x + ", " + z + ": " + climate + " " + zone);
		Preset preset = context.preset;
		if (preset != null && preset.filters().testPlots) {
			lines.add("  test plot: " + TestPlots.name(x, z) + (TestPlots.border(x, z) ? " (on the border strip)" : ""));
		}
		if (context.filters != null && context.filters.stackTiles() != null) {
			int group = 1 + heat * 2 + (moisture < 0.5F ? 0 : 1);
			boolean plots = TestPlots.on(context);
			FilterSettings used = context.filters.stackTiles().stack().settings;
			int preset1 = context.filters.stackTiles().stack().presetAt(plots ? TestPlots.land(x) : x, plots ? TestPlots.land(z) : z, group);
			if (!used.land.isEmpty() && preset1 > 0) {
				String has = context.filters.stackTiles().stack().presetNameAt(plots ? TestPlots.land(x) : x, plots ? TestPlots.land(z) : z);
				String real = used.land.get(has);
				lines.add("  this range's land: " + used.presetNames.getOrDefault(has, "your own look") + (real == null ? "" : " (real land)") + ", from " + has.replaceAll("~.*", "").replace('_', ' '));
			} else if (preset1 > 0) {
				lines.add("  this mountain range has " + climate + " preset " + preset1 + ": " + used.presetName(climate, preset1 - 1));
			}
		}
		lines.add(String.format(
			Locale.ROOT, "  terrain: %s, ground y %d (%+d above water)",
			cell.terrain == null ? "?" : cell.terrain.getName(), ground, ground - levels.scale(levels.water)
		));
		lines.add(String.format(
			Locale.ROOT, "  temperature %.2f, moisture %.2f%s", temperature, moisture,
			LandAddons.all().stream().map(addon -> addon.info(cell)).filter(text -> !text.isEmpty()).map(text -> ", " + text).collect(Collectors.joining())
		));
		BlockPos pos = BlockPos.containing(source.getPosition());
		lines.add("  biome: " + source.getLevel().getBiome(pos).unwrapKey()
			.map(key -> key.location().toString()).orElse("?"));
		source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
		return 1;
	}

	private static int world(CommandSourceStack source) {
		GeneratorContext context = context(source);
		if (context == null || context.preset == null) {
			source.sendFailure(Component.literal(NOT_FTF));
			return 0;
		}
		Levels levels = context.levels;
		FilterSettings filters = context.preset.filters();
		List<String> lines = new ArrayList<>();
		lines.add("[FTF world] world height " + levels.worldHeight + ", depth " + levels.worldDepth
			+ ", sea level " + levels.waterLevel + ", terrain scale " + levels.terrainScaleFactor);
		boolean stack = context.filters != null && context.filters.stackTiles() != null;
		long on = filters.stack.values().stream().filter(entry -> entry != null && !entry.off).count();
		lines.add("[FTF world] additional filters " + (filters.enabled ? "enabled" : "disabled"));
		lines.add("[FTF world] filter stack " + (stack ? "on" : "off (nothing in the preset needs it)") + ": "
			+ filters.stack.size() + " filters set (" + on + " switched on), test plots "
			+ (filters.testPlots ? "on" : "off"));
		List<String> order = filters.runOrder();
		lines.add("[FTF world] run order: " + (order.isEmpty() ? "(none)" : String.join(", ", order)));
		lines.add("[FTF world] land add-ons: " + (LandAddons.all().isEmpty() ? "none" : String.join(", ", LandAddons.biomes()))
			+ "; generation threads available " + Runtime.getRuntime().availableProcessors());
		source.sendSuccess(() -> Component.literal(String.join("\n", lines)), false);
		return 1;
	}
}
