package etcodehome.freeterraforged.world.worldgen.feature;

import com.mojang.serialization.Codec;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;

/**
 * A tree for the LODs only: it places nothing. Worldgen Accelerator's LOD planner draws whatever has a tree's settings,
 * as many as its counts say and without a look at the ground; forests it would get wrong are kept from it
 * (RealChunksFeature) and have these beside them, as many as really grow (ftf/sl/lod_standins.py).
 */
public class LodTreeFeature extends Feature<TreeConfiguration> {

	public LodTreeFeature(Codec<TreeConfiguration> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<TreeConfiguration> context) {
		return false;
	}
}
