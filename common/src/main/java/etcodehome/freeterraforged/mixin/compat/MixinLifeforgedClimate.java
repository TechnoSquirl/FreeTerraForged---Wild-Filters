package etcodehome.freeterraforged.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;

/**
 * The Still Life bridge on a test-plots world: notes which kind of world it is being asked about (every climate lookup
 * goes through world()), and that a plot's temperature has no altitude cooling in it for the bridge to take back out.
 */
@Pseudo
@Mixin(targets = "stilllife.ftfbridge.StillLifeClimateBridge", remap = false)
public abstract class MixinLifeforgedClimate {
	@Inject(method = "world", at = @At("HEAD"), remap = false, require = 0)
	private static void ftf$plotsWorld(long seed, Object sampler, GeneratorContext context, CallbackInfoReturnable<Object> info) {
		boolean plots = TestPlots.on(context);
		if (TestPlots.bridgeOnPlots != plots) {
			TestPlots.bridgeOnPlots = plots;
			FTFCommon.LOGGER.info(plots
				? "Test-plots world: the Still Life bridge takes each plot's own climate instead of the latitude's"
				: "The Still Life bridge is back on its own climate setting (not a test-plots world)");
		}
	}

	@Inject(method = "ftfCooling", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private static void ftf$plotsNotCooled(GeneratorContext context, CallbackInfoReturnable<Double> info) {
		if (TestPlots.on(context)) {
			info.setReturnValue(0.0D);
		}
	}
}
