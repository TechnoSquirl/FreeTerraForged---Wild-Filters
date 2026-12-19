package etcodehome.freeterraforged.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import etcodehome.freeterraforged.world.worldgen.structure.RingSearch;
import etcodehome.freeterraforged.world.worldgen.structure.RingSearchHolder;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/** A chunk far from where any stronghold is looked for does not wait until all are found. */
@Mixin(ConcentricRingsStructurePlacement.class)
public abstract class MixinConcentricRings {
	@Inject(method = "isPlacementChunk", at = @At("HEAD"), cancellable = true)
	private void freeterraforged$near(ChunkGeneratorStructureState structures, int x, int z, CallbackInfoReturnable<Boolean> callback) {
		RingSearch search = ((RingSearchHolder) structures).freeterraforged$ringSearch((ConcentricRingsStructurePlacement) (Object) this);
		if (search != null) {
			callback.setReturnValue(search.at(x, z));
		}
	}
}
