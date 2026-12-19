package etcodehome.freeterraforged.mixin.compat;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A plot's moisture has no coastal boost in it: the Still Life bridge must not take one back out (it would dry the wet plots). */
@Pseudo
@Mixin(targets = "stilllife.ftfbridge.CoastalMoisture", remap = false)
public abstract class MixinLifeforgedCoastalMoisture {
	@Inject(method = "of", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void ftf$plotsNotBoosted(GeneratorContext context, @Coerce Object settings, CallbackInfoReturnable<Object> info) {
		if (TestPlots.on(context)) {
			info.setReturnValue(null);
		}
	}
}
