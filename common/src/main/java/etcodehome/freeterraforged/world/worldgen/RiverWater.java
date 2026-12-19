package etcodehome.freeterraforged.world.worldgen;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

/**
 * A river comes down in steps of a block, and their edges run slantwise across it. The game fills every corner between two of the upper
 * water's blocks with a new spring, over and over, until the upper water lies over the lower in a great rectangle and runs out over the
 * banks. On a river's own columns water that lies over water stays an edge one block wide. Other water is left to the game.
 */
public final class RiverWater {
    private RiverWater() {
    }

    private static boolean river(Level level, int x, int z) {
        if (!(level instanceof ServerLevel server) || !((Object) server.getChunkSource().randomState() instanceof FTFRandomState state)
                || state.generatorContext() == null || !state.generatorContext().heightmap.extras().rivers) {
            return false;
        }
        ChunkAccess chunk = level.getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (!(chunk instanceof IFlowFieldHolder holder)) {
            return false;
        }
        ChunkFlowField field = holder.freeterraforged$getFlowField();
        return field != null && field.hasRivers() && field.hasFlow(x & 15, z & 15);
    }

    /** Whether a place lies right over the still water of a river of ours, or of a lake right beside one. */
    public static boolean over(Level level, BlockPos pos) {
        int x = pos.getX(), z = pos.getZ();
        if (!river(level, x, z) && !river(level, x + 1, z) && !river(level, x - 1, z) && !river(level, x, z + 1) && !river(level, x, z - 1)) {
            return false;
        }
        FluidState below = level.getFluidState(pos.below());
        return below.isSource() && below.getType().isSame(Fluids.WATER);
    }

    /** What the water at such a place becomes: falling where water comes down on it, an edge beside still water, else nothing; null where it is for the game to say. */
    public static FluidState edge(Level level, BlockPos pos) {
        if (level.getFluidState(pos).isSource() || !over(level, pos)) {
            return null;
        }
        if (level.getFluidState(pos.above()).getType().isSame(Fluids.WATER)) {
            return null;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            FluidState beside = level.getFluidState(pos.relative(d));
            if (beside.isSource() && beside.getType().isSame(Fluids.WATER)) {
                return Fluids.WATER.getFlowing(7, false);
            }
        }
        return Fluids.EMPTY.defaultFluidState();
    }
}
