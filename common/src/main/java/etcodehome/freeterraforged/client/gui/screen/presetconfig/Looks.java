package etcodehome.freeterraforged.client.gui.screen.presetconfig;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.platform.ConfigUtil;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.RealLand;

/**
 * The presets of the Additional Filters page: named sets of filters, and the land that goes with them, for one kind of ground in one
 * climate or for any. Some come with the mod (ready-made looks and the real places of RealLand); those saved are files in
 * config/freeterraforged/looks. What the mod brings is hidden when it is deleted (looks/hidden.txt) and can be brought back.
 */
final class Looks {
   private static final Codec<Map<String, FilterSettings.StackEntry>> CODEC = Codec.unboundedMap(Codec.STRING, FilterSettings.StackEntry.CODEC);
   private static final Map<String, Map<String, FilterSettings.StackEntry>> BUILTIN = new LinkedHashMap<>();

   private Looks() {
   }

   private static FilterSettings.StackEntry e(double strength, double size, double shape, int level, double a, double b, boolean vary) {
      return new FilterSettings.StackEntry((float)strength, (float)size, (float)shape, "everywhere", level, (float)a, (float)b, vary);
   }

   private static void builtin(String name, Object... pairs) {
      Map<String, FilterSettings.StackEntry> look = new LinkedHashMap<>();

      for (int i = 0; i < pairs.length; i += 2) {
         look.put((String)pairs[i], (FilterSettings.StackEntry)pairs[i + 1]);
      }

      BUILTIN.put(name, look);
   }

   static {
      builtin("Alpine", "erosion", e(0.9, 0.6, 0.6, 1, 0.6, 0.4, false), "ridged_flows", e(0.5, 0.5, 0.2, 1, 0.5, 0.5, true), "talus", e(0.6, 0.6, 0.6, 1, 0.5, 0.5, false), "rocky_sharp", e(0.4, 0.4, 0.5, 0, 0.5, 0.5, false));
      builtin("Badlands mesas", "terrace_irregular", e(0.8, 0.45, 0.7, 1, 0.5, 0.6, true), "cliffs", e(0.4, 0.4, 0.6, 1, 0.5, 0.5, false), "thin_flows", e(0.6, 0.6, 0.2, 1, 0.6, 0.3, false), "strata", e(0.5, 0.3, 0.6, 0, 0.5, 0.5, false));
      builtin("Canyonlands", "canyon", e(0.7, 0.5, 0.6, 1, 0.5, 0.5, false), "rocky_layers", e(0.6, 0.5, 0.6, 0, 0.5, 0.5, false), "sediment_flows", e(0.5, 0.6, 0.8, 1, 0.5, 0.6, false));
      builtin("Dune sea", "smooth", e(0.5, 0.6, 0.5, 1, 0.5, 0.5, false), "dunes", e(0.9, 0.5, 0.6, 1, 0.5, 0.5, true), "wind", e(0.4, 0.5, 0.3, 1, 0.5, 0.5, false));
      builtin("Old rounded hills", "soft_flows", e(0.8, 0.6, 0.8, 1, 0.4, 0.7, false), "washed_off", e(0.6, 0.6, 0.4, 1, 0.5, 0.5, false), "fill_soft", e(0.5, 0.5, 0.5, 1, 0.5, 0.5, false));
      builtin("Karst spires", "ridged", e(0.8, 0.5, 0.7, 1, 0.5, 0.5, false), "cliffs", e(0.5, 0.3, 0.7, 1, 0.5, 0.6, true), "rocky_hard", e(0.4, 0.4, 0.5, 0, 0.5, 0.5, false));
      builtin("Stepped plateau", "rocky_plateaus", e(0.6, 0.5, 0.6, 1, 0.5, 0.5, true), "wide_flows", e(0.5, 0.5, 0.6, 1, 0.5, 0.6, false), "smooth_ridges", e(0.4, 0.5, 0.5, 1, 0.5, 0.5, false));
      builtin("Volcanic field", "crater", e(0.8, 0.4, 0.7, 1, 0.7, 0.5, false), "noise_ridged", e(0.4, 0.5, 0.4, 1, 0.5, 0.7, false), "rocky_wide", e(0.25, 0.4, 0.4, 1, 0.5, 0.5, false));
   }

   private static final Map<String, Map<String, FilterSettings.StackEntry>> REAL = new LinkedHashMap<>();

