package etcodehome.freeterraforged.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import etcodehome.freeterraforged.world.worldgen.ChunkFlowField;
import etcodehome.freeterraforged.world.worldgen.IFlowFieldHolder;
import etcodehome.freeterraforged.world.worldgen.IFlowSettingsHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;

/** The rivers' current carries whoever swims in them: players, animals and dropped items, as the game's own flowing water does. */
@Mixin(Entity.class)
public abstract class MixinSwimmer {
    /** What the game's own flowing water pushes with, each tick. */
    private static final double FREETERRAFORGED$PUSH = 0.014D;

    @Inject(method = "updateInWaterStateAndDoWaterCurrentPushing", at = @At("TAIL"))
    private void freeterraforged$current(CallbackInfo ci) {
        Entity self = (Entity) (Object) this;
        if (!self.isInWater() || !self.isPushedByFluid() || self.isPassenger() || self instanceof Boat) {
            return;
        }
        Level level = self.level();
        if (!(level instanceof IFlowSettingsHolder settings) || !settings.freeterraforged$getFlowSettings().swimmerFlowDynamics()) {
            return;
        }
        BlockPos pos = self.blockPosition();
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        if (!((Object) chunk instanceof IFlowFieldHolder holder)) {
            return;
        }
        ChunkFlowField flow = holder.freeterraforged$getFlowField();
        int x = pos.getX() & 15, z = pos.getZ() & 15;
        if (flow == null || !flow.hasFlow(x, z)) {
            return;
        }
        // where the water runs by itself (a fall, or a current another mod gives it) the game has pushed already; and a cave's
        // water under the river is not the river's
        FluidState water = level.getFluidState(pos);
        if (!water.is(FluidTags.WATER) || water.getFlow(level, pos).lengthSqr() > 1.0E-6D || !freeterraforged$open(level, pos)) {
            return;
        }
        double angle = flow.getAngleRadians(x, z), push = FREETERRAFORGED$PUSH * (0.45D + 0.55D * flow.getNormalizedMagnitude(x, z));
        self.setDeltaMovement(self.getDeltaMovement().add(Math.cos(angle) * push, 0.0D, Math.sin(angle) * push));
    }

    /** Whether nothing but water lies over a place, up to the surface. */
    private static boolean freeterraforged$open(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos up = pos.mutable();
        for (int i = 0; i < 12; i++) {
            up.move(0, 1, 0);
            if (!level.getFluidState(up).is(FluidTags.WATER)) {
                return level.getBlockState(up).getCollisionShape(level, up).isEmpty() || level.getBlockState(up).is(net.minecraft.tags.BlockTags.ICE);
            }
        }
        return false;
    }
}
