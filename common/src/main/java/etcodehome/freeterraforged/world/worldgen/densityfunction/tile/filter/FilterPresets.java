package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterParams.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;

/** The ready-made settings of every kind of filter, and what suits each climate and kind of ground. */
public final class FilterPresets {
   private FilterPresets() {
   }

   static Map<String, Float> preset(Object... pairs) {
      Map<String, Float> map = new LinkedHashMap<>();
      for (int i = 0; i < pairs.length; i += 2) {
         map.put((String)pairs[i], ((Number)pairs[i + 1]).floatValue());
      }

      return map;
   }

   static final Map<Kind, Map<String, Map<String, Float>>> PRESETS = new EnumMap<>(Kind.class);

   static {
      Map<String, Map<String, Float>> strata = new LinkedHashMap<>();
      strata.put("Sedimentary beds", preset("spacing", 10, "direction", 120, "tilt", 90, "width_min", 20, "width_max", 55, "rotation", 8, "iterations", 2, "octaves", 3, "lacunarity", 2.0, "gain", 0.5));
      strata.put("Tilted beds", preset("spacing", 14, "direction", 60, "tilt", 62, "width_min", 25, "width_max", 60, "rotation", 10, "iterations", 2, "octaves", 3, "lacunarity", 2.0, "gain", 0.5));
      strata.put("Folded rock", preset("spacing", 12, "direction", 200, "tilt", 75, "width_min", 20, "width_max", 50, "rotation", 45, "iterations", 3, "octaves", 3, "lacunarity", 1.8, "gain", 0.6));
      strata.put("Fine shale", preset("spacing", 4, "direction", 120, "tilt", 90, "width_min", 30, "width_max", 70, "rotation", 5, "iterations", 3, "octaves", 2, "lacunarity", 2.0, "gain", 0.5));
      strata.put("Massive benches", preset("spacing", 30, "direction", 120, "tilt", 90, "width_min", 50, "width_max", 90, "rotation", 4, "iterations", 1, "octaves", 2, "lacunarity", 2.5, "gain", 0.35));
      strata.put("Ground grooves", preset("spacing", 9, "direction", 35, "tilt", 0, "width_min", 15, "width_max", 45, "rotation", 20, "iterations", 2, "octaves", 3, "lacunarity", 2.0, "gain", 0.5));
      PRESETS.put(Kind.STRATA, strata);
      Map<String, Map<String, Float>> swirl = new LinkedHashMap<>();
      swirl.put("Giant spirals", preset("swirl_radius", 800, "turn", 540, "density", 35, "size_var", 30, "turn_var", 30, "reverse", 0, "pinch", 0, "falloff", 0));
      swirl.put("Few large", preset("swirl_radius", 420, "turn", 360, "density", 20, "size_var", 30, "turn_var", 30, "reverse", 0, "pinch", 0, "falloff", 1));
      swirl.put("Many small", preset("swirl_radius", 60, "turn", 290, "density", 90, "size_var", 60, "turn_var", 40, "reverse", 0, "pinch", 0, "falloff", 1));
      swirl.put("Gentle twist", preset("swirl_radius", 200, "turn", 110, "density", 50, "size_var", 45, "turn_var", 40, "reverse", 0, "pinch", 0, "falloff", 0));
      swirl.put("Both ways", preset("swirl_radius", 160, "turn", 320, "density", 70, "size_var", 50, "turn_var", 50, "reverse", 50, "pinch", 0, "falloff", 1));
      swirl.put("Whirlpools", preset("swirl_radius", 260, "turn", 540, "density", 45, "size_var", 40, "turn_var", 20, "reverse", 0, "pinch", -70, "falloff", 2));
      swirl.put("Tight knots", preset("swirl_radius", 90, "turn", 700, "density", 60, "size_var", 50, "turn_var", 30, "reverse", 30, "pinch", 40, "falloff", 2));
      PRESETS.put(Kind.SWIRL, swirl);
      Map<String, Map<String, Float>> simple = new LinkedHashMap<>();
      simple.put("Rice steps", preset("step", 6, "offset", 0, "steepness", 85, "type", 0, "rot_x", 0, "rot_y", 0));
      simple.put("Mesa benches", preset("step", 30, "offset", 60, "steepness", 90, "type", 0, "rot_x", 0, "rot_y", 0));
      simple.put("Soft shelves", preset("step", 18, "offset", 0, "steepness", 30, "type", 1, "rot_x", 0, "rot_y", 0));
      simple.put("Tilted shelves", preset("step", 20, "offset", 20, "steepness", 75, "type", 0, "rot_x", 12, "rot_y", 60));
      simple.put("Lipped ledges", preset("step", 14, "offset", 40, "steepness", 85, "type", 2, "rot_x", 0, "rot_y", 0));
      PRESETS.put(Kind.TERRACE_SIMPLE, simple);
      Map<String, Map<String, Float>> irregular = new LinkedHashMap<>();
      irregular.put("Broken benches", preset("step", 22, "steepness", 85, "irr_size", 120, "irr_scale", 80, "smooth_top", 50, "smooth_bottom", 50, "type", 0, "rot_x", 0, "rot_y", 0));
      irregular.put("Wandering shelves", preset("step", 12, "steepness", 70, "irr_size", 260, "irr_scale", 130, "smooth_top", 50, "smooth_bottom", 50, "type", 0, "rot_x", 0, "rot_y", 0));
      irregular.put("Worn steps", preset("step", 16, "steepness", 70, "irr_size", 90, "irr_scale", 60, "smooth_top", 95, "smooth_bottom", 20, "type", 1, "rot_x", 0, "rot_y", 0));
      irregular.put("Undercut", preset("step", 20, "steepness", 80, "irr_size", 140, "irr_scale", 70, "smooth_top", 10, "smooth_bottom", 95, "type", 2, "rot_x", 0, "rot_y", 0));
      irregular.put("Tilted and broken", preset("step", 18, "steepness", 80, "irr_size", 100, "irr_scale", 90, "smooth_top", 50, "smooth_bottom", 50, "type", 0, "rot_x", -10, "rot_y", 200));
      PRESETS.put(Kind.TERRACE_IRREGULAR, irregular);
      Map<String, Map<String, Float>> steep = new LinkedHashMap<>();
      steep.put("Cliff bands", preset("step", 14, "steepness", 90, "min_slope", 25, "irr_scale", 20, "type", 0, "rot_x", 0, "rot_y", 0));
      steep.put("Slope ledges", preset("step", 8, "steepness", 80, "min_slope", 12, "irr_scale", 40, "type", 2, "rot_x", 0, "rot_y", 0));
      steep.put("High walls", preset("step", 40, "steepness", 95, "min_slope", 30, "irr_scale", 10, "type", 0, "rot_x", 0, "rot_y", 0));
      steep.put("Tilted bands", preset("step", 16, "steepness", 85, "min_slope", 20, "irr_scale", 30, "type", 0, "rot_x", 14, "rot_y", 130));
      PRESETS.put(Kind.TERRACE_STEEP, steep);
      // generated: presets
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Half", preset("anchor", 0, "strength", 0.5));
         m.put("Nearly flat", preset("anchor", 0, "strength", 0.9));
         m.put("High plain", preset("anchor", 60, "strength", 0.8));
         PRESETS.put(Kind.FLATTEN, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Swollen hills", preset("top", 300, "exponent", 0.8, "floor", 0));
         m.put("Hollowed valleys", preset("top", 400, "exponent", 1.8, "floor", 0));
         m.put("Sharp peaks", preset("top", 620, "exponent", 2.6, "floor", 20));
         PRESETS.put(Kind.CURVE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Tableland", preset("height", 90, "kept", 0, "soft", 0));
         m.put("Rounded caps", preset("height", 120, "kept", 15, "soft", 10));
         m.put("Low shelf", preset("height", 30, "kept", 5, "soft", 4));
         PRESETS.put(Kind.CUTOFF, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Egg crate (Add)", preset("cell", 24, "height", 10, "distance", 1, "mode", 0, "falloff", 0));
         m.put("Hammered (Subtract)", preset("cell", 24, "height", 5, "distance", 1, "mode", 1, "falloff", 2));
         m.put("Basalt tiles (Center)", preset("cell", 30, "height", 10, "distance", 1, "mode", 2, "falloff", 2));
         PRESETS.put(Kind.VORONOI, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Mottled", preset("angle_start", 0, "direction", 0, "length", 0.2));
         m.put("Puffed crests", preset("angle_start", 4, "direction", 1, "length", 0.58));
         m.put("Jagged", preset("angle_start", 125, "direction", -1, "length", 1));
         m.put("Brushed streaks", preset("angle_start", 0, "direction", 0, "length", 1));
         PRESETS.put(Kind.ANGLE_BLUR, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Inflated", preset("direction", 1, "length", 3, "smooth", 0.1));
         m.put("Deflated", preset("direction", -1, "length", 12.76, "smooth", 0.1));
         m.put("Soft swell", preset("direction", 1, "length", 8, "smooth", 0.6));
         PRESETS.put(Kind.BALLOON, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine", preset("cell_size", 3));
         m.put("Medium", preset("cell_size", 10));
         m.put("Coarse", preset("cell_size", 25));
         PRESETS.put(Kind.BLOCKS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine", preset("cell_size", 3));
         m.put("Medium", preset("cell_size", 10));
         m.put("Coarse", preset("cell_size", 25));
         PRESETS.put(Kind.HEXAGONS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Single big impact", preset("spacing", 900, "radius_min", 0.76, "radius_max", 1, "depth_min", 30, "depth_max", 40, "edge_min", 0.29, "edge_max", 0.62, "ratio_min", 0.5, "ratio_max", 0.5, "rot_min", 0, "rot_max", 1, "inner", 1, "outer", 0.3, "probability", 0.5));
         m.put("Moon field", preset("spacing", 40, "radius_min", 0.6, "radius_max", 1, "depth_min", 2, "depth_max", 4, "edge_min", 0.3, "edge_max", 0.5, "ratio_min", 0.8, "ratio_max", 1, "rot_min", 0, "rot_max", 1, "inner", 1, "outer", 0.3, "probability", 0.9));
         m.put("Flat-floored basins", preset("spacing", 300, "radius_min", 0.7, "radius_max", 1, "depth_min", 12, "depth_max", 20, "edge_min", 0.3, "edge_max", 0.5, "ratio_min", 1, "ratio_max", 1, "rot_min", 0, "rot_max", 0, "inner", 0.4, "outer", 0.4, "probability", 0.6));
         m.put("Rimless pits", preset("spacing", 70, "radius_min", 0.5, "radius_max", 0.9, "depth_min", 8, "depth_max", 14, "edge_min", 0, "edge_max", 0, "ratio_min", 1, "ratio_max", 1, "rot_min", 0, "rot_max", 0, "inner", 1, "outer", 0.1, "probability", 0.6));
         PRESETS.put(Kind.CRATER, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Light", preset("length", 24));
         m.put("Medium", preset("length", 50));
         m.put("Strong", preset("length", 80));
         PRESETS.put(Kind.DEFLATE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Light", preset("length", 24));
         m.put("Medium", preset("length", 50));
         m.put("Strong", preset("length", 80));
         PRESETS.put(Kind.INFLATE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Melt fine grain", preset("deviation", 5, "threshold", 0.1, "radius", 2));
         m.put("Strong", preset("deviation", 5, "threshold", 0.56, "radius", 2));
         m.put("Only tiny noise", preset("deviation", 2, "threshold", 0.1, "radius", 1));
         PRESETS.put(Kind.DENOISE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Scrambled", preset("length", 30, "scale", 6, "octaves", 3));
         m.put("Frayed edges", preset("length", 30, "scale", 13, "octaves", 5));
         m.put("Fine wobble", preset("length", 30, "scale", 30, "octaves", 3));
         PRESETS.put(Kind.DISTORTION, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Painterly", preset("kernel", 4, "passes", 1, "sharpness", 8, "hardness", 0.1));
         m.put("Crisp facets", preset("kernel", 5, "passes", 2, "sharpness", 15, "hardness", 1));
         m.put("Light", preset("kernel", 2, "passes", 1, "sharpness", 6, "hardness", 0.3));
         PRESETS.put(Kind.KUWAHARA, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Sharpen crests", preset("strength", 100, "min_count", 3, "max_count", 7, "min_angle", 0, "max_angle", 90));
         m.put("Steep slopes only", preset("strength", 150, "min_count", 0, "max_count", 8, "min_angle", 20.76, "max_angle", 53.49));
         m.put("Light", preset("strength", 50, "min_count", 1, "max_count", 3, "min_angle", 0, "max_angle", 90));
         PRESETS.put(Kind.RIDGED, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Rough rock", preset("angle", 0, "length", 20));
         m.put("Mountain massif", preset("angle", 0, "length", 100));
         m.put("Diagonal grain", preset("angle", 45, "length", 40));
         PRESETS.put(Kind.RUGGED, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Rubble shards", preset("grid", 60, "height", 3, "layers", 7, "layer_min", 1, "layer_max", 3, "size_min", 0.5, "size_max", 1, "offset", 1, "value_min", 0.5, "value_max", 1, "density", 0.5, "shape", 2));
         m.put("Hummocks", preset("grid", 24, "height", 5, "layers", 2, "layer_min", 1, "layer_max", 2, "size_min", 0.6, "size_max", 1, "offset", 1, "value_min", 0.5, "value_max", 1, "density", 0.8, "shape", 1));
         m.put("Discs", preset("grid", 33, "height", 4, "layers", 7, "layer_min", 1, "layer_max", 3, "size_min", 0.5, "size_max", 1, "offset", 1, "value_min", 0.5, "value_max", 1, "density", 0.5, "shape", 3));
         m.put("Kettle holes", preset("grid", 40, "height", 8, "layers", 1, "layer_min", 1, "layer_max", 1, "size_min", 0.5, "size_max", 1, "offset", 1, "value_min", 0.6, "value_max", 1, "density", 0.6, "shape", 4));
         PRESETS.put(Kind.SCATTER, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Beach and bluff", preset("sea_offset", 0, "land_length", 12, "land_curve", 4, "water_length", 0, "water_curve", 3, "noise", 0.3, "noise_scale", 80));
         m.put("Wide gentle coast", preset("sea_offset", 0, "land_length", 40, "land_curve", 9.96, "water_length", 8, "water_curve", 3, "noise", 0.3, "noise_scale", 120));
         m.put("Shallow shelf", preset("sea_offset", 0, "land_length", 6, "land_curve", 2, "water_length", 16, "water_curve", 5, "noise", 0.2, "noise_scale", 80));
         PRESETS.put(Kind.SHORE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Clean erosion noise", preset("strength", 1, "radius", 4));
         m.put("Light", preset("strength", 0.5, "radius", 1));
         m.put("Heavy", preset("strength", 1, "radius", 10));
         PRESETS.put(Kind.SMOOTH, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Soften small ridges", preset("length", 2.5));
         m.put("Round tops", preset("length", 5));
         m.put("Melt", preset("length", 10));
         PRESETS.put(Kind.SMOOTH_RIDGES, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Remove all spikes", preset("strength", 1, "threshold", 0, "threshold_smooth", 0, "median", 0, "radius", 1));
         m.put("Keep small grain", preset("strength", 1, "threshold", 2, "threshold_smooth", 2, "median", 0, "radius", 2));
         m.put("Median clean", preset("strength", 1, "threshold", 0.5, "threshold_smooth", 0.5, "median", 1, "radius", 1));
         PRESETS.put(Kind.SPIKE_REMOVAL, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Pinched ridges", preset("length", 60, "rotation", 145));
         m.put("Broken blocks", preset("length", 100, "rotation", 145));
         m.put("Fine folds", preset("length", 25, "rotation", 0));
         PRESETS.put(Kind.SQUEEZE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Rain washed", preset("rotation", 0, "length", 50, "coarse", 0.5));
         m.put("Deeply worn", preset("rotation", 0, "length", 100, "coarse", 1));
         m.put("Smooth melt", preset("rotation", 0, "length", 60, "coarse", 0));
         PRESETS.put(Kind.WASHED_OFF, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Subtle (WC example 1)", preset("length", 1, "strength", 0.4, "threshold", 1));
         m.put("Craggy (WC example 2)", preset("length", 0.5, "strength", 0.4, "threshold", 0.2));
         m.put("Broad canyons", preset("length", 10, "strength", 0.6, "threshold", 0.6));
         m.put("Slot canyons", preset("length", 2, "strength", 0.9, "threshold", 0.4));
         PRESETS.put(Kind.CANYON, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine chips", preset("angle", -45, "length", 50));
         m.put("Long streaky chips", preset("angle", -45, "length", 100));
         m.put("Cross chips", preset("angle", 30, "length", 70));
         PRESETS.put(Kind.CHIPPED, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Shelves and walls", preset("strength", 1, "threshold", 6, "smoothing", 0, "radius", 4));
         m.put("Steepest parts only", preset("strength", 1, "threshold", 5.6, "smoothing", 0, "radius", 2));
         m.put("Cliffs everywhere", preset("strength", 1, "threshold", 2, "smoothing", 0, "radius", 4));
         m.put("Soft cliffs", preset("strength", 0.8, "threshold", 6, "smoothing", 0.6, "radius", 5));
         PRESETS.put(Kind.CLIFFS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Wind-pushed field (WC 1)", preset("scale", 1, "height", 1, "height_offset", 0, "spawn", 0.3, "octaves", 2, "push", 0.7, "pinch", 0, "linearity", 0.4, "direction", 0, "wind_length", 0.5, "smoothing", 0));
         m.put("Big round dunes (WC 2)", preset("scale", 1.35, "height", 1, "height_offset", 0, "spawn", 0.29, "octaves", 1, "push", 0.34, "pinch", 0, "linearity", 0.4, "direction", 0, "wind_length", 0.5, "smoothing", 0));
         m.put("Sand sea", preset("scale", 2.2, "height", 2.2, "height_offset", 0, "spawn", 0.4, "octaves", 2, "push", 0.8, "pinch", 0.3, "linearity", 0.3, "direction", 30, "wind_length", 0.3, "smoothing", 0.5));
         m.put("Star dunes", preset("scale", 1.5, "height", 1.8, "height_offset", 0, "spawn", 0.5, "octaves", 2, "push", 0.5, "pinch", 0.5, "linearity", 1, "direction", 90, "wind_length", 1, "smoothing", 0.3));
         PRESETS.put(Kind.DUNES, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Rough outcrops (WC 1)", preset("fine", 0, "rough", 100, "min_count", 0, "max_count", 9, "min_angle", 25, "max_angle", 50));
         m.put("Rock bands on steep ground (WC 2)", preset("fine", 300, "rough", 100, "min_count", 0, "max_count", 9, "min_angle", 30, "max_angle", 55));
         m.put("Fine crumbly rock (WC 3)", preset("fine", 300, "rough", 8.78, "min_count", 2.6, "max_count", 4.6, "min_angle", 16.8, "max_angle", 51.5));
         PRESETS.put(Kind.ROCKY_CLIFFS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Hard rock (WC)", preset("strength", 100, "min_count", 3, "max_count", 7, "min_angle", 0, "max_angle", 90));
         m.put("Steep faces only", preset("strength", 140, "min_count", 2, "max_count", 8, "min_angle", 25, "max_angle", 70));
         m.put("Light", preset("strength", 50, "min_count", 1, "max_count", 4, "min_angle", 0, "max_angle", 90));
         PRESETS.put(Kind.ROCKY_HARD, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Soft wide lumps (WC 1)", preset("strength", 10, "min_count", 2, "max_count", 4, "min_angle", 0, "max_angle", 90));
         m.put("Steep ground only (WC 2)", preset("strength", 2.96, "min_count", 0, "max_count", 8, "min_angle", 34, "max_angle", 90));
         m.put("Bold slabs", preset("strength", 8, "min_count", 4, "max_count", 8, "min_angle", 10, "max_angle", 90));
         PRESETS.put(Kind.ROCKY_WIDE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine sandstone (WC 1)", preset("angle", 0.65, "angle_change", 0));
         m.put("Terraced canyon (WC 2)", preset("angle", 0.65, "angle_change", -0.37));
         m.put("Fine laminated (WC 3)", preset("angle", 0.65, "angle_change", -0.42));
         m.put("Pushed-out ledges", preset("angle", 0.5, "angle_change", 0.5));
         PRESETS.put(Kind.ROCKY_LAYERS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Mesas and steps (WC 1)", preset("length", 75, "samples", 0.5));
         m.put("Popcorn plateaus (WC 2)", preset("length", 100, "samples", 0.16));
         m.put("Big tablelands", preset("length", 90, "samples", 0.9));
         PRESETS.put(Kind.ROCKY_PLATEAUS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Scattered nubs (WC 1)", preset("sharpness", 4, "strength", 10));
         m.put("Jagged faces (WC 2)", preset("sharpness", 5, "strength", 23.55));
         m.put("Strong", preset("sharpness", 5, "strength", 60));
         PRESETS.put(Kind.ROCKY_SHARP, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine ledges", preset("thickness", 5, "sharp", 80, "lean", 50, "warp", 50));
         m.put("Big ledges", preset("thickness", 20, "sharp", 90, "lean", 50, "warp", 50));
         m.put("Dipping ledges", preset("thickness", 10, "sharp", 85, "lean", 85, "warp", 70));
         PRESETS.put(Kind.LEDGES, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Faceted texture (WC 1)", preset("angle_start", 0, "angle_change", 0, "length_mod", 1, "direction", 0, "length", 0.2));
         m.put("Drift blades (WC 2)", preset("angle_start", 0, "angle_change", 0, "length_mod", 1.5, "direction", 0, "length", 1));
         m.put("Rolled lips (WC 3)", preset("angle_start", 0, "angle_change", 180, "length_mod", 1, "direction", 0, "length", 1));
         m.put("Knife ridges (WC 4)", preset("angle_start", 0, "angle_change", 0, "length_mod", 1.5, "direction", 1, "length", 0.03));
         PRESETS.put(Kind.ANGLE_BREAK, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Scree aprons (WC 1)", preset("length", 50, "max_height", 400, "angle", 30));
         m.put("Gentle ramps (WC 2)", preset("length", 10, "max_height", 400, "angle", 8));
         m.put("Steep rubble", preset("length", 40, "max_height", 400, "angle", 40));
         PRESETS.put(Kind.TALUS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Drifts with sheltered lee (WC 1)", preset("length", 80, "block", 1, "direction", 235));
         m.put("Blanketed (WC 2)", preset("length", 80, "block", 0, "direction", 235));
         m.put("Light breeze", preset("length", 25, "block", 0.5, "direction", 270));
         PRESETS.put(Kind.WIND, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Default (WC)", preset("length", 80, "direction", 120));
         m.put("Short", preset("length", 25, "direction", 120));
         m.put("Cross grain", preset("length", 60, "direction", 30));
         PRESETS.put(Kind.STREAKS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Dusting", preset("length", 30));
         m.put("Filled basins (WC)", preset("length", 100));
         m.put("Half filled", preset("length", 60));
         PRESETS.put(Kind.FILL_SOFT, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Mud plain (WC)", preset("length", 100, "quality", 16));
         m.put("Thin mud", preset("length", 30, "quality", 8));
         m.put("Medium", preset("length", 60, "quality", 12));
         PRESETS.put(Kind.MUD, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_BILLOW, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_GABOR, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_PERLIN, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_PHASOR, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_RIDGED, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_SIMPLEX, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_VALUE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_VORONOI, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_WAVE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Add rolling", preset("operation", 1, "amplitude", 20, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 3, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Add fine texture (WC)", preset("operation", 0, "amplitude", 4, "multiply", 1, "length", 10, "frequency", 15, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Distortion (WC)", preset("operation", 4, "amplitude", 20, "multiply", 1, "length", 12, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Multiply (WC)", preset("operation", 3, "amplitude", 20, "multiply", 0.6, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 8, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         m.put("Warped", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 4, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 1, "octaves", 5, "lacunarity", 2, "gain", 0.5, "warp_mode", 1, "warp_octaves", 3, "warp_amp", 0.6, "warp_freq", 1));
         m.put("Ridged fractal", preset("operation", 1, "amplitude", 24, "multiply", 1, "length", 10, "frequency", 3, "rotation", 0, "offset_x", 0, "offset_z", 0, "fractal", 2, "octaves", 6, "lacunarity", 2, "gain", 0.5, "warp_mode", 0, "warp_octaves", 3, "warp_amp", 0.3, "warp_freq", 1));
         PRESETS.put(Kind.NOISE_WHITE, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Gullied massif (WC 1)", preset("iterations", 130, "viscosity", 0.65, "irregularity", 1, "evaporation", 12, "surface_erosion", 0.5, "rain", 0.5, "sediment_deposit", 0.5, "sediment_fill", 0.5, "thermal_speed", 0.3));
         m.put("Soft grainy (WC 2)", preset("iterations", 120.72, "viscosity", 0.19, "irregularity", 1, "evaporation", 8.83, "surface_erosion", 0.3, "rain", 0.5, "sediment_deposit", 0.6, "sediment_fill", 0.6, "thermal_speed", 0.5));
         m.put("Deep valleys", preset("iterations", 260, "viscosity", 0.8, "irregularity", 0.6, "evaporation", 6, "surface_erosion", 0.9, "rain", 0.8, "sediment_deposit", 0.4, "sediment_fill", 0.5, "thermal_speed", 0.3));
         PRESETS.put(Kind.HYDRAULIC, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Feathered rills (WC 1)", preset("iterations", 10, "viscosity", 1, "evaporation", 0, "rain", 0.4, "smoothness", 1, "flow_cutoff", 0.69, "depth", 0.5, "erosion", 1, "sediment", 1));
         m.put("Craggy (WC 2)", preset("iterations", 15, "viscosity", 1, "evaporation", 1, "rain", 0.4, "smoothness", 0, "flow_cutoff", 0.8, "depth", 0.5, "erosion", 1, "sediment", 1));
         m.put("Knife ridges", preset("iterations", 30, "viscosity", 1, "evaporation", 0, "rain", 0.7, "smoothness", 0.5, "flow_cutoff", 0.4, "depth", 0.9, "erosion", 1.4, "sediment", 0.6));
         PRESETS.put(Kind.RIDGED_FLOWS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Branching rills (WC 1)", preset("depth", 25, "max_length", 150, "precision", 170, "sediment", 0));
         m.put("Starburst flows (WC 2)", preset("depth", 9.05, "max_length", 150, "precision", 250, "sediment", 0));
         m.put("Deeply etched (WC 3)", preset("depth", 2, "max_length", 150, "precision", 250, "sediment", 0));
         m.put("Soft with sediment", preset("depth", 30, "max_length", 200, "precision", 120, "sediment", 0.6));
         PRESETS.put(Kind.SOFT_FLOWS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Fine rock (WC 1)", preset("strength", 1, "sign", 0, "step_size", 1, "sample_size", 0.12, "depth", 0));
         m.put("Cracked plateaus (WC 2)", preset("strength", 1, "sign", 1, "step_size", 0.74, "sample_size", 0.05, "depth", 0.61));
         m.put("Blocky massif (WC 4)", preset("strength", 1, "sign", 1, "step_size", 0.51, "sample_size", 0.02, "depth", 1));
         PRESETS.put(Kind.ROCKY, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Crisp ridges, smooth aprons (WC 1)", preset("iterations", 300, "max_erosion", 1, "surface_erosion", 7.99, "rain", 0.5, "thermal_strength", 0.5, "thermal_slope", 34, "layer_strength", 0.7));
         m.put("Buried in sediment (WC 2)", preset("iterations", 50, "max_erosion", 1, "surface_erosion", 4.29, "rain", 0.8, "thermal_strength", 0.8, "thermal_slope", 28, "layer_strength", 0.4));
         m.put("Strong carving (WC 3)", preset("iterations", 137.79, "max_erosion", 1, "surface_erosion", 10, "rain", 0.6, "thermal_strength", 0.4, "thermal_slope", 38, "layer_strength", 0.7));
         PRESETS.put(Kind.HYDRAULIC_SEDIMENT, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Moderate (WC 1)", preset("rain", 0.1, "peaks", 1, "initial_water", 0.5, "friction", 0.5, "shape_protection", 0, "transport", 1, "downcutting", 0.3, "sediment_loss", 0.1, "smoothing", 0.5, "deposition", 1));
         m.put("Smooth basins, crisp peaks (WC 2)", preset("rain", 0.1, "peaks", 3, "initial_water", 0.7, "friction", 0.4, "shape_protection", 0, "transport", 1.2, "downcutting", 0.4, "sediment_loss", 0.1, "smoothing", 0.7, "deposition", 1));
         m.put("Heavy sediment (WC 3)", preset("rain", 0.3, "peaks", 2, "initial_water", 0.6, "friction", 0.5, "shape_protection", 0, "transport", 1.4, "downcutting", 0.3, "sediment_loss", 0.05, "smoothing", 0.6, "deposition", 1.3));
         PRESETS.put(Kind.SEDIMENT_FLOWS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Combed flutes (WC 1)", preset("rain", 1, "acceleration", 0.5, "density", 0.5, "friction", 0.3, "initial_water", 0.5, "max_length", 100, "evaporation", 0.2, "transport", 1, "erosion_mult", 1, "deposition_mult", 1));
         m.put("Soft streaks (WC 2)", preset("rain", 0.5, "acceleration", 1, "density", 0.5, "friction", 0.3, "initial_water", 0.4, "max_length", 100, "evaporation", 0.3, "transport", 1, "erosion_mult", 0.7, "deposition_mult", 1.2));
         m.put("Big ravines (WC 3)", preset("rain", 0.5, "acceleration", 0.5, "density", 0.6, "friction", 0.3, "initial_water", 0.8, "max_length", 200, "evaporation", 0.1, "transport", 1.2, "erosion_mult", 1.2, "deposition_mult", 1));
         PRESETS.put(Kind.THIN_FLOWS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Broad channels", preset("rain", 0.5, "inertia", 0.2, "initial_water", 0.5, "transport", 1, "sediment_loss", 0.1, "erosion_mult", 1, "deposition_mult", 1));
         m.put("Wide wash", preset("rain", 0.4, "inertia", 0.4, "initial_water", 0.7, "transport", 1.4, "sediment_loss", 0.05, "erosion_mult", 0.8, "deposition_mult", 1.3));
         m.put("Strong", preset("rain", 0.8, "inertia", 0.2, "initial_water", 0.8, "transport", 1.2, "sediment_loss", 0.1, "erosion_mult", 1.5, "deposition_mult", 1));
         PRESETS.put(Kind.WIDE_FLOWS, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Default (WC)", preset("duration", 10, "valley_scale", 1000, "downcutting", 0.4, "hierarchy", 0.85, "meandering", 0.6, "detail", 0.25, "fill_share", 0.9, "ageing", 0.2));
         m.put("Deep main valleys", preset("duration", 30, "valley_scale", 2000, "downcutting", 0.7, "hierarchy", 1, "meandering", 0.4, "detail", 0.15, "fill_share", 0.8, "ageing", 0.1));
         m.put("Old worn land", preset("duration", 20, "valley_scale", 1500, "downcutting", 0.3, "hierarchy", 0.6, "meandering", 0.7, "detail", 0.2, "fill_share", 0.9, "ageing", 0.8));
         m.put("Fine gullies", preset("duration", 8, "valley_scale", 400, "downcutting", 0.5, "hierarchy", 0.5, "meandering", 0.5, "detail", 0.8, "fill_share", 0.7, "ageing", 0.1));
         PRESETS.put(Kind.EROSION, m);
      }
      {
         Map<String, Map<String, Float>> m = new LinkedHashMap<>();
         m.put("Raise 20", preset("mode", 0, "offset", 20));
         m.put("Lower 15", preset("mode", 0, "offset", -15));
         m.put("Set to sea +40", preset("mode", 1, "offset", 40));
         PRESETS.put(Kind.ADD_SET, m);
      }
   }

   /** Ready-made settings for a filter, by name; "size", "shape", "a" and "b" stand for the shared sliders, any other name for one of the filter's own. */
   public static Map<String, Map<String, Float>> presets(Kind kind) {
      Map<String, Map<String, Float>> own = PRESETS.getOrDefault(kind, Map.of());
      Map<String, Map<String, Float>> real = REAL_PRESETS.get(kind);
      if (real == null || real.isEmpty()) {
         return own;
      }

      Map<String, Map<String, Float>> all = new LinkedHashMap<>(own);
      all.putAll(real);
      return all;
   }

   /**
    * Erosion settings fitted to real places, one set per climate and zone (see ErosionFit): for each biome, 4 real
    * landscapes (31 km windows of 30 m elevation data) were measured, and each erosion filter's strength, level and
    * own settings searched for the values that bring the game's land closest to them. Key "cold_wet_mountains/hydraulic";
    * value {strength, level, ids..., values...} packed as an Object[]: Float, Integer, String[], float[].
    */
   static final Map<String, Object[]> BIOME_EROSION = new HashMap<>();
   /** The same fits offered as presets in each erosion filter's preset list ("Real: Cold wet mountains"). */
   static final Map<Kind, Map<String, Map<String, Float>>> REAL_PRESETS = new EnumMap<>(Kind.class);

   static void biome(String key, float strength, int level, String[] ids, float[] values) {
      BIOME_EROSION.put(key, new Object[]{strength, level, ids, values});
   }

   static {
      // BEGIN BIOME EROSION
      biome("cold_dry_lowlands/erosion", 1.460F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 1.9860F, 1.2210F, 112.3740F, 0.4510F, 1.0000F, 0.1700F, 1627.0350F}); // fit 11.92 (no erosion 23.87)
      biome("cold_dry_lowlands/hydraulic", 1.854F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{21.6350F, 0.2860F, 633.8280F, 0.6940F, 0.6700F, 0.0000F, 1.9160F, 0.3000F, 0.8700F}); // fit 17.44 (no erosion 23.87)
      biome("cold_dry_lowlands/ridged_flows", 1.860F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{3.0000F, 1.0000F, 1.7690F, 0.2640F, 70.8250F, 0.4490F, 0.3910F, 0.8110F, 0.3040F}); // fit 5.01 (no erosion 23.87)
      biome("cold_dry_lowlands/rocky", 1.296F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{0.5260F, 0.0400F, 1.0000F, 1.0000F, 3.0000F}); // fit 11.08 (no erosion 23.87)
      biome("cold_dry_lowlands/soft_flows", 1.459F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{5.0290F, 1200.0000F, 300.0000F, 0.1260F}); // fit 12.16 (no erosion 23.87)
      biome("cold_dry_lowlands/hydraulic_sediment", 1.991F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{499.6700F, 1.0000F, 1.6250F, 0.8890F, 8.6990F, 60.0000F, 0.7510F}); // fit 11.19 (no erosion 23.87)
      biome("cold_dry_lowlands/sediment_flows", 2.027F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.6320F, 2.1980F, 0.4340F, 0.4990F, 2.7280F, 0.2560F, 0.8450F, 0.0000F, 0.2520F, 1.1640F}); // fit 17.63 (no erosion 23.87)
      biome("cold_dry_lowlands/thin_flows", 1.701F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.2900F, 0.7650F, 0.9960F, 3.8500F, 0.0000F, 0.5950F, 0.9150F, 427.4080F, 0.3560F, 0.1230F}); // fit 8.98 (no erosion 23.87)
      biome("cold_dry_lowlands/wide_flows", 2.824F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.3430F, 2.6160F, 0.7340F, 0.9890F, 0.6780F, 0.4110F, 1.6400F}); // fit 18.28 (no erosion 23.87)
      biome("cold_dry_mountains/erosion", 2.367F, 2, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 0.4440F, 3.0000F, 190.3580F, 0.4360F, 0.2820F, 0.2330F, 519.3620F}); // fit 5.84 (no erosion 27.66)
      biome("cold_dry_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{27.7110F, 0.3040F, 733.7530F, 0.1450F, 0.0840F, 0.0720F, 2.7040F, 0.0940F, 0.4770F}); // fit 5.27 (no erosion 27.66)
      biome("cold_dry_mountains/ridged_flows", 2.208F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{2.1610F, 1.6560F, 0.0000F, 0.6640F, 1.0000F, 0.4950F, 0.1900F, 0.1890F, 1.0000F}); // fit 4.04 (no erosion 27.66)
      biome("cold_dry_mountains/rocky", 1.455F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{0.9800F, 0.0400F, 1.0000F, 1.0000F, 2.1780F}); // fit 5.66 (no erosion 27.66)
      biome("cold_dry_mountains/soft_flows", 2.550F, 2, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{0.2500F, 1077.0880F, 300.0000F, 0.3300F}); // fit 7.04 (no erosion 27.66)
      biome("cold_dry_mountains/hydraulic_sediment", 1.182F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{213.9700F, 0.9080F, 1.9760F, 0.3300F, 8.3440F, 57.7830F, 0.4880F}); // fit 9.68 (no erosion 27.66)
      biome("cold_dry_mountains/sediment_flows", 2.529F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.1760F, 1.7970F, 0.4110F, 0.0000F, 3.6440F, 0.5080F, 0.7240F, 0.0000F, 0.0060F, 1.5560F}); // fit 4.74 (no erosion 27.66)
      biome("cold_dry_mountains/thin_flows", 1.357F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.4020F, 0.1450F, 4.5550F, 0.6150F, 0.5600F, 0.4800F, 456.8300F, 0.0000F, 1.4530F}); // fit 7.38 (no erosion 27.66)
      biome("cold_dry_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.6730F, 6.0000F, 1.0000F, 0.7470F, 0.5070F, 1.0000F, 0.0730F}); // fit 6.62 (no erosion 27.66)
      biome("cold_wet_lowlands/erosion", 1.878F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 1.5630F, 0.8030F, 117.4930F, 0.2900F, 1.0000F, 0.2970F, 1365.5300F}); // fit 4.73 (no erosion 14.42)
      biome("cold_wet_lowlands/hydraulic", 2.224F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{28.8680F, 0.3890F, 532.3700F, 0.6940F, 0.7350F, 0.0220F, 1.9160F, 0.3000F, 0.6730F}); // fit 8.23 (no erosion 14.42)
      biome("cold_wet_lowlands/ridged_flows", 2.590F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.1530F, 1.8310F, 0.0150F, 214.6050F, 0.2950F, 0.2270F, 0.7940F, 0.5580F}); // fit 2.96 (no erosion 14.42)
      biome("cold_wet_lowlands/rocky", 1.379F, 0, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{1.2840F, 0.0510F, 1.0000F, 0.2160F, 2.6550F}); // fit 5.23 (no erosion 14.42)
      biome("cold_wet_lowlands/soft_flows", 2.575F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{6.9040F, 976.3740F, 192.3790F, 0.2950F}); // fit 8.85 (no erosion 14.42)
      biome("cold_wet_lowlands/hydraulic_sediment", 2.139F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{9.8770F, 0.4310F, 1.3280F, 0.3860F, 2.8550F, 51.8380F, 0.6870F}); // fit 5.77 (no erosion 14.42)
      biome("cold_wet_lowlands/sediment_flows", 2.746F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.6320F, 2.3010F, 0.5640F, 0.9800F, 1.2900F, 0.2560F, 0.4980F, 0.1940F, 0.2520F, 1.7930F}); // fit 8.22 (no erosion 14.42)
      biome("cold_wet_lowlands/thin_flows", 1.522F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.5710F, 0.2590F, 5.6600F, 0.8700F, 0.3250F, 0.4490F, 660.8450F, 0.0090F, 1.9250F}); // fit 3.00 (no erosion 14.42)
      biome("cold_wet_lowlands/wide_flows", 3.000F, 2, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{1.8450F, 6.0000F, 0.0000F, 1.0000F, 0.6500F, 0.7540F, 1.4950F}); // fit 9.12 (no erosion 14.42)
      biome("cold_wet_mountains/erosion", 2.744F, 2, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 0.9160F, 2.3990F, 168.1500F, 0.4360F, 0.6640F, 0.1840F, 212.3630F}); // fit 11.77 (no erosion 44.21)
      biome("cold_wet_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{25.6140F, 0.3040F, 1200.0000F, 0.1450F, 0.0840F, 0.0550F, 2.9400F, 0.0000F, 0.4720F}); // fit 19.33 (no erosion 44.21)
      biome("cold_wet_mountains/ridged_flows", 2.858F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.8480F, 2.2540F, 0.0150F, 217.3190F, 0.2950F, 0.2270F, 0.7940F, 0.4130F}); // fit 5.33 (no erosion 44.21)
      biome("cold_wet_mountains/rocky", 1.867F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{3.0000F, 0.5720F, 0.0000F, 1.0000F, 2.3740F}); // fit 16.99 (no erosion 44.21)
      biome("cold_wet_mountains/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{0.2500F, 717.1090F, 182.4560F, 0.3470F}); // fit 16.12 (no erosion 44.21)
      biome("cold_wet_mountains/hydraulic_sediment", 1.672F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{403.2810F, 0.5630F, 1.7650F, 0.4620F, 18.0050F, 60.0000F, 0.2560F}); // fit 14.27 (no erosion 44.21)
      biome("cold_wet_mountains/sediment_flows", 3.000F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.2480F, 2.9490F, 0.5000F, 0.2530F, 1.1290F, 0.7340F, 0.6970F, 0.0000F, 0.0000F, 1.3350F}); // fit 17.14 (no erosion 44.21)
      biome("cold_wet_mountains/thin_flows", 2.624F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.6840F, 0.6090F, 2.6180F, 0.9500F, 0.7130F, 0.6590F, 859.0320F, 0.5580F, 0.3590F}); // fit 11.09 (no erosion 44.21)
      biome("cold_wet_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.8850F, 6.0000F, 1.0000F, 0.7470F, 0.7770F, 1.0000F, 0.0000F}); // fit 16.61 (no erosion 44.21)
      biome("hot_dry_lowlands/erosion", 1.654F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 1.5190F, 1.2210F, 117.4930F, 0.4510F, 1.0000F, 0.1970F, 1627.0350F}); // fit 19.34 (no erosion 35.49)
      biome("hot_dry_lowlands/hydraulic", 2.224F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{28.8680F, 0.1900F, 532.3700F, 0.6460F, 0.7350F, 0.0000F, 1.9160F, 0.3000F, 0.6980F}); // fit 26.80 (no erosion 35.49)
      biome("hot_dry_lowlands/ridged_flows", 1.947F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{3.0000F, 1.3800F, 1.7690F, 0.2640F, 48.1440F, 0.4490F, 0.3910F, 0.8110F, 0.4490F}); // fit 7.88 (no erosion 35.49)
      biome("hot_dry_lowlands/rocky", 1.455F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{0.8200F, 0.1320F, 1.0000F, 1.0000F, 2.5740F}); // fit 17.71 (no erosion 35.49)
      biome("hot_dry_lowlands/soft_flows", 2.190F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{8.2190F, 1185.7910F, 252.8860F, 0.1140F}); // fit 23.73 (no erosion 35.49)
      biome("hot_dry_lowlands/hydraulic_sediment", 1.991F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{500.0000F, 1.0000F, 2.0000F, 0.9230F, 6.2890F, 60.0000F, 0.7510F}); // fit 12.28 (no erosion 35.49)
      biome("hot_dry_lowlands/sediment_flows", 2.316F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.5200F, 2.5340F, 0.4020F, 0.7260F, 1.3980F, 0.2560F, 0.4980F, 0.2090F, 0.2520F, 1.3510F}); // fit 27.67 (no erosion 35.49)
      biome("hot_dry_lowlands/thin_flows", 1.456F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.5710F, 0.3310F, 6.0000F, 0.7840F, 0.3920F, 0.3020F, 959.7030F, 0.2130F, 1.8060F}); // fit 13.45 (no erosion 35.49)
      biome("hot_dry_lowlands/wide_flows", 2.951F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.2310F, 2.6160F, 0.8310F, 0.9470F, 0.5590F, 0.3010F, 1.9390F}); // fit 26.87 (no erosion 35.49)
      biome("hot_dry_mountains/erosion", 2.812F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.1190F, 0.0000F, 2.4020F, 178.9300F, 0.4160F, 0.0000F, 0.2600F, 1.0000F}); // fit 6.97 (no erosion 37.98)
      biome("hot_dry_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{30.0000F, 0.7450F, 1200.0000F, 0.5520F, 0.0930F, 0.0720F, 2.4990F, 0.0940F, 0.7600F}); // fit 10.46 (no erosion 37.98)
      biome("hot_dry_mountains/ridged_flows", 3.000F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.3800F, 2.2540F, 0.0150F, 240.0000F, 0.1340F, 0.2270F, 0.7940F, 0.6330F}); // fit 3.73 (no erosion 37.98)
      biome("hot_dry_mountains/rocky", 1.867F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{2.8400F, 0.4070F, 0.0000F, 1.0000F, 2.3050F}); // fit 7.46 (no erosion 37.98)
      biome("hot_dry_mountains/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{2.3190F, 1135.2120F, 192.7710F, 0.2920F}); // fit 6.62 (no erosion 37.98)
      biome("hot_dry_mountains/hydraulic_sediment", 1.777F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{327.3460F, 0.6750F, 0.9610F, 0.8450F, 9.2470F, 60.0000F, 0.8350F}); // fit 9.77 (no erosion 37.98)
      biome("hot_dry_mountains/sediment_flows", 3.000F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.4370F, 3.0000F, 0.3050F, 0.2530F, 3.1160F, 0.7340F, 0.7840F, 0.0000F, 0.0000F, 1.3290F}); // fit 7.37 (no erosion 37.98)
      biome("hot_dry_mountains/thin_flows", 1.810F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.5000F, 0.3420F, 0.2960F, 5.7200F, 0.8790F, 0.2830F, 0.4180F, 660.8450F, 0.0490F, 1.9250F}); // fit 6.67 (no erosion 37.98)
      biome("hot_dry_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.8850F, 6.0000F, 0.6630F, 1.0000F, 0.9490F, 1.0000F, 0.3020F}); // fit 9.46 (no erosion 37.98)
      biome("hot_wet_lowlands/erosion", 1.704F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 1.0600F, 1.4880F, 41.1450F, 0.2230F, 1.0000F, 0.0880F, 1532.3130F}); // fit 52.93 (no erosion 70.69)
      biome("hot_wet_lowlands/hydraulic", 1.848F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{30.0000F, 0.2000F, 928.6930F, 0.1940F, 0.1280F, 0.0720F, 2.1180F, 0.0940F, 0.0000F}); // fit 59.63 (no erosion 70.69)
      biome("hot_wet_lowlands/ridged_flows", 3.000F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.2670F, 1.8310F, 0.0620F, 179.4660F, 0.2490F, 0.2270F, 0.7940F, 0.5580F}); // fit 39.18 (no erosion 70.69)
      biome("hot_wet_lowlands/rocky", 1.379F, 0, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{1.0490F, 0.0510F, 1.0000F, 0.2160F, 2.6160F}); // fit 52.12 (no erosion 70.69)
      biome("hot_wet_lowlands/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{2.3190F, 687.2810F, 263.2210F, 1.0000F}); // fit 60.32 (no erosion 70.69)
      biome("hot_wet_lowlands/hydraulic_sediment", 1.401F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{1.0000F, 0.6340F, 1.3550F, 0.7120F, 0.3480F, 60.0000F, 0.5210F}); // fit 56.37 (no erosion 70.69)
      biome("hot_wet_lowlands/sediment_flows", 3.000F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.7040F, 2.3010F, 0.5000F, 1.0000F, 1.2900F, 0.2430F, 0.6340F, 0.2200F, 0.1210F, 1.8300F}); // fit 58.04 (no erosion 70.69)
      biome("hot_wet_lowlands/thin_flows", 1.357F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.5750F, 0.1450F, 4.4550F, 0.7450F, 0.2860F, 0.4040F, 845.1200F, 0.2520F, 2.0000F}); // fit 50.46 (no erosion 70.69)
      biome("hot_wet_lowlands/wide_flows", 3.000F, 2, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{1.9220F, 6.0000F, 0.0000F, 1.0000F, 0.7030F, 0.7830F, 1.5180F}); // fit 62.82 (no erosion 70.69)
      biome("hot_wet_mountains/erosion", 3.000F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 0.0640F, 2.3990F, 143.7230F, 0.4360F, 0.1130F, 0.3260F, 107.6920F}); // fit 9.26 (no erosion 52.72)
      biome("hot_wet_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{24.6720F, 0.8490F, 1200.0000F, 0.5800F, 0.1850F, 0.0160F, 2.7160F, 0.0940F, 0.5830F}); // fit 12.82 (no erosion 52.72)
      biome("hot_wet_mountains/ridged_flows", 2.395F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{1.0030F, 1.3800F, 2.2540F, 0.1520F, 181.7730F, 0.2490F, 0.0600F, 0.7940F, 0.4130F}); // fit 11.54 (no erosion 52.72)
      biome("hot_wet_mountains/rocky", 2.952F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{0.7610F, 0.2120F, 1.0000F, 0.9820F, 2.3290F}); // fit 8.10 (no erosion 52.72)
      biome("hot_wet_mountains/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{2.3190F, 1135.2120F, 133.2330F, 0.2800F}); // fit 9.99 (no erosion 52.72)
      biome("hot_wet_mountains/hydraulic_sediment", 1.306F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{123.1340F, 0.7340F, 1.1290F, 0.5800F, 0.4780F, 60.0000F, 0.4270F}); // fit 17.26 (no erosion 52.72)
      biome("hot_wet_mountains/sediment_flows", 2.529F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.1760F, 3.0000F, 0.2210F, 0.0680F, 2.3060F, 0.7340F, 0.6970F, 0.0000F, 0.0060F, 1.4160F}); // fit 13.08 (no erosion 52.72)
      biome("hot_wet_mountains/thin_flows", 1.810F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.5000F, 0.5870F, 0.1860F, 6.0000F, 0.8700F, 0.1770F, 0.5000F, 536.4050F, 0.0000F, 1.6270F}); // fit 12.91 (no erosion 52.72)
      biome("hot_wet_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.8850F, 6.0000F, 0.9570F, 1.0000F, 1.0000F, 1.0000F, 0.2290F}); // fit 14.76 (no erosion 52.72)
      biome("temperate_dry_lowlands/erosion", 1.677F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 0.6220F, 1.4800F, 65.2400F, 0.2230F, 1.0000F, 0.0000F, 1138.4670F}); // fit 8.67 (no erosion 18.53)
      biome("temperate_dry_lowlands/hydraulic", 2.224F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{28.8680F, 0.3890F, 532.3700F, 0.6940F, 0.7350F, 0.0220F, 1.9160F, 0.3000F, 0.6730F}); // fit 13.91 (no erosion 18.53)
      biome("temperate_dry_lowlands/ridged_flows", 2.039F, 2, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{2.4580F, 1.5330F, 2.6460F, 0.2640F, 240.0000F, 0.3180F, 1.0180F, 0.8030F, 0.0000F}); // fit 8.24 (no erosion 18.53)
      biome("temperate_dry_lowlands/rocky", 1.724F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{0.8070F, 0.0400F, 1.0000F, 1.0000F, 2.1780F}); // fit 7.01 (no erosion 18.53)
      biome("temperate_dry_lowlands/soft_flows", 2.598F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{6.9040F, 1004.3480F, 192.3790F, 0.2220F}); // fit 13.56 (no erosion 18.53)
      biome("temperate_dry_lowlands/hydraulic_sediment", 1.531F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{495.5680F, 0.5760F, 1.6540F, 0.7420F, 9.8860F, 60.0000F, 0.4490F}); // fit 5.34 (no erosion 18.53)
      biome("temperate_dry_lowlands/sediment_flows", 2.750F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.6320F, 2.3010F, 0.6600F, 0.8640F, 1.0000F, 0.2560F, 0.4980F, 0.2080F, 0.5000F, 1.6590F}); // fit 13.51 (no erosion 18.53)
      biome("temperate_dry_lowlands/thin_flows", 1.291F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.5710F, 0.1450F, 5.6600F, 0.8790F, 0.0690F, 0.5000F, 959.7030F, 0.2520F, 2.0000F}); // fit 5.24 (no erosion 18.53)
      biome("temperate_dry_lowlands/wide_flows", 3.000F, 2, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{1.9300F, 6.0000F, 0.0000F, 1.0000F, 0.4500F, 0.8890F, 1.0600F}); // fit 13.86 (no erosion 18.53)
      biome("temperate_dry_mountains/erosion", 2.941F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.4100F, 0.0000F, 1.6430F, 200.0000F, 0.2840F, 0.2500F, 0.1020F, 1.0000F}); // fit 5.73 (no erosion 36.22)
      biome("temperate_dry_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{30.0000F, 1.0000F, 1200.0000F, 0.4530F, 0.1280F, 0.0550F, 2.2770F, 0.0940F, 0.7600F}); // fit 7.79 (no erosion 36.22)
      biome("temperate_dry_mountains/ridged_flows", 2.294F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9800F, 1.1330F, 1.8310F, 0.0000F, 240.0000F, 0.2060F, 0.0600F, 0.8120F, 0.1540F}); // fit 5.30 (no erosion 36.22)
      biome("temperate_dry_mountains/rocky", 2.311F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{2.8080F, 0.4970F, 1.0000F, 0.9440F, 1.7840F}); // fit 6.03 (no erosion 36.22)
      biome("temperate_dry_mountains/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{2.3190F, 1135.2120F, 192.7710F, 0.2920F}); // fit 6.07 (no erosion 36.22)
      biome("temperate_dry_mountains/hydraulic_sediment", 2.024F, 1, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{6.7410F, 1.0000F, 1.8470F, 0.4680F, 0.0000F, 60.0000F, 0.6290F}); // fit 9.86 (no erosion 36.22)
      biome("temperate_dry_mountains/sediment_flows", 2.525F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.2200F, 3.0000F, 0.1860F, 0.0680F, 2.3060F, 0.7340F, 0.6970F, 0.0000F, 0.0000F, 1.3830F}); // fit 7.34 (no erosion 36.22)
      biome("temperate_dry_mountains/thin_flows", 1.810F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.4700F, 0.1090F, 0.1450F, 4.9720F, 0.7450F, 0.3510F, 0.4180F, 874.1110F, 0.0100F, 1.4940F}); // fit 7.81 (no erosion 36.22)
      biome("temperate_dry_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.6900F, 6.0000F, 0.8220F, 0.7470F, 0.5180F, 1.0000F, 0.0160F}); // fit 7.51 (no erosion 36.22)
      biome("temperate_wet_lowlands/erosion", 1.776F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.0000F, 1.3670F, 1.0620F, 79.7010F, 0.2770F, 1.0000F, 0.0000F, 1138.4670F}); // fit 7.70 (no erosion 18.59)
      biome("temperate_wet_lowlands/hydraulic", 2.224F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{26.6300F, 0.1900F, 532.3700F, 0.6940F, 0.7270F, 0.0220F, 1.9160F, 0.3000F, 1.0000F}); // fit 11.97 (no erosion 18.59)
      biome("temperate_wet_lowlands/ridged_flows", 2.590F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.2510F, 1.8310F, 0.0150F, 240.0000F, 0.2490F, 0.2270F, 0.7940F, 0.5580F}); // fit 4.11 (no erosion 18.59)
      biome("temperate_wet_lowlands/rocky", 2.664F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{1.4030F, 0.1200F, 1.0000F, 0.8520F, 1.0820F}); // fit 8.02 (no erosion 18.59)
      biome("temperate_wet_lowlands/soft_flows", 1.969F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{0.2500F, 989.6110F, 300.0000F, 0.9260F}); // fit 13.25 (no erosion 18.59)
      biome("temperate_wet_lowlands/hydraulic_sediment", 2.139F, 0, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{9.8770F, 0.4310F, 1.5310F, 0.3860F, 0.9110F, 51.8380F, 0.6870F}); // fit 11.21 (no erosion 18.59)
      biome("temperate_wet_lowlands/sediment_flows", 2.746F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.6320F, 2.3010F, 0.4680F, 0.9800F, 1.2900F, 0.2560F, 0.4980F, 0.2190F, 0.2520F, 1.6590F}); // fit 11.96 (no erosion 18.59)
      biome("temperate_wet_lowlands/thin_flows", 1.291F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.6290F, 0.5870F, 0.1450F, 5.6600F, 1.0000F, 0.2450F, 0.5000F, 959.7030F, 0.2520F, 2.0000F}); // fit 6.93 (no erosion 18.59)
      biome("temperate_wet_lowlands/wide_flows", 2.965F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.2310F, 2.6160F, 0.8680F, 0.9470F, 0.5480F, 0.3010F, 1.9390F}); // fit 11.69 (no erosion 18.59)
      biome("temperate_wet_mountains/erosion", 2.972F, 1, new String[]{"ageing", "detail", "downcutting", "duration", "fill_share", "hierarchy", "meandering", "valley_scale"}, new float[]{0.6260F, 0.0640F, 2.3990F, 200.0000F, 0.4360F, 0.1130F, 0.1600F, 1.0000F}); // fit 3.64 (no erosion 34.55)
      biome("temperate_wet_mountains/hydraulic", 2.055F, 1, new String[]{"evaporation", "irregularity", "iterations", "rain", "sediment_deposit", "sediment_fill", "surface_erosion", "thermal_speed", "viscosity"}, new float[]{21.4660F, 0.7040F, 1200.0000F, 0.1210F, 0.1090F, 0.0160F, 2.8660F, 0.0940F, 0.7600F}); // fit 4.58 (no erosion 34.55)
      biome("temperate_wet_mountains/ridged_flows", 2.489F, 1, new String[]{"depth", "erosion", "evaporation", "flow_cutoff", "iterations", "rain", "sediment", "smoothness", "viscosity"}, new float[]{0.9270F, 1.0000F, 2.2540F, 0.1520F, 204.4550F, 0.2490F, 0.0600F, 0.7940F, 0.3860F}); // fit 6.01 (no erosion 34.55)
      biome("temperate_wet_mountains/rocky", 2.539F, 1, new String[]{"depth", "sample_size", "sign", "step_size", "strength"}, new float[]{2.9810F, 0.3690F, 1.0000F, 0.7700F, 1.6260F}); // fit 2.91 (no erosion 34.55)
      biome("temperate_wet_mountains/soft_flows", 3.000F, 1, new String[]{"depth", "max_length", "precision", "sediment"}, new float[]{2.3190F, 1191.2220F, 133.2330F, 0.2980F}); // fit 3.26 (no erosion 34.55)
      biome("temperate_wet_mountains/hydraulic_sediment", 2.529F, 1, new String[]{"iterations", "layer_strength", "max_erosion", "rain", "surface_erosion", "thermal_slope", "thermal_strength"}, new float[]{290.7330F, 1.0000F, 1.6220F, 0.4720F, 19.5820F, 58.7890F, 0.4330F}); // fit 6.04 (no erosion 34.55)
      biome("temperate_wet_mountains/sediment_flows", 2.431F, 1, new String[]{"deposition", "downcutting", "friction", "initial_water", "peaks", "rain", "sediment_loss", "shape_protection", "smoothing", "transport"}, new float[]{0.1760F, 3.0000F, 0.2210F, 0.0680F, 2.3060F, 0.7340F, 0.6970F, 0.0000F, 0.0060F, 1.4160F}); // fit 4.29 (no erosion 34.55)
      biome("temperate_wet_mountains/thin_flows", 1.716F, 1, new String[]{"acceleration", "density", "deposition_mult", "erosion_mult", "evaporation", "friction", "initial_water", "max_length", "rain", "transport"}, new float[]{0.5940F, 0.3830F, 0.1140F, 4.4130F, 1.0000F, 0.4810F, 0.5310F, 421.8220F, 0.0000F, 1.4530F}); // fit 6.09 (no erosion 34.55)
      biome("temperate_wet_mountains/wide_flows", 3.000F, 1, new String[]{"deposition_mult", "erosion_mult", "inertia", "initial_water", "rain", "sediment_loss", "transport"}, new float[]{0.9030F, 6.0000F, 0.6630F, 1.0000F, 0.9490F, 1.0000F, 0.2700F}); // fit 6.29 (no erosion 34.55)
      // END BIOME EROSION
      for (var en : BIOME_EROSION.entrySet()) {
         String biome = en.getKey().substring(0, en.getKey().indexOf('/'));
         String id = en.getKey().substring(en.getKey().indexOf('/') + 1);
         for (Kind k : Kind.values()) {
            if (k.id().equals(id)) {
               Map<String, Float> params = new LinkedHashMap<>();
               String[] ids = (String[])en.getValue()[2];
               float[] values = (float[])en.getValue()[3];
               for (int i = 0; i < ids.length; i++) {
                  params.put(ids[i], values[i]);
               }

               params.put("@level", (float)(Integer)en.getValue()[1]);
               params.put("@strength", (Float)en.getValue()[0]);
               String name = biome.replace('_', ' ');
               REAL_PRESETS.computeIfAbsent(k, x -> new TreeMap<>()).put("Real: " + Character.toUpperCase(name.charAt(0)) + name.substring(1), params);
            }
         }
      }
   }

   /**
    * The fitted settings for a filter switched on in a climate group and zone: mountains and steep ground take the
    * mountain fit, lowlands and flat ground the lowland fit, everywhere the two blended; for every climate at once the
    * fits of all climates blended. Leaves the entry as it is when there is no fit (filters other than erosion).
    */
   public static void defaults(Kind kind, FilterSettings.StackEntry e, String group, String zone) {
      FilterParams.defaults(kind, e);
      if (BIOME_EROSION.isEmpty() || !erodes(kind)) {
         return;
      }

      List<String> climates = new ArrayList<>();
      if (group == null || group.equals("all")) {
         climates.addAll(List.of("cold_dry", "cold_wet", "temperate_dry", "temperate_wet", "hot_dry", "hot_wet"));
      } else {
         climates.add(group);
      }

      List<String> zones = zone == null || zone.equals("everywhere") ? List.of("mountains", "lowlands")
         : (zone.equals("mountains") || zone.equals("steep") ? List.of("mountains") : List.of("lowlands"));
      float strength = 0.0F;
      float level = 0.0F;
      int count = 0;
      Map<String, Float> sum = new HashMap<>();
      Map<String, Float> first = new HashMap<>();
      for (String c : climates) {
         for (String z : zones) {
            Object[] fit = BIOME_EROSION.get(c + "_" + z + "/" + kind.id());
            if (fit == null) {
               continue;
            }

            count++;
            strength += (Float)fit[0];
            level += (float)(Integer)fit[1];
            String[] ids = (String[])fit[2];
            float[] values = (float[])fit[3];
            for (int i = 0; i < ids.length; i++) {
               sum.merge(ids[i], values[i], Float::sum);
               first.putIfAbsent(ids[i], values[i]);
            }
         }
      }

      if (count == 0) {
         return;
      }

      e.strength = strength / (float)count;
      e.level = Math.round(level / (float)count);
      e.steps = null;
      e.params.clear();
      for (Param p : params(kind)) {
         if (sum.containsKey(p.id())) {
            // a choice between named options cannot be averaged: the first fit's choice is kept
            float v = p.options() != null && p.options().length > 0 ? first.get(p.id()) : sum.get(p.id()) / (float)count;
            e.params.put(p.id(), Math.max(p.min(), Math.min(p.max(), v)));
         }
      }
   }

   public static void apply(Map<String, Float> preset, FilterSettings.StackEntry e) {
      e.params.clear();
      preset.forEach((id, value) -> {
         switch (id) {
            case "size" -> e.size = value;
            case "shape" -> e.shape = value;
            case "a" -> e.a = value;
            case "b" -> e.b = value;
            // a fitted real-world preset also sets the level and strength it was fitted and checked at
            case "@level" -> {
               e.level = Math.round(value);
               e.steps = null;
            }
            case "@strength" -> e.strength = value;
            default -> e.params.put(id, value);
         }
      });
   }
}
