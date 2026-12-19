package etcodehome.freeterraforged.mixin;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.world.worldgen.structure.RingSearch;
import etcodehome.freeterraforged.world.worldgen.structure.RingSearchHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/** Strongholds are looked for in the background (RingSearch), in worlds this mod generates. */
@Mixin(ChunkGeneratorStructureState.class)
public abstract class MixinRingPositions implements RingSearchHolder {
	@Shadow
	@Final
	private RandomState randomState;
	@Shadow
	@Final
	private long concentricRingsSeed;

	@Shadow
	public abstract void ensureStructuresGenerated();

	@Unique
	private final Map<ConcentricRingsStructurePlacement, RingSearch> freeterraforged$searches = new ConcurrentHashMap<>();

	@WrapOperation(
		method = "generateRingPositions",
		at = @At(value = "INVOKE", target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
		require = 0
	)
	private CompletableFuture<ChunkPos> freeterraforged$quietly(Supplier<ChunkPos> search, Executor executor, Operation<CompletableFuture<ChunkPos>> original, @Local(argsOnly = true) ConcentricRingsStructurePlacement placement) {
		if (!((Object) this.randomState instanceof FTFRandomState state) || state.generatorContext() == null) {
			return original.call(search, executor);
		}
		return this.freeterraforged$searches.computeIfAbsent(placement, p -> new RingSearch(this.concentricRingsSeed, p.distance(), p.spread(), p.count())).add(search);
	}

	@Inject(method = "getRingPositionsFor", at = @At("HEAD"))
	private void freeterraforged$allOfThem(ConcentricRingsStructurePlacement placement, CallbackInfoReturnable<List<ChunkPos>> callback) {
		this.ensureStructuresGenerated();
		RingSearch search = this.freeterraforged$searches.get(placement);
		if (search != null) {
			search.hurry();
		}
	}

	@Override
	public RingSearch freeterraforged$ringSearch(ConcentricRingsStructurePlacement placement) {
		this.ensureStructuresGenerated();
		RingSearch search = this.freeterraforged$searches.get(placement);
		return search != null && search.whole() ? search : null;
	}
}
