package etcodehome.freeterraforged.mixin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.ServerLevelData;
import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.PresetManager;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.data.worldgen.preset.settings.SpawnType;
import etcodehome.freeterraforged.data.worldgen.preset.settings.WorldSettings;
import etcodehome.freeterraforged.registries.FTFRegistries;
import etcodehome.freeterraforged.test.PresetValidationRunner;
import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.world.worldgen.biome.FTFClimateSampler;
import etcodehome.freeterraforged.world.worldgen.cell.biome.spawn.SpawnLand;
import etcodehome.freeterraforged.world.worldgen.perf.WorldgenBenchmarkRunner;
import etcodehome.freeterraforged.world.worldgen.runtime.WorldgenResourceRevision;

@Mixin(MinecraftServer.class)
class MixinMinecraftServer implements WorldgenResourceRevision {
	@Unique
	private long freeterraforged$worldgenResourceRevision;

	@Override
	public long worldgenResourceRevision() {
		return this.freeterraforged$worldgenResourceRevision;
	}

	@Override
	public long advanceWorldgenResourceRevision() {
		return ++this.freeterraforged$worldgenResourceRevision;
	}

	@Inject(
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/biome/Climate$Sampler;findSpawnPosition()Lnet/minecraft/core/BlockPos;"
		),
		method = "setInitialSpawn"
	)
    private static void findSpawnPosition(ServerLevel serverLevel, ServerLevelData serverLevelData, boolean bl, boolean bl2, CallbackInfo callback) {
		RandomState randomState = serverLevel.getChunkSource().randomState();
		Climate.Sampler sampler = randomState.sampler();
		WorldSettings.Properties properties = serverLevel.registryAccess().lookup(FTFRegistries.PRESET)
			.flatMap((registry) -> registry.get(Preset.KEY))
			.map(preset -> preset.value().world().properties)
			.orElseGet(() -> PresetManager.PM.isLoaded ? PresetManager.PM.worldSettings.properties : null);

		if (properties != null
			&& (Object) randomState instanceof FTFRandomState rtfRandomState
			&& (Object) sampler instanceof FTFClimateSampler rtfClimateSampler
			&& rtfRandomState.generatorContext() != null) {
			BlockPos searchCenter = properties.spawnType.getSearchCenter(
				rtfRandomState.generatorContext(), properties
			);
			rtfClimateSampler.setSpawnSearch(new FTFClimateSampler.SpawnSearch(
				properties.spawnType, searchCenter
			));
		}
    }

	@Inject(
		at = @At("TAIL"),
		method = "setInitialSpawn"
	)
	private static void freeterraforged$applyUserSelectedSpawn(ServerLevel serverLevel, ServerLevelData serverLevelData, boolean bl, boolean bl2, CallbackInfo callback) {
		if (bl) {
			return;
		}
		WorldSettings.Properties properties = serverLevel.registryAccess().lookup(FTFRegistries.PRESET)
			.flatMap(registry -> registry.get(Preset.KEY))
			.map(preset -> preset.value().world().properties)
			.orElseGet(() -> PresetManager.PM.isLoaded ? PresetManager.PM.worldSettings.properties : null);

		if (properties != null && properties.spawnType == SpawnType.USER_SELECTED) {
			int x = properties.spawnX;
			int z = properties.spawnZ;
			int y = serverLevel.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
			if (y < serverLevel.getMinBuildHeight() + 1) {
				y = serverLevel.getSeaLevel() + 1;
			}
			while (y < serverLevel.getMaxBuildHeight() && (serverLevel.getBlockState(new BlockPos(x, y, z)).blocksMotion() || serverLevel.getBlockState(new BlockPos(x, y + 1, z)).blocksMotion())) {
				y++;
			}
			serverLevelData.setSpawn(new BlockPos(x, y, z), 0.0f);
		}
	}

	/** A spawn that has come out in water moves to the nearest fairly level dry land. */
	@Inject(
		at = @At("TAIL"),
		method = "setInitialSpawn"
	)
	private static void freeterraforged$spawnOnLand(ServerLevel serverLevel, ServerLevelData serverLevelData, boolean bl, boolean bl2, CallbackInfo callback) {
		if (bl2) {
			return;
		}
		try {
			if (!((Object) serverLevel.getChunkSource().randomState() instanceof FTFRandomState state) || state.generatorContext() == null
					|| !state.generatorContext().preset.filters().extras.landFixes) {
				return;
			}
			BlockPos spawn = serverLevelData.getSpawnPos();
			List<BlockPos> places = new ArrayList<>();
			places.add(spawn);
			boolean first = true;
			for (int i = 0; i < places.size(); i++) {
				BlockPos at = places.get(i);
				// asked for by itself: of a chunk that is not loaded the level only says that there is no land
				serverLevel.getChunk(at.getX() >> 4, at.getZ() >> 4);
				int y = serverLevel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
				BlockPos feet = new BlockPos(at.getX(), y, at.getZ());
				if (y > serverLevel.getSeaLevel() && serverLevel.getFluidState(feet.below()).isEmpty() && serverLevel.getFluidState(feet).isEmpty()) {
					if (i > 0) {
						serverLevelData.setSpawn(feet, 0.0f);
						FTFCommon.LOGGER.info("The spawn point {} {} is in water: moved to dry land at {} {} {}", spawn.getX(), spawn.getZ(), feet.getX(), y, feet.getZ());
					}
					return;
				}
				if (first) {
					first = false;
					places.addAll(SpawnLand.near(state.generatorContext(), spawn.getX(), spawn.getZ(), 6));
				}
			}
			FTFCommon.LOGGER.warn("The spawn point {} {} is in water, and none of {} places near it was dry", spawn.getX(), spawn.getZ(), places.size() - 1);
		} catch (RuntimeException e) {
			FTFCommon.LOGGER.error("Could not look for dry land to spawn on", e);
		}
	}

	@Inject(at = @At("HEAD"), method = "stopServer")
	private void freeterraforged$stopSearches(CallbackInfo ci) {
		etcodehome.freeterraforged.world.worldgen.structure.RingSearch.stop();
	}

	@Inject(at = @At("TAIL"), method = "tickServer")
	private void freeterraforged$onTickServer(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
		WorldgenBenchmarkRunner.onServerTick((MinecraftServer) (Object) this);
		PresetValidationRunner.onServerTick((MinecraftServer) (Object) this);
	}
}
