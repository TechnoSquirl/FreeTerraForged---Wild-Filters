package etcodehome.freeterraforged.world.worldgen.feature;

import com.mojang.serialization.Codec;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Closes the glaciers' ice again after other mods' streams and before plants (GlacierBlocks.close): once a chunk. */
public class GlacierIceFeature extends Feature<NoneFeatureConfiguration> {

	public GlacierIceFeature(Codec<NoneFeatureConfiguration> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		GeneratorContext ctx = ChunkPasses.context(context.level());
		if (ctx == null) {
			return false;
		}
		GlacierBlocks.close(context.level().getChunk(context.origin()), ctx);
		return true;
	}
}
