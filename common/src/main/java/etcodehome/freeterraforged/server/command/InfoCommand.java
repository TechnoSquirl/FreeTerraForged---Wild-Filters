package etcodehome.freeterraforged.server.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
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
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;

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

	/** /ftf glacier: the nearest glacier to where you stand, with a link to go there; found even where no one has been. */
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
			CompletableFuture.supplyAsync(() -> Optional.ofNullable(glaciers.nearest(x, z, 8)), Util.backgroundExecutor())
				.whenComplete((found, failure) -> source.getServer().execute(() -> {
					if (failure != null) {
						source.sendFailure(Component.literal("Could not look for glaciers: " + failure));
					} else if (found.isEmpty()) {
						source.sendFailure(Component.literal("No glacier within about 50,000 blocks"));
					} else {
						var g = found.get();
						int[] at = g.view();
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
