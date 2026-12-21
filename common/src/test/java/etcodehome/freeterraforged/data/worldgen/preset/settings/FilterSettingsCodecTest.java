package etcodehome.freeterraforged.data.worldgen.preset.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** What a preset says, or leaves out, about the terrain filter stack and the extras. */
class FilterSettingsCodecTest {

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static JsonObject write(Preset preset) {
		return Preset.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, preset).getOrThrow().getAsJsonObject();
	}

	private static Preset read(JsonObject json) {
		return Preset.DIRECT_CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
	}

	private static void assertExtras(boolean on, FilterSettings.Extras extras) {
		assertEquals(on, extras.landFixes);
		assertEquals(on, extras.rivers);
		assertEquals(on, extras.gullies);
		assertEquals(on, extras.rockBeds);
		assertEquals(on, extras.biomes);
	}

	@Test
	@DisplayName("A preset without a filters block changes nothing")
	void presetWithoutFilters() {
		JsonObject json = write(Presets.makeFTFDefault());
		json.remove("filters");
		FilterSettings filters = read(json).filters();
		assertFalse(filters.enabled);
		assertExtras(false, filters.acting().extras);
		assertFalse(filters.glaciers.on);
		assertTrue(filters.runOrder().isEmpty());
	}

	@Test
	@DisplayName("A filters block of another mod's older format switches nothing on")
	void foreignFiltersBlock() {
		JsonObject json = write(Presets.makeFTFDefault());
		JsonObject foreign = new JsonObject();
		foreign.add("erosion", new JsonObject());
		foreign.add("smoothing", new JsonObject());
		json.add("filters", foreign);
		assertFalse(read(json).filters().enabled);
		assertExtras(false, read(json).filters().acting().extras);
	}

	@Test
	@DisplayName("A preset saved with the filter stack before the extras could be switched keeps them all")
	void stackWithoutExtras() {
		JsonObject json = write(Presets.makeFTFDefault());
		json.getAsJsonObject("filters").remove("extras");
		json.getAsJsonObject("filters").remove("enabled");
		assertTrue(read(json).filters().enabled);
		assertExtras(true, read(json).filters().extras);
	}

	@Test
	@DisplayName("Switched off, rivers and glaciers are all that acts, and what was set is kept")
	void switchedOff() {
		Preset preset = Presets.makeFTFDefault();
		FilterSettings filters = preset.filters();
		filters.enable();
		filters.extras.rivers = true;
		filters.glaciers.on = true;
		filters.land.put("cold_dry", "pamir");
		preset.terrain().general.zones = new TerrainSettings.Zones(4000.0F, 600.0F, 200.0F, 150.0F, 0.3F, false, "moods");
		assertExtras(true, preset.acting().filters().extras);

		filters.enabled = false;
		Preset acting = read(write(preset)).acting();
		assertTrue(acting.filters().extras.rivers && acting.filters().glaciers.on);
		assertFalse(acting.filters().extras.gullies || acting.filters().extras.rockBeds || acting.filters().extras.biomes || acting.filters().extras.landFixes);
		assertTrue(acting.filters().land.isEmpty());
		assertEquals(null, acting.terrain().general.zones);

		Preset kept = read(write(preset));
		kept.filters().enable();
		assertExtras(true, kept.acting().filters().extras);
		assertEquals("pamir", kept.acting().filters().land.get("cold_dry"));
		assertEquals(4000.0F, kept.acting().terrain().general.zones.size());
	}

	@Test
	@DisplayName("Every extra is kept when a preset is saved and read, and when it is copied")
	void extrasRoundTrip() {
		for (int only = 0; only < 5; only++) {
			Preset preset = Presets.makeFTFDefault();
			preset.filters().extras = new FilterSettings.Extras(only == 0, only == 1, only == 2, only == 3, only == 4);
			for (FilterSettings.Extras kept : new FilterSettings.Extras[] {read(write(preset)).filters().extras, preset.copy().filters().extras}) {
				assertEquals(only == 0, kept.landFixes);
				assertEquals(only == 1, kept.rivers);
				assertEquals(only == 2, kept.gullies);
				assertEquals(only == 3, kept.rockBeds);
				assertEquals(only == 4, kept.biomes);
			}
		}
	}
}