   /** A look fitted to measurements of a real region; key is climate_zone, as in "cold_dry_mountains". */
   private static void real(String key, String name, Object... pairs) {
      builtin(name, pairs);
      REAL.put(key, BUILTIN.get(name));
   }

   static Map<String, FilterSettings.StackEntry> real(String key) {
      return REAL.get(key);
   }

   static {
      // REAL-LOOKS
      real("cold_dry_mountains", "Real: Altai", "chipped", e(1.11, 0.36, 0.48, 2, 0.82, 0.58, false), "rocky_plateaus", e(0.58, 0.73, 0.46, 0, 0.34, 0.07, false), "sediment_flows", e(1.89, 0.61, 0.33, 1, 0.0, 1.0, false), "mud", e(0.56, 0.12, 0.91, 0, 0.35, 0.0, false));
      real("cold_wet_mountains", "Real: Southern Alps NZ", "curve", e(0.49, 0.14, 0.26, 2, 0.65, 0.43, false), "balloon", e(1.4, 0.73, 0.3, 1, 0.0, 0.65, false), "distortion", e(0.49, 0.41, 0.35, 0, 0.84, 0.41, false), "hydraulic", e(1.25, 0.09, 1.0, 1, 0.0, 0.44, false));
      real("temperate_dry_mountains", "Real: Sierra Nevada", "inflate", e(0.56, 0.33, 1.0, 1, 1.0, 0.59, false), "ledges", e(1.6, 0.19, 0.69, 0, 0.92, 0.97, false), "rocky_layers", e(0.31, 0.4, 0.27, 1, 0.99, 1.0, false), "terrace_irregular", e(0.43, 0.71, 0.63, 2, 0.22, 0.0, false));
      real("temperate_wet_mountains", "Real: European Alps", "smooth", e(0.34, 0.61, 0.06, 0, 0.91, 0.08, false), "rocky_wide", e(0.96, 0.95, 0.28, 1, 0.72, 0.0, false), "angle_break", e(0.81, 0.4, 0.53, 2, 0.06, 0.84, false), "streaks", e(1.17, 0.0, 0.57, 0, 0.5, 0.22, false), "soft_flows", e(1.55, 0.19, 0.82, 1, 0.08, 0.66, false));
      real("hot_dry_mountains", "Real: Grand Canyon", "balloon", e(1.18, 0.66, 0.0, 0, 0.33, 0.63, false), "inflate", e(0.17, 0.54, 0.58, 2, 0.93, 0.5, false), "cliffs", e(0.93, 0.34, 0.66, 0, 0.37, 0.98, false), "rocky", e(0.85, 0.1, 0.21, 1, 0.29, 0.52, false), "fill_soft", e(1.36, 0.03, 0.64, 1, 0.11, 0.47, false));
      real("hot_wet_mountains", "Real: Guilin karst", "rocky_hard", e(0.5, 0.39, 0.55, 1, 0.62, 0.47, false), "ridged_flows", e(2.36, 0.04, 0.96, 1, 0.62, 0.2, false), "thin_flows", e(1.13, 0.42, 0.24, 1, 0.9, 0.17, false));
      real("cold_dry_lowlands", "Real: Mongolian steppe", "distortion", e(0.6, 0.46, 0.0, 0, 0.59, 0.4, false), "chipped", e(0.26, 0.51, 0.72, 1, 0.51, 0.44, false), "dunes", e(0.38, 0.62, 0.89, 1, 0.15, 0.95, false), "rocky_plateaus", e(0.81, 0.42, 0.76, 0, 0.43, 0.64, false), "hydraulic_sediment", e(0.7, 0.67, 0.65, 1, 0.62, 0.07, false));
      real("cold_wet_lowlands", "Real: Scottish Highlands", "curve", e(0.17, 0.75, 0.04, 0, 0.02, 0.48, false), "balloon", e(0.87, 0.59, 0.96, 1, 0.88, 0.36, false), "distortion", e(0.64, 0.29, 0.19, 0, 0.4, 0.8, false), "rocky", e(0.23, 0.13, 0.0, 1, 0.0, 0.65, false), "mud", e(1.35, 0.59, 0.34, 1, 0.13, 0.76, false));
      real("temperate_dry_lowlands", "Real: Spanish Meseta", "chipped", e(0.41, 1.0, 0.46, 1, 0.85, 0.26, false), "cliffs", e(1.26, 0.08, 0.74, 0, 0.56, 0.84, false), "hydraulic", e(1.12, 0.66, 0.54, 1, 0.72, 1.0, false));
      real("temperate_wet_lowlands", "Real: Lake District", "distortion", e(1.16, 0.74, 0.39, 0, 0.55, 0.16, false), "rugged", e(0.82, 0.94, 0.42, 1, 0.69, 0.24, false), "cliffs", e(0.3, 0.39, 0.79, 1, 0.17, 0.17, false), "rocky", e(0.79, 0.47, 0.21, 1, 0.47, 0.72, false), "hydraulic_sediment", e(0.88, 0.63, 0.41, 1, 0.66, 0.94, false), "mud", e(0.78, 0.58, 0.67, 1, 0.9, 0.01, false));
      real("hot_dry_lowlands", "Real: Namib dunes", "dunes", e(0.1, 1.0, 0.05, 0, 0.33, 0.9, false), "terrace_simple", e(0.36, 0.06, 0.5, 2, 0.48, 0.17, false), "terrace_irregular", e(0.56, 0.7, 0.25, 0, 0.44, 0.0, false), "streaks", e(0.59, 0.83, 0.43, 1, 0.23, 0.63, false), "sediment_flows", e(1.21, 0.7, 0.0, 1, 0.9, 0.91, false), "erosion", e(1.55, 0.84, 0.57, 1, 0.25, 0.92, false));
      real("hot_wet_lowlands", "Real: Amazon lowland", "noise_billow", e(0.95, 0.84, 0.33, 0, 0.24, 0.0, false), "noise_perlin", e(0.21, 0.0, 0.56, 1, 0.96, 0.76, false), "angle_break", e(0.28, 0.69, 0.1, 1, 0.74, 0.68, false), "wind", e(0.71, 0.0, 0.41, 2, 0.68, 0.07, false), "hydraulic", e(0.54, 0.71, 0.78, 1, 0.21, 0.3, false), "thin_flows", e(1.47, 0.0, 0.69, 1, 0.98, 0.58, false));
   }

