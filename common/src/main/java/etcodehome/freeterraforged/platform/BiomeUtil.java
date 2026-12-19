package etcodehome.freeterraforged.platform;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.world.level.biome.Biome;

public final class BiomeUtil {

	/** How wet a biome is, from 0 to 1, with the changes other mods made to it where the loader knows them. */
	@ExpectPlatform
	public static float getDownfall(Biome biome) {
		throw new IllegalStateException();
	}
}
