package etcodehome.freeterraforged.neoforge;

import etcodehome.freeterraforged.client.gui.screen.presetconfig.WorldLab;
import etcodehome.freeterraforged.data.worldgen.preset.FTFWorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterPresetEditorsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import etcodehome.freeterraforged.client.gui.screen.presetconfig.PresetConfigScreen;

class FTFNeoForgeClient {

	public static void registerPresetEditors(RegisterPresetEditorsEvent event) {
		event.register(FTFWorldPresets.FREETERRAFORGED, (screen, ctx) -> new PresetConfigScreen(screen));
	}

	/** World Lab: its button in the top-left corner of the pause menu of a single-player FreeTerraForged world. */
	@EventBusSubscriber(modid = "freeterraforged", value = Dist.CLIENT)
	public static class WorldLabEvents {
		@SubscribeEvent
		public static void onScreenInit(ScreenEvent.Init.Post event) {
			WorldLab.addPauseButton(event.getScreen(), event::addListener);
		}
	}
}