   private static Path folder() {
      return ConfigUtil.ftf("looks");
   }

   private static String clean(String name) {
      return name.replaceAll("[^A-Za-z0-9 _()-]", "").trim();
   }

   /** climate and zone: "" for any; land: a place of RealLand or "". */
   record Entry(String id, String name, String climate, String zone, String land, Map<String, FilterSettings.StackEntry> filters, Path file) {
      boolean fits(String climate, String zone) {
         return this.climate.equals(climate) && this.zone.equals(zone);
      }

      FilterSettings.Pick pick() {
         return new FilterSettings.Pick(this.name, true, this.land, this.filters);
      }
   }

   /** The ground, and the climate where there is one, the ready-made looks are made for. */
   private static final Map<String, String> GROUND = Map.of("Alpine", "cold_dry mountains", "Karst spires", "hot_wet mountains", "Volcanic field", "hot_wet mountains", "Badlands mesas", "hot_dry mountains",
      "Canyonlands", "hot_dry steep", "Stepped plateau", " flat", "Dune sea", "hot_dry lowlands", "Old rounded hills", " lowlands");
   private static List<Entry> known;
   /** What the last deleted preset was, for undo. */
   private static Entry deleted;
   private static String deletedText;

   private static Path hiddenFile() {
      return folder().resolve("hidden.txt");
   }

   private static Set<String> hidden() {
      try {
         return Files.exists(hiddenFile()) ? new LinkedHashSet<>(Files.readAllLines(hiddenFile())) : new LinkedHashSet<>();
      } catch (IOException e) {
         return new LinkedHashSet<>();
      }
   }

   private static void hide(String id, boolean hide) throws IOException {
      Set<String> hidden = hidden();
      if (hide ? hidden.add(id) : hidden.remove(id)) {
         Files.createDirectories(folder());
         Files.write(hiddenFile(), hidden);
      }
   }

   static int hiddenCount() {
      return hidden().size();
   }

   static void showHidden() throws IOException {
      Files.deleteIfExists(hiddenFile());
      known = null;
   }

