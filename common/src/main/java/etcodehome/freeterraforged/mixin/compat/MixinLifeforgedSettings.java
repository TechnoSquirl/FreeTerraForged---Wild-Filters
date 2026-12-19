package etcodehome.freeterraforged.mixin.compat;

import etcodehome.freeterraforged.world.worldgen.cell.heightmap.TestPlots;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** On a test-plots world the Still Life bridge follows the terrain's climate (its own latitude=ftf), so each plot grows its climate. */
@Pseudo
@Mixin(targets = "stilllife.ftfbridge.Settings", remap = false)
public abstract class MixinLifeforgedSettings {
	@Inject(method = "stillLifeLatitude", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void ftf$plotsOwnClimate(CallbackInfoReturnable<Boolean> info) {
		if (TestPlots.bridgeOnPlots) {
			info.setReturnValue(false);
		}
	}
}
