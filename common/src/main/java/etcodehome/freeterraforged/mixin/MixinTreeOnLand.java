package etcodehome.freeterraforged.mixin;

import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import etcodehome.freeterraforged.world.worldgen.feature.DryTrees;

/** No tree grows in a river or lake, but for those of wetlands (DryTrees). */
@Mixin(TreeFeature.class)
public abstract class MixinTreeOnLand {

	@Inject(method = "place(Lnet/minecraft/world/level/levelgen/feature/FeaturePlaceContext;)Z", at = @At("HEAD"), cancellable = true)
	private void ftf$onLand(FeaturePlaceContext<TreeConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
		if (DryTrees.inWater(context)) {
			cir.setReturnValue(false);
		}
	}
}