   /** Saved ones first, by name, then the mod's own. */
   static List<Entry> all() {
      if (known != null) {
         return known;
      }
      List<Entry> saved = new ArrayList<>(), own = new ArrayList<>();
      Path folder = folder();
      if (Files.isDirectory(folder)) {
         try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.json")) {
            for (Path file : files) {
               try {
                  saved.add(read(file, true));
               } catch (IOException | RuntimeException e) {
                  FTFCommon.LOGGER.warn("Not a preset of terrain filters: {}", file.getFileName());
               }
            }
         } catch (IOException | RuntimeException e) {
            // an unreadable folder just means no saved presets are offered from it
         }
      }
      saved.sort(Comparator.comparing(Entry::name, String.CASE_INSENSITIVE_ORDER));
      for (RealLand.Known place : RealLand.known()) {
         own.add(new Entry("place:" + place.name(), place.title(), place.climate(), "mountains", place.name(), Map.of(), null));
      }
      BUILTIN.forEach((name, filters) -> {
         String made = GROUND.getOrDefault(name, " "), climate = made.substring(0, made.indexOf(' ')), zone = made.substring(made.indexOf(' ') + 1);
         for (Map.Entry<String, Map<String, FilterSettings.StackEntry>> real : REAL.entrySet()) {
            if (real.getValue() == filters) {
               int cut = real.getKey().lastIndexOf('_');
               climate = real.getKey().substring(0, cut);
               zone = real.getKey().substring(cut + 1);
            }
         }
         own.add(new Entry("look:" + name, name, climate, zone, "", filters, null));
      });
      Set<String> hidden = hidden();
      saved.addAll(own);
      saved.removeIf(e -> hidden.contains(e.id()));
      return known = saved;
   }

   private static Entry read(Path file, boolean ours) throws IOException {
      JsonElement json = JsonParser.parseString(Files.readString(file));
      String name = file.getFileName().toString();
      name = name.substring(0, name.length() - 5);
      String id = (ours ? "file:" : "old:") + name, climate = "", zone = "", land = "";
      JsonElement filters = json;
      if (json.isJsonObject() && json.getAsJsonObject().get("climate") != null && json.getAsJsonObject().get("climate").isJsonPrimitive()) {
         JsonObject o = json.getAsJsonObject();
         name = text(o, "name", name);
         climate = text(o, "climate", "");
         zone = text(o, "zone", "");
         land = text(o, "land", "");
         filters = o.has("filters") ? o.get("filters") : new JsonObject();
      }
      Map<String, FilterSettings.StackEntry> read = CODEC.parse(JsonOps.INSTANCE, filters).result().orElseThrow(() -> new IOException("not a preset: " + file.getFileName()));
      return new Entry(id, name, climate, zone, land, read, file);
   }

   private static String text(JsonObject o, String key, String fallback) {
      return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
   }

   /** Saves a preset for a kind of ground in a climate; one of that name there is written over. Without a name it gets the first free number. */
   static Entry save(String wanted, String climate, String zone, String title, String land, Map<String, FilterSettings.StackEntry> filters) throws IOException {
      Files.createDirectories(folder());
      String name = clean(wanted);
      for (int n = 1; name.isEmpty(); n++) {
         String free = "My preset " + n;
         name = all().stream().anyMatch(e -> e.fits(climate, zone) && e.name().equals(free)) ? "" : free;
      }
      JsonObject o = new JsonObject();
      o.addProperty("name", name);
      o.addProperty("climate", climate);
      o.addProperty("zone", zone);
      if (!land.isEmpty()) {
         o.addProperty("land", land);
      }
      o.add("filters", CODEC.encodeStart(JsonOps.INSTANCE, filters).result().orElseThrow(() -> new IOException("could not write the preset")));
      Path file = folder().resolve(clean(title + " - " + name) + ".json");
      Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(o));
      known = null;
      return read(file, true);
   }

   /** A saved preset's file goes; one that came with the mod is hidden. */
   static void delete(Entry entry) throws IOException {
      deleted = entry;
      deletedText = null;
      if (entry.id().startsWith("file:") && entry.file() != null) {
         deletedText = Files.readString(entry.file());
         Files.deleteIfExists(entry.file());
      } else {
         hide(entry.id(), true);
      }
      known = null;
   }

   static String deletedName() {
      return deleted == null ? null : deleted.name();
   }

   static void undelete() throws IOException {
      if (deleted == null) {
         return;
      }
      if (deletedText != null) {
         Files.createDirectories(folder());
         Files.writeString(deleted.file(), deletedText);
      } else {
         hide(deleted.id(), false);
      }
      deleted = null;
      known = null;
   }
}
