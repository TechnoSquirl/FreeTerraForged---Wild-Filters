package etcodehome.freeterraforged.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import etcodehome.freeterraforged.world.worldgen.structure.VillageFit;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/** No pyramid, ruin or camp is built into a village (only in worlds this mod generates: VillageFit.in). */
@Mixin(ChunkGenerator.class)
public abstract class MixinStructureNeighbours {
	@Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
	private void ftf$notInVillages(StructureSet.StructureSelectionEntry entry, StructureManager structures, RegistryAccess registries, RandomState randomState, StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos at, SectionPos section, CallbackInfoReturnable<Boolean> callback) {
		if (VillageFit.inVillage(entry.structure(), at.x, at.z)) {
			callback.setReturnValue(false);
		}
	}
}
