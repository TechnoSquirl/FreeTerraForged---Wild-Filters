package etcodehome.freeterraforged.world.worldgen.feature;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Places another feature, exactly as it would place itself. For features only real chunks can make sense of: Wythers'
 * giant trees are put together from hundreds of pieces, each tried dozens of times at one spot until one fits.
 * Worldgen Accelerator's LOD planter, which plans every try as a tree, filled the memory with 97 million of them
 *. It leaves features it does not know out of the LODs, and this is one.
 */
public class RealChunksFeature extends Feature<RealChunksFeature.Config> {

	public RealChunksFeature(Codec<Config> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<Config> context) {
		return context.config().feature().value().place(context.level(), context.chunkGenerator(), context.random(), context.origin());
	}

	public record Config(Holder<ConfiguredFeature<?, ?>> feature) implements FeatureConfiguration {
		public static final Codec<Config> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			ConfiguredFeature.CODEC.fieldOf("feature").forGetter(Config::feature)
		).apply(instance, Config::new));
	}
}
