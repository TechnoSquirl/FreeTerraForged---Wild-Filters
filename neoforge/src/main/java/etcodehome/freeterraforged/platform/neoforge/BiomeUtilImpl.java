package etcodehome.freeterraforged.platform.neoforge;

import net.minecraft.world.level.biome.Biome;

public final class BiomeUtilImpl {

	public static float getDownfall(Biome biome) {
		return biome.getModifiedClimateSettings().downfall();
	}
}
