package etcodehome.freeterraforged.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import etcodehome.freeterraforged.world.worldgen.feature.RunningWater;

/** While the game is played running rivers do not freeze over (RunningWater). */
@Mixin(Biome.class)
public abstract class MixinRunningWater {

	@Inject(method = "shouldFreeze(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)Z", at = @At("RETURN"), cancellable = true)
	private void ftf$running(LevelReader level, BlockPos pos, boolean atEdge, CallbackInfoReturnable<Boolean> cir) {
		if (atEdge && cir.getReturnValueZ() && level instanceof ServerLevel server && RunningWater.runs(server, pos)) {
			cir.setReturnValue(false);
		}
	}
}
