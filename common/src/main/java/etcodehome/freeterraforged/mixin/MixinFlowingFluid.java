package etcodehome.freeterraforged.mixin;

import etcodehome.freeterraforged.world.worldgen.RiverWater;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The steps of a river keep their edges: see {@link RiverWater}. */
@Mixin(FlowingFluid.class)
public class MixinFlowingFluid {

    @Inject(method = "getNewLiquid", at = @At("HEAD"), cancellable = true, require = 0)
    private void freeterraforged$riverEdge(Level level, BlockPos pos, BlockState state, CallbackInfoReturnable<FluidState> cir) {
        if (((Fluid) (Object) this).isSame(Fluids.WATER)) {
            FluidState edge = RiverWater.edge(level, pos);
            if (edge != null) {
                cir.setReturnValue(edge);
            }
        }
    }

    @Inject(method = "spread", at = @At("HEAD"), cancellable = true, require = 0)
    private void freeterraforged$riverEdgeStays(Level level, BlockPos pos, FluidState state, CallbackInfo ci) {
        if (!state.isSource() && state.getType().isSame(Fluids.WATER) && RiverWater.over(level, pos)) {
            ci.cancel();
        }
    }
}
