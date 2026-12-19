package etcodehome.freeterraforged.platform.fabric;

import com.mojang.serialization.JsonOps;

import net.minecraft.world.level.biome.Biome;

public final class BiomeUtilImpl {

	/** The game keeps this value private, so it is read from the biome's saved form. */
	public static float getDownfall(Biome biome) {
		return Biome.NETWORK_CODEC.encodeStart(JsonOps.INSTANCE, biome).getOrThrow().getAsJsonObject().get("downfall").getAsFloat();
	}
}
