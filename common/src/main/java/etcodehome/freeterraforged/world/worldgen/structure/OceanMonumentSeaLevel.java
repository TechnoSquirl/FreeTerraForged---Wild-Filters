package etcodehome.freeterraforged.world.worldgen.structure;

import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.RandomState;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;

public final class OceanMonumentSeaLevel {
	private static final int NOT_FTF = Integer.MIN_VALUE;
	/** How far under the sea level (blocks) a monument's floor is at least: it is 23 tall, and three of water stand over its top. How deep it may be sunk into the sea floor for that. */
	public static final int UNDER = 26, SUNK = 8;

	private OceanMonumentSeaLevel() {
	}

	public static int configured(WorldGenLevel level) {
		RandomState randomState = level.getLevel().getChunkSource().randomState();
		if ((Object) randomState instanceof FTFRandomState rtfRandomState
			&& rtfRandomState.isTerraForged()
			&& rtfRandomState.generatorContext() != null) {
			Preset preset = rtfRandomState.preset();
			if (preset != null) {
				return preset.world().properties.seaLevel;
			}
		}
		return NOT_FTF;
	}

	public static int effective(WorldGenLevel level) {
		int configured = configured(level);
		return configured == NOT_FTF ? level.getSeaLevel() : configured;
	}
}
