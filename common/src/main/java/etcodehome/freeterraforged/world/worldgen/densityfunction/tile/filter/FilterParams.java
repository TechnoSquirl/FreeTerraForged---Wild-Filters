package etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter;

import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterPresets.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterRuns.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterShapes.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterErosion.*;
import static etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.FilterNoise.*;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;

/** The settings every kind of filter has: their names, ranges and usual values, as the editor shows them. */
public final class FilterParams {
   private FilterParams() {
   }

   /** How many of the two further controls a filter uses. */
   public static int extras(Kind kind) {
      return switch (kind) {
         case HYDRAULIC, RIDGED_FLOWS, ROCKY, SOFT_FLOWS, HYDRAULIC_SEDIMENT, SEDIMENT_FLOWS, THIN_FLOWS, WIDE_FLOWS, EROSION,
            TERRACE_SIMPLE, TERRACE_IRREGULAR, TERRACE_STEEP, CLIFFS, ROCKY_CLIFFS, ROCKY_PLATEAUS, LEDGES, ROCKY_LAYERS, DUNES,
            NOISE_BILLOW, NOISE_GABOR, NOISE_PERLIN, NOISE_PHASOR, NOISE_RIDGED, NOISE_SIMPLEX, NOISE_VALUE, NOISE_VORONOI, NOISE_WAVE, NOISE_WHITE -> 2;
         case CANYON, SWIRL, SCATTER, CRATER -> 1;
         default -> 0;
      };
   }

   /** A filter's own setting: how it is named, the range its slider covers and where it starts. */
   public record Param(String id, float min, float max, float def, String label, String[] options, int slot, float lo, float hi, boolean squared, String lang) {
      public Param(String id, float min, float max, float def) {
         this(id, min, max, def, null, null, -1, 0.0F, 0.0F, false, null);
      }

      /** A choice between named options, stored as the option's number. */
      public Param(String id, String label, int def, String... options) {
         this(id, 0.0F, (float)(options.length - 1), (float)def, label, options, -1, 0.0F, 0.0F, false, null);
      }

      /** A new control with its own label. */
      static Param fresh(String lang, String id, float min, float max, float def) {
         return new Param(id, min, max, def, null, null, -1, 0.0F, 0.0F, false, lang);
      }

      /** A control that takes over what one of the four general sliders (0 size, 1 shape, 2 and 3 the further two) used to stand for. */
      static Param linked(String lang, String id, float min, float max, int slot, float lo, float hi, boolean squared) {
         return new Param(id, min, max, lo, null, null, slot, lo, hi, squared, lang);
      }

      static Param choice(String id, String label, int def, String... options) {
         return new Param(id, label, def, options);
      }
   }

   static final Param[] SWIRL_PARAMS = {
      new Param("swirl_radius", 8.0F, 1000.0F, 160.0F), new Param("turn", -720.0F, 720.0F, 290.0F), new Param("density", 0.0F, 100.0F, 85.0F),
      new Param("size_var", 0.0F, 100.0F, 45.0F), new Param("turn_var", 0.0F, 100.0F, 40.0F), new Param("reverse", 0.0F, 100.0F, 0.0F),
      new Param("pinch", -100.0F, 100.0F, 0.0F), new Param("falloff", "Falloff", 1, "Wide", "Even", "Tight core")
   };
   static final Param TERRACE_TYPE = new Param("type", "Terrace type", 0, "Flat", "Sloped treads", "Overhung lip");
   static final Param[] TERRACE_SIMPLE_PARAMS = {
      new Param("step", 2.0F, 64.0F, 24.0F), new Param("offset", 0.0F, 100.0F, 0.0F), new Param("steepness", 0.0F, 100.0F, 50.0F), TERRACE_TYPE,
      new Param("rot_x", -30.0F, 30.0F, 0.0F), new Param("rot_y", 0.0F, 360.0F, 0.0F), new Param("wobble", 0.0F, 100.0F, 0.0F), new Param("wobble_size", 16.0F, 512.0F, 96.0F), new Param("step_var", 0.0F, 100.0F, 0.0F), new Param("riser_var", 0.0F, 100.0F, 0.0F)
   };
   static final Param[] TERRACE_IRREGULAR_PARAMS = {
      new Param("step", 2.0F, 64.0F, 24.0F), new Param("steepness", 0.0F, 100.0F, 50.0F), new Param("irr_size", 8.0F, 400.0F, 144.0F), new Param("irr_scale", 0.0F, 150.0F, 60.0F),
      new Param("smooth_top", 0.0F, 100.0F, 50.0F), new Param("smooth_bottom", 0.0F, 100.0F, 50.0F), TERRACE_TYPE,
      new Param("rot_x", -30.0F, 30.0F, 0.0F), new Param("rot_y", 0.0F, 360.0F, 0.0F), new Param("wobble", 0.0F, 100.0F, 0.0F), new Param("wobble_size", 16.0F, 512.0F, 96.0F), new Param("step_var", 0.0F, 100.0F, 0.0F), new Param("riser_var", 0.0F, 100.0F, 0.0F)
   };
   static final Param[] TERRACE_STEEP_PARAMS = {
      new Param("step", 2.0F, 64.0F, 24.0F), new Param("steepness", 0.0F, 100.0F, 50.0F), new Param("min_slope", 0.0F, 60.0F, 19.29F), new Param("irr_scale", 0.0F, 150.0F, 20.0F), TERRACE_TYPE,
      new Param("rot_x", -30.0F, 30.0F, 0.0F), new Param("rot_y", 0.0F, 360.0F, 0.0F), new Param("wobble", 0.0F, 100.0F, 0.0F), new Param("wobble_size", 16.0F, 512.0F, 96.0F), new Param("step_var", 0.0F, 100.0F, 0.0F), new Param("riser_var", 0.0F, 100.0F, 0.0F)
   };

   /**
    * What a named setting is when it has not been set: for the filters that used to be driven by the four general
    * sliders, the value those sliders stood for, so settings saved before keep their effect.
    */
   static float fallback(Kind kind, Param param, float size, float shape, float a, float b) {
      boolean terrace = kind == Kind.TERRACE_SIMPLE || kind == Kind.TERRACE_IRREGULAR || kind == Kind.TERRACE_STEEP;
      if (terrace) {
         float step = 4.0F + size * 40.0F;
         float irregular = (kind == Kind.TERRACE_IRREGULAR ? 0.6F : (kind == Kind.TERRACE_STEEP ? 0.2F : 0.0F)) + (b - 0.5F) * 1.2F;
         switch (param.id()) {
            case "step":
               return step;
            case "steepness":
               return shape * 100.0F;
            case "rot_x":
               return (float)Math.toDegrees(Math.atan((double)((a - 0.5F) * 0.7F)));
            case "irr_scale":
               return Math.max(0.0F, Math.min(1.5F, irregular)) * 100.0F;
            case "irr_size":
               return step * 6.0F;
            default:
               return param.def();
         }
      } else if (kind == Kind.SWIRL) {
         switch (param.id()) {
            case "swirl_radius":
               return 16.0F + size * size * 600.0F;
            case "turn":
               // sliders nobody has touched give a visible twist rather than none
               return Math.abs(shape - 0.5F) < 0.001F ? 290.0F : (shape - 0.5F) * 1440.0F;
            case "density":
               return a * 100.0F;
            default:
               return param.def();
         }
      }

      if (param.slot() >= 0) {
         float v = param.slot() == 0 ? size : (param.slot() == 1 ? shape : (param.slot() == 2 ? a : b));
         return param.lo() + (param.squared() ? v * v : v) * (param.hi() - param.lo());
      }

      return param.def();
   }

   /** The value a filter's named setting has for an entry, for showing on its slider. */
   public static float value(Kind kind, FilterSettings.StackEntry e, Param param) {
      Float set = e.params.get(param.id());
      float v = set != null ? set : fallback(kind, param, e.size, e.shape, e.a, e.b);
      return Math.max(param.min(), Math.min(param.max(), v));
   }

   static final Map<Kind, Param[]> GEN = new EnumMap<>(Kind.class);
   static final Set<Kind> LEANS = EnumSet.noneOf(Kind.class);

   static {
      GEN.put(Kind.FLATTEN, new Param[]{
         Param.fresh("flatten.anchor", "anchor", 0.0F, 200.0F, 0.0F),
         Param.linked("flatten.strength", "strength", 0.0F, 1.0F, 1, 0.75F, 0.25F, false)
      });
      GEN.put(Kind.CURVE, new Param[]{
         Param.linked("curve.top", "top", 20.0F, 800.0F, 0, 120.0F, 620.0F, false),
         Param.linked("curve.exponent", "exponent", 0.2F, 4.0F, 1, 0.45F, 2.35F, false),
         Param.fresh("curve.floor", "floor", 0.0F, 200.0F, 0.0F)
      });
      GEN.put(Kind.CUTOFF, new Param[]{
         Param.linked("cutoff.height", "height", 0.0F, 400.0F, 0, 10.0F, 200.0F, false),
         Param.linked("cutoff.kept", "kept", 0.0F, 100.0F, 1, 0.0F, 25.0F, false),
         Param.fresh("cutoff.soft", "soft", 0.0F, 20.0F, 0.0F)
      });
      GEN.put(Kind.VORONOI, new Param[]{
         Param.linked("voronoi.cell", "cell", 4.0F, 200.0F, 0, 16.0F, 136.0F, false),
         Param.linked("voronoi.height", "height", 0.0F, 80.0F, 1, 6.0F, 50.0F, false),
         Param.fresh("voronoi.distance", "distance", 0.2F, 4.0F, 1.0F),
         Param.choice("mode", "Mode", 0, "Add", "Subtract", "Center"),
         Param.choice("falloff", "Falloff", 0, "Linear", "Smooth", "Sharp")
      });
      GEN.put(Kind.ANGLE_BLUR, new Param[]{
         Param.fresh("angle_blur.angle_start", "angle_start", -180.0F, 180.0F, 0.0F),
         Param.fresh("angle_blur.direction", "direction", -1.0F, 1.0F, 0.0F),
         Param.linked("angle_blur.length", "length", 0.0F, 1.0F, 0, 0.2F, 1.0F, false)
      });
      GEN.put(Kind.BALLOON, new Param[]{
         Param.fresh("balloon.direction", "direction", -1.0F, 1.0F, 1.0F),
         Param.linked("balloon.length", "length", 0.0F, 20.0F, 0, 2.0F, 7.0F, false),
         Param.fresh("balloon.smooth", "smooth", 0.0F, 1.0F, 0.1F)
      });
      GEN.put(Kind.BLOCKS, new Param[]{
         Param.linked("blocks.cell_size", "cell_size", 2.0F, 40.0F, 0, 2.0F, 12.0F, false)
      });
      GEN.put(Kind.HEXAGONS, new Param[]{
         Param.linked("hexagons.cell_size", "cell_size", 2.0F, 40.0F, 0, 3.0F, 12.0F, false)
      });
      GEN.put(Kind.CRATER, new Param[]{
         Param.linked("crater.spacing", "spacing", 20.0F, 1200.0F, 0, 40.0F, 160.0F, false),
         Param.fresh("crater.radius_min", "radius_min", 0.05F, 1.0F, 0.6F),
         Param.fresh("crater.radius_max", "radius_max", 0.05F, 1.0F, 1.0F),
         Param.linked("crater.depth_min", "depth_min", 0.0F, 60.0F, 1, 4.0F, 22.0F, false),
         Param.linked("crater.depth_max", "depth_max", 0.0F, 60.0F, 1, 6.0F, 30.0F, false),
         Param.fresh("crater.edge_min", "edge_min", 0.0F, 1.0F, 0.2F),
         Param.fresh("crater.edge_max", "edge_max", 0.0F, 1.0F, 0.45F),
         Param.fresh("crater.ratio_min", "ratio_min", 0.2F, 1.0F, 1.0F),
         Param.fresh("crater.ratio_max", "ratio_max", 0.2F, 1.0F, 1.0F),
         Param.fresh("crater.rot_min", "rot_min", 0.0F, 1.0F, 0.0F),
         Param.fresh("crater.rot_max", "rot_max", 0.0F, 1.0F, 1.0F),
         Param.fresh("crater.inner", "inner", 0.0F, 1.0F, 1.0F),
         Param.fresh("crater.outer", "outer", 0.0F, 1.0F, 0.3F),
         Param.linked("crater.probability", "probability", 0.0F, 1.0F, 2, 0.15F, 1.0F, false)
      });
      GEN.put(Kind.DEFLATE, new Param[]{
         Param.linked("deflate.length", "length", 0.0F, 100.0F, 0, 10.0F, 50.0F, false)
      });
      GEN.put(Kind.INFLATE, new Param[]{
         Param.linked("inflate.length", "length", 0.0F, 100.0F, 0, 10.0F, 50.0F, false)
      });
      GEN.put(Kind.DENOISE, new Param[]{
         Param.fresh("denoise.deviation", "deviation", 0.5F, 10.0F, 5.0F),
         Param.fresh("denoise.threshold", "threshold", 0.0F, 1.0F, 0.1F),
         Param.fresh("denoise.radius", "radius", 1.0F, 4.0F, 2.0F)
      });
      GEN.put(Kind.DISTORTION, new Param[]{
         Param.linked("distortion.length", "length", 0.0F, 40.0F, 1, 2.0F, 24.0F, false),
         Param.fresh("distortion.scale", "scale", 1.0F, 60.0F, 10.0F),
         Param.fresh("distortion.octaves", "octaves", 1.0F, 8.0F, 3.0F)
      });
      GEN.put(Kind.KUWAHARA, new Param[]{
         Param.linked("kuwahara.kernel", "kernel", 1.0F, 8.0F, 0, 2.0F, 4.0F, false),
         Param.fresh("kuwahara.passes", "passes", 1.0F, 4.0F, 1.0F),
         Param.fresh("kuwahara.sharpness", "sharpness", 1.0F, 15.0F, 8.0F),
         Param.fresh("kuwahara.hardness", "hardness", 0.0F, 1.0F, 0.1F)
      });
      GEN.put(Kind.RIDGED, new Param[]{
         Param.linked("ridged.strength", "strength", 0.0F, 200.0F, 1, 50.0F, 300.0F, false),
         Param.fresh("ridged.min_count", "min_count", 0.0F, 8.0F, 3.0F),
         Param.fresh("ridged.max_count", "max_count", 0.0F, 8.0F, 7.0F),
         Param.fresh("ridged.min_angle", "min_angle", 0.0F, 90.0F, 0.0F),
         Param.fresh("ridged.max_angle", "max_angle", 0.0F, 90.0F, 90.0F)
      });
      GEN.put(Kind.RUGGED, new Param[]{
         Param.fresh("rugged.angle", "angle", -180.0F, 180.0F, 0.0F),
         Param.linked("rugged.length", "length", 0.0F, 100.0F, 0, 5.0F, 60.0F, false)
      });
      GEN.put(Kind.SCATTER, new Param[]{
         Param.linked("scatter.grid", "grid", 4.0F, 256.0F, 0, 10.0F, 60.0F, false),
         Param.linked("scatter.height", "height", 0.0F, 40.0F, 1, 2.0F, 18.0F, false),
         Param.fresh("scatter.layers", "layers", 1.0F, 10.0F, 3.0F),
         Param.fresh("scatter.layer_min", "layer_min", 1.0F, 4.0F, 1.0F),
         Param.fresh("scatter.layer_max", "layer_max", 1.0F, 4.0F, 3.0F),
         Param.fresh("scatter.size_min", "size_min", 0.05F, 1.0F, 0.5F),
         Param.fresh("scatter.size_max", "size_max", 0.05F, 1.0F, 1.0F),
         Param.fresh("scatter.offset", "offset", 0.0F, 1.0F, 1.0F),
         Param.fresh("scatter.value_min", "value_min", 0.0F, 1.0F, 0.5F),
         Param.fresh("scatter.value_max", "value_max", 0.0F, 1.0F, 1.0F),
         Param.linked("scatter.density", "density", 0.0F, 1.0F, 2, 0.15F, 1.0F, false),
         Param.choice("shape", "Shape", 0, "Cone", "Dome", "Pyramid", "Disc", "Hollow")
      });
      GEN.put(Kind.SHORE, new Param[]{
         Param.fresh("shore.sea_offset", "sea_offset", -32.0F, 32.0F, 0.0F),
         Param.linked("shore.land_length", "land_length", 0.0F, 64.0F, 0, 4.0F, 28.0F, false),
         Param.linked("shore.land_curve", "land_curve", 1.0F, 10.0F, 1, 1.5F, 4.0F, false),
         Param.fresh("shore.water_length", "water_length", 0.0F, 32.0F, 0.0F),
         Param.fresh("shore.water_curve", "water_curve", 1.0F, 10.0F, 3.0F),
         Param.fresh("shore.noise", "noise", 0.0F, 1.0F, 0.0F),
         Param.fresh("shore.noise_scale", "noise_scale", 8.0F, 400.0F, 80.0F)
      });
      GEN.put(Kind.SMOOTH, new Param[]{
         Param.fresh("smooth.strength", "strength", 0.0F, 1.0F, 1.0F),
         Param.linked("smooth.radius", "radius", 1.0F, 16.0F, 0, 1.0F, 6.0F, false),
         Param.fresh("smooth.passes", "passes", 1.0F, 6.0F, 3.0F)
      });
      GEN.put(Kind.SMOOTH_RIDGES, new Param[]{
         Param.linked("smooth_ridges.length", "length", 1.0F, 16.0F, 0, 1.0F, 5.0F, false)
      });
      GEN.put(Kind.SPIKE_REMOVAL, new Param[]{
         Param.fresh("spike_removal.strength", "strength", 0.0F, 1.0F, 1.0F),
         Param.linked("spike_removal.threshold", "threshold", 0.0F, 8.0F, 1, 0.3F, 4.3F, false),
         Param.fresh("spike_removal.threshold_smooth", "threshold_smooth", 0.0F, 8.0F, 0.5F),
         Param.fresh("spike_removal.median", "median", 0.0F, 1.0F, 0.0F),
         Param.fresh("spike_removal.radius", "radius", 1.0F, 6.0F, 1.0F)
      });
      GEN.put(Kind.SQUEEZE, new Param[]{
         Param.linked("squeeze.length", "length", 0.0F, 100.0F, 0, 10.0F, 60.0F, false),
         Param.fresh("squeeze.rotation", "rotation", -180.0F, 180.0F, 145.0F)
      });
      GEN.put(Kind.WASHED_OFF, new Param[]{
         Param.fresh("washed_off.rotation", "rotation", -180.0F, 180.0F, 0.0F),
         Param.linked("washed_off.length", "length", 0.0F, 100.0F, 0, 10.0F, 60.0F, false),
         Param.fresh("washed_off.coarse", "coarse", 0.0F, 1.0F, 0.5F)
      });
      GEN.put(Kind.CANYON, new Param[]{
         Param.linked("canyon.length", "length", 0.0F, 15.0F, 0, 0.5F, 10.0F, false),
         Param.linked("canyon.strength", "strength", 0.0F, 1.0F, 1, 0.1F, 0.67F, false),
         Param.linked("canyon.threshold", "threshold", 0.0F, 1.0F, 2, 0.0F, 1.0F, false)
      });
      GEN.put(Kind.CHIPPED, new Param[]{
         Param.fresh("chipped.angle", "angle", -90.0F, 90.0F, -45.0F),
         Param.linked("chipped.length", "length", 0.0F, 100.0F, 0, 10.0F, 80.0F, false)
      });
      GEN.put(Kind.CLIFFS, new Param[]{
         Param.fresh("cliffs.strength", "strength", 0.0F, 1.0F, 1.0F),
         Param.linked("cliffs.threshold", "threshold", 0.0F, 30.0F, 0, 12.0F, 3.0F, false),
         Param.fresh("cliffs.smoothing", "smoothing", 0.0F, 1.0F, 0.0F),
         Param.linked("cliffs.radius", "radius", 1.0F, 10.0F, 1, 2.0F, 6.0F, false)
      });
      GEN.put(Kind.DUNES, new Param[]{
         Param.linked("dunes.scale", "scale", 0.2F, 4.0F, 0, 0.3F, 1.6F, false),
         Param.linked("dunes.height", "height", 0.0F, 4.0F, 1, 0.25F, 1.5F, false),
         Param.fresh("dunes.height_offset", "height_offset", -16.0F, 16.0F, 0.0F),
         Param.fresh("dunes.spawn", "spawn", 0.0F, 1.0F, 0.3F),
         Param.fresh("dunes.octaves", "octaves", 1.0F, 4.0F, 2.0F),
         Param.fresh("dunes.push", "push", 0.0F, 1.0F, 0.7F),
         Param.fresh("dunes.pinch", "pinch", 0.0F, 1.0F, 0.0F),
         Param.linked("dunes.linearity", "linearity", 0.0F, 1.0F, 3, 0.0F, 1.0F, false),
         Param.linked("dunes.direction", "direction", -180.0F, 180.0F, 2, -180.0F, 180.0F, false),
         Param.fresh("dunes.wind_length", "wind_length", 0.0F, 1.0F, 0.5F),
         Param.fresh("dunes.smoothing", "smoothing", 0.0F, 1.0F, 0.0F)
      });
      GEN.put(Kind.ROCKY_CLIFFS, new Param[]{
         Param.fresh("rocky_cliffs.fine", "fine", 0.0F, 300.0F, 100.0F),
         Param.linked("rocky_cliffs.rough", "rough", 0.0F, 100.0F, 1, 30.0F, 100.0F, false),
         Param.fresh("rocky_cliffs.min_count", "min_count", 0.0F, 9.0F, 0.0F),
         Param.fresh("rocky_cliffs.max_count", "max_count", 0.0F, 9.0F, 9.0F),
         Param.fresh("rocky_cliffs.min_angle", "min_angle", 0.0F, 90.0F, 25.0F),
         Param.fresh("rocky_cliffs.max_angle", "max_angle", 0.0F, 90.0F, 50.0F)
      });
      GEN.put(Kind.ROCKY_HARD, new Param[]{
         Param.linked("rocky_hard.strength", "strength", 0.0F, 200.0F, 1, 30.0F, 150.0F, false),
         Param.fresh("rocky_hard.min_count", "min_count", 0.0F, 9.0F, 3.0F),
         Param.fresh("rocky_hard.max_count", "max_count", 0.0F, 9.0F, 7.0F),
         Param.fresh("rocky_hard.min_angle", "min_angle", 0.0F, 90.0F, 0.0F),
         Param.fresh("rocky_hard.max_angle", "max_angle", 0.0F, 90.0F, 90.0F)
      });
      GEN.put(Kind.ROCKY_WIDE, new Param[]{
         Param.linked("rocky_wide.strength", "strength", 0.0F, 10.0F, 1, 1.0F, 10.0F, false),
         Param.fresh("rocky_wide.min_count", "min_count", 0.0F, 8.0F, 2.0F),
         Param.fresh("rocky_wide.max_count", "max_count", 0.0F, 8.0F, 4.0F),
         Param.fresh("rocky_wide.min_angle", "min_angle", 0.0F, 90.0F, 0.0F),
         Param.fresh("rocky_wide.max_angle", "max_angle", 0.0F, 90.0F, 90.0F)
      });
      GEN.put(Kind.ROCKY_LAYERS, new Param[]{
         Param.linked("rocky_layers.angle", "angle", 0.0F, 1.0F, 2, 0.0F, 1.0F, false),
         Param.fresh("rocky_layers.angle_change", "angle_change", -1.0F, 1.0F, -0.37F)
      });
      GEN.put(Kind.ROCKY_PLATEAUS, new Param[]{
         Param.linked("rocky_plateaus.length", "length", 0.0F, 100.0F, 1, 60.0F, 100.0F, false),
         Param.linked("rocky_plateaus.samples", "samples", 0.0F, 1.0F, 0, 0.1F, 0.9F, false)
      });
      GEN.put(Kind.ROCKY_SHARP, new Param[]{
         Param.fresh("rocky_sharp.sharpness", "sharpness", 1.0F, 5.0F, 4.0F),
         Param.linked("rocky_sharp.strength", "strength", 0.0F, 100.0F, 1, 5.0F, 60.0F, false)
      });
      GEN.put(Kind.LEDGES, new Param[]{
         Param.linked("ledges.thickness", "thickness", 2.0F, 40.0F, 0, 4.0F, 24.0F, false),
         Param.linked("ledges.sharp", "sharp", 0.0F, 100.0F, 1, 0.0F, 100.0F, false),
         Param.linked("ledges.lean", "lean", 0.0F, 100.0F, 2, 0.0F, 100.0F, false),
         Param.linked("ledges.warp", "warp", 0.0F, 100.0F, 3, 0.0F, 100.0F, false),
         Param.fresh("ledges.wobble", "wobble", 0.0F, 100.0F, 0.0F),
         Param.fresh("ledges.wobble_size", "wobble_size", 16.0F, 512.0F, 96.0F),
         Param.fresh("ledges.step_var", "step_var", 0.0F, 100.0F, 0.0F),
         Param.fresh("ledges.riser_var", "riser_var", 0.0F, 100.0F, 0.0F)
      });
      LEANS.add(Kind.LEDGES);
      GEN.put(Kind.ANGLE_BREAK, new Param[]{
         Param.fresh("angle_break.angle_start", "angle_start", -180.0F, 180.0F, 0.0F),
         Param.fresh("angle_break.angle_change", "angle_change", -180.0F, 180.0F, 0.0F),
         Param.fresh("angle_break.length_mod", "length_mod", 0.0F, 3.0F, 1.0F),
         Param.fresh("angle_break.direction", "direction", -1.0F, 1.0F, 0.0F),
         Param.linked("angle_break.length", "length", 0.0F, 1.0F, 0, 0.1F, 1.0F, false)
      });
      GEN.put(Kind.TALUS, new Param[]{
         Param.linked("talus.length", "length", 0.0F, 100.0F, 0, 15.0F, 80.0F, false),
         Param.fresh("talus.max_height", "max_height", 0.0F, 400.0F, 400.0F),
         Param.linked("talus.angle", "angle", 2.0F, 60.0F, 1, 15.0F, 45.0F, false)
      });
      GEN.put(Kind.WIND, new Param[]{
         Param.linked("wind.length", "length", 0.0F, 100.0F, 0, 10.0F, 90.0F, false),
         Param.fresh("wind.block", "block", 0.0F, 1.0F, 1.0F),
         Param.linked("wind.direction", "direction", 0.0F, 360.0F, 1, 0.0F, 360.0F, false)
      });
      GEN.put(Kind.STREAKS, new Param[]{
         Param.linked("streaks.length", "length", 0.0F, 100.0F, 0, 10.0F, 100.0F, false),
         Param.linked("streaks.direction", "direction", 0.0F, 360.0F, 1, 0.0F, 180.0F, false)
      });
      GEN.put(Kind.FILL_SOFT, new Param[]{
         Param.linked("fill_soft.length", "length", 0.0F, 100.0F, 0, 15.0F, 60.0F, false)
      });
      GEN.put(Kind.MUD, new Param[]{
         Param.linked("mud.length", "length", 0.0F, 100.0F, 0, 15.0F, 70.0F, false),
         Param.fresh("mud.quality", "quality", 1.0F, 16.0F, 8.0F)
      });
      GEN.put(Kind.NOISE_BILLOW, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_billow.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_billow.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_billow.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_billow.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_billow.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_billow.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_billow.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_billow.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_billow.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_billow.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_billow.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_billow.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_billow.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_GABOR, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_gabor.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_gabor.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_gabor.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_gabor.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_gabor.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_gabor.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_gabor.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_gabor.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_gabor.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_gabor.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_gabor.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_gabor.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_gabor.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_PERLIN, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_perlin.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_perlin.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_perlin.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_perlin.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_perlin.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_perlin.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_perlin.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_perlin.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_perlin.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_perlin.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_perlin.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_perlin.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_perlin.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_PHASOR, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_phasor.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_phasor.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_phasor.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_phasor.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_phasor.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_phasor.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_phasor.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_phasor.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_phasor.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_phasor.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_phasor.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_phasor.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_phasor.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_RIDGED, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_ridged.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_ridged.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_ridged.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_ridged.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_ridged.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_ridged.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_ridged.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_ridged.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_ridged.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_ridged.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_ridged.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_ridged.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_ridged.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_SIMPLEX, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_simplex.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_simplex.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_simplex.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_simplex.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_simplex.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_simplex.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_simplex.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_simplex.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_simplex.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_simplex.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_simplex.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_simplex.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_simplex.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_VALUE, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_value.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_value.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_value.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_value.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_value.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_value.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_value.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_value.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_value.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_value.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_value.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_value.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_value.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_VORONOI, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_voronoi.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_voronoi.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_voronoi.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_voronoi.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_voronoi.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_voronoi.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_voronoi.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_voronoi.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_voronoi.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_voronoi.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_voronoi.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_voronoi.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_voronoi.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_WAVE, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_wave.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_wave.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_wave.length", "length", 0.0F, 40.0F, 10.0F),
         Param.fresh("noise_wave.frequency", "frequency", 0.1F, 40.0F, 3.0F),
         Param.fresh("noise_wave.rotation", "rotation", 0.0F, 360.0F, 0.0F),
         Param.fresh("noise_wave.offset_x", "offset_x", -2000.0F, 2000.0F, 0.0F),
         Param.fresh("noise_wave.offset_z", "offset_z", -2000.0F, 2000.0F, 0.0F),
         Param.choice("fractal", "Fractal", 1, "Single", "FBM", "Ridged"),
         Param.linked("noise_wave.octaves", "octaves", 1.0F, 8.0F, 2, 1.0F, 7.0F, false),
         Param.fresh("noise_wave.lacunarity", "lacunarity", 1.2F, 4.0F, 2.0F),
         Param.fresh("noise_wave.gain", "gain", 0.1F, 0.9F, 0.5F),
         Param.choice("warp_mode", "Warp Mode", 0, "None", "Recursive", "Fixed"),
         Param.fresh("noise_wave.warp_octaves", "warp_octaves", 1.0F, 6.0F, 3.0F),
         Param.fresh("noise_wave.warp_amp", "warp_amp", 0.0F, 2.0F, 0.3F),
         Param.fresh("noise_wave.warp_freq", "warp_freq", 0.1F, 8.0F, 1.0F)
      });
      GEN.put(Kind.NOISE_WHITE, new Param[]{
         Param.choice("operation", "Operation", 1, "Add", "Add (centred)", "Subtract", "Multiply", "Distortion"),
         Param.linked("noise_white.amplitude", "amplitude", 0.0F, 96.0F, 1, 1.0F, 64.0F, false),
         Param.fresh("noise_white.multiply", "multiply", 0.0F, 1.0F, 1.0F),
         Param.fresh("noise_white.length", "length", 0.0F, 40.0F, 10.0F)
      });
      GEN.put(Kind.HYDRAULIC, new Param[]{
         Param.linked("hydraulic.iterations", "iterations", 1.0F, 1200.0F, 0, 40.0F, 260.0F, false),
         Param.fresh("hydraulic.viscosity", "viscosity", 0.0F, 1.0F, 0.65F),
         Param.fresh("hydraulic.irregularity", "irregularity", 0.0F, 1.0F, 1.0F),
         Param.fresh("hydraulic.evaporation", "evaporation", 0.0F, 30.0F, 12.0F),
         Param.fresh("hydraulic.surface_erosion", "surface_erosion", 0.0F, 3.0F, 0.5F),
         Param.fresh("hydraulic.rain", "rain", 0.0F, 1.0F, 0.5F),
         Param.fresh("hydraulic.sediment_deposit", "sediment_deposit", 0.0F, 1.0F, 0.5F),
         Param.fresh("hydraulic.sediment_fill", "sediment_fill", 0.0F, 1.0F, 0.5F),
         Param.fresh("hydraulic.thermal_speed", "thermal_speed", 0.0F, 1.0F, 0.3F)
      });
      GEN.put(Kind.RIDGED_FLOWS, new Param[]{
         Param.linked("ridged_flows.iterations", "iterations", 1.0F, 240.0F, 0, 6.0F, 40.0F, false),
         Param.fresh("ridged_flows.viscosity", "viscosity", 0.0F, 1.0F, 1.0F),
         Param.fresh("ridged_flows.evaporation", "evaporation", 0.0F, 5.0F, 0.0F),
         Param.fresh("ridged_flows.rain", "rain", 0.0F, 1.0F, 0.4F),
         Param.fresh("ridged_flows.smoothness", "smoothness", 0.0F, 1.0F, 1.0F),
         Param.fresh("ridged_flows.flow_cutoff", "flow_cutoff", 0.0F, 1.0F, 0.69F),
         Param.fresh("ridged_flows.depth", "depth", 0.0F, 3.0F, 0.5F),
         Param.fresh("ridged_flows.erosion", "erosion", 0.0F, 2.0F, 1.0F),
         Param.fresh("ridged_flows.sediment", "sediment", 0.0F, 2.0F, 1.0F)
      });
      GEN.put(Kind.SOFT_FLOWS, new Param[]{
         Param.linked("soft_flows.depth", "depth", 0.25F, 100.0F, 0, 60.0F, 8.0F, false),
         Param.fresh("soft_flows.max_length", "max_length", 10.0F, 1200.0F, 150.0F),
         Param.fresh("soft_flows.precision", "precision", 0.0F, 300.0F, 170.0F),
         Param.fresh("soft_flows.sediment", "sediment", 0.0F, 1.0F, 0.0F)
      });
      GEN.put(Kind.ROCKY, new Param[]{
         Param.linked("rocky.strength", "strength", 0.0F, 3.0F, 0, 0.3F, 1.0F, false),
         Param.choice("sign", "Sign", 0, "Off", "On"),
         Param.fresh("rocky.step_size", "step_size", 0.0F, 1.0F, 1.0F),
         Param.fresh("rocky.sample_size", "sample_size", 0.0F, 1.0F, 0.12F),
         Param.fresh("rocky.depth", "depth", 0.0F, 3.0F, 0.0F)
      });
      GEN.put(Kind.HYDRAULIC_SEDIMENT, new Param[]{
         Param.linked("hydraulic_sediment.iterations", "iterations", 1.0F, 500.0F, 0, 50.0F, 400.0F, false),
         Param.fresh("hydraulic_sediment.max_erosion", "max_erosion", 0.0F, 2.0F, 1.0F),
         Param.fresh("hydraulic_sediment.surface_erosion", "surface_erosion", 0.0F, 20.0F, 8.0F),
         Param.fresh("hydraulic_sediment.rain", "rain", 0.0F, 1.0F, 0.5F),
         Param.fresh("hydraulic_sediment.thermal_strength", "thermal_strength", 0.0F, 1.0F, 0.5F),
         Param.fresh("hydraulic_sediment.thermal_slope", "thermal_slope", 10.0F, 60.0F, 34.0F),
         Param.fresh("hydraulic_sediment.layer_strength", "layer_strength", 0.0F, 1.0F, 0.7F)
      });
      GEN.put(Kind.SEDIMENT_FLOWS, new Param[]{
         Param.linked("sediment_flows.rain", "rain", 0.0F, 1.0F, 0, 0.05F, 0.4F, false),
         Param.fresh("sediment_flows.peaks", "peaks", 1.0F, 10.0F, 1.0F),
         Param.fresh("sediment_flows.initial_water", "initial_water", 0.0F, 1.0F, 0.5F),
         Param.fresh("sediment_flows.friction", "friction", 0.0F, 1.0F, 0.5F),
         Param.fresh("sediment_flows.shape_protection", "shape_protection", 0.0F, 1.0F, 0.0F),
         Param.fresh("sediment_flows.transport", "transport", 0.0F, 2.0F, 1.0F),
         Param.fresh("sediment_flows.downcutting", "downcutting", 0.0F, 3.0F, 0.3F),
         Param.fresh("sediment_flows.sediment_loss", "sediment_loss", 0.0F, 1.0F, 0.1F),
         Param.fresh("sediment_flows.smoothing", "smoothing", 0.0F, 1.0F, 0.5F),
         Param.fresh("sediment_flows.deposition", "deposition", 0.0F, 2.0F, 1.0F)
      });
      GEN.put(Kind.THIN_FLOWS, new Param[]{
         Param.linked("thin_flows.rain", "rain", 0.0F, 1.0F, 0, 0.2F, 1.0F, false),
         Param.fresh("thin_flows.acceleration", "acceleration", 0.0F, 1.0F, 0.5F),
         Param.fresh("thin_flows.density", "density", 0.0F, 1.0F, 0.5F),
         Param.fresh("thin_flows.friction", "friction", 0.0F, 1.0F, 0.3F),
         Param.fresh("thin_flows.initial_water", "initial_water", 0.0F, 1.0F, 0.5F),
         Param.fresh("thin_flows.max_length", "max_length", 10.0F, 1200.0F, 100.0F),
         Param.fresh("thin_flows.evaporation", "evaporation", 0.0F, 1.0F, 0.2F),
         Param.fresh("thin_flows.transport", "transport", 0.0F, 2.0F, 1.0F),
         Param.fresh("thin_flows.erosion_mult", "erosion_mult", 0.0F, 6.0F, 1.0F),
         Param.fresh("thin_flows.deposition_mult", "deposition_mult", 0.0F, 2.0F, 1.0F)
      });
      GEN.put(Kind.WIDE_FLOWS, new Param[]{
         Param.linked("wide_flows.rain", "rain", 0.0F, 1.0F, 0, 0.1F, 0.6F, false),
         Param.fresh("wide_flows.inertia", "inertia", 0.0F, 1.0F, 0.2F),
         Param.fresh("wide_flows.initial_water", "initial_water", 0.0F, 1.0F, 0.5F),
         Param.fresh("wide_flows.transport", "transport", 0.0F, 2.0F, 1.0F),
         Param.fresh("wide_flows.sediment_loss", "sediment_loss", 0.0F, 1.0F, 0.1F),
         Param.fresh("wide_flows.erosion_mult", "erosion_mult", 0.0F, 6.0F, 1.0F),
         Param.fresh("wide_flows.deposition_mult", "deposition_mult", 0.0F, 2.0F, 1.0F)
      });
      GEN.put(Kind.EROSION, new Param[]{
         Param.linked("erosion.duration", "duration", 1.0F, 200.0F, 0, 5.0F, 40.0F, false),
         Param.fresh("erosion.valley_scale", "valley_scale", 1.0F, 4000.0F, 1000.0F),
         Param.fresh("erosion.downcutting", "downcutting", 0.0F, 3.0F, 0.4F),
         Param.fresh("erosion.hierarchy", "hierarchy", 0.0F, 1.0F, 0.85F),
         Param.fresh("erosion.meandering", "meandering", 0.0F, 1.0F, 0.6F),
         Param.fresh("erosion.detail", "detail", 0.0F, 3.0F, 0.25F),
         Param.fresh("erosion.fill_share", "fill_share", 0.0F, 1.0F, 0.9F),
         Param.fresh("erosion.ageing", "ageing", 0.0F, 1.0F, 0.2F)
      });
      GEN.put(Kind.ADD_SET, new Param[]{
         Param.choice("mode", "Mode", 0, "Add", "Set"),
         Param.fresh("add_set.offset", "offset", -64.0F, 256.0F, 20.0F)
      });
   }

   static final Param[] NONE = new Param[0];
   static final Param[] STRATA_PARAMS = {
      new Param("spacing", 2.0F, 64.0F, 12.0F), new Param("direction", 0.0F, 360.0F, 120.0F), new Param("tilt", 0.0F, 90.0F, 90.0F),
      new Param("width_min", 0.0F, 100.0F, 20.0F), new Param("width_max", 0.0F, 100.0F, 60.0F), new Param("rotation", 0.0F, 90.0F, 15.0F),
      new Param("iterations", 1.0F, 6.0F, 2.0F), new Param("octaves", 1.0F, 6.0F, 3.0F), new Param("lacunarity", 1.2F, 4.0F, 2.0F), new Param("gain", 0.1F, 0.9F, 0.5F),
      new Param("wobble", 0.0F, 100.0F, 0.0F), new Param("wobble_size", 16.0F, 512.0F, 96.0F)
   };

   /** The named settings a filter has besides the shared ones. */
   public static Param[] params(Kind kind) {
      return switch (kind) {
         case STRATA -> STRATA_PARAMS;
         case SWIRL -> SWIRL_PARAMS;
         case TERRACE_SIMPLE -> TERRACE_SIMPLE_PARAMS;
         case TERRACE_IRREGULAR -> TERRACE_IRREGULAR_PARAMS;
         case TERRACE_STEEP -> TERRACE_STEEP_PARAMS;
         default -> GEN.getOrDefault(kind, NONE);
      };
   }

   /** Filters whose named settings are all they have: the general size and shape sliders do nothing for them. */
   public static boolean ownSettings(Kind kind) {
      return GEN.containsKey(kind) || kind == Kind.STRATA || kind == Kind.SWIRL || kind == Kind.TERRACE_SIMPLE || kind == Kind.TERRACE_IRREGULAR || kind == Kind.TERRACE_STEEP;
   }

   /** How a control is shown to the player: slot 0 size, 1 shape, 2 and 3 the further two. Stored values stay 0 to 1. */
   public static float[] shown(Kind kind, int slot) {
      float[] r = switch (kind) {
         case TERRACE_SIMPLE, TERRACE_IRREGULAR, TERRACE_STEEP -> slot == 0 ? new float[]{4.0F, 44.0F} : null;
         case CLIFFS -> slot == 0 ? new float[]{12.0F, 56.0F} : null;
         case ROCKY_CLIFFS -> slot == 0 ? new float[]{10.0F, 40.0F} : null;
         case ROCKY_PLATEAUS -> slot == 0 ? new float[]{8.0F, 36.0F} : null;
         case LEDGES -> slot == 0 ? new float[]{4.0F, 24.0F} : null;
         case ROCKY_LAYERS -> slot == 0 ? new float[]{2.0F, 10.0F} : null;
         case SMOOTH -> slot == 0 ? new float[]{1.0F, 6.0F} : null;
         case BLOCKS -> slot == 0 ? new float[]{2.0F, 12.0F} : null;
         case HEXAGONS -> slot == 0 ? new float[]{3.0F, 12.0F} : null;
         case TALUS -> slot == 1 ? new float[]{15.0F, 45.0F} : null;
         case ANGLE_BREAK -> slot == 1 ? new float[]{10.0F, 50.0F} : null;
         case CANYON -> slot == 2 ? new float[]{-12.0F, 12.0F} : null;
         case DUNES -> slot == 0 ? new float[]{12.0F, 64.0F} : (slot == 1 ? new float[]{2.0F, 12.0F} : (slot == 2 ? new float[]{-180.0F, 180.0F} : null));
         case VORONOI -> slot == 0 ? new float[]{16.0F, 136.0F} : (slot == 1 ? new float[]{6.0F, 50.0F} : null);
         case SWIRL -> slot == 1 ? new float[]{-720.0F, 720.0F} : null;
         case ANGLE_BLUR, STREAKS -> slot == 1 ? new float[]{0.0F, 180.0F} : null;
         case WIND -> slot == 1 ? new float[]{0.0F, 360.0F} : null;
         case CRATER -> slot == 0 ? new float[]{40.0F, 160.0F} : (slot == 1 ? new float[]{4.0F, 22.0F} : null);
         case NOISE_BILLOW, NOISE_GABOR, NOISE_PERLIN, NOISE_PHASOR, NOISE_RIDGED, NOISE_SIMPLEX, NOISE_VALUE, NOISE_VORONOI, NOISE_WAVE, NOISE_WHITE ->
            slot == 1 ? new float[]{1.0F, 64.0F} : (slot == 2 ? new float[]{1.0F, 7.0F} : (slot == 3 ? new float[]{-1.0F, 1.0F} : null));
         default -> null;
      };
      if (r == null && slot == 2 && (kind == Kind.LEDGES || kind == Kind.ROCKY_LAYERS || kind == Kind.TERRACE_SIMPLE || kind == Kind.TERRACE_IRREGULAR
         || kind == Kind.TERRACE_STEEP || kind == Kind.CLIFFS || kind == Kind.ROCKY_CLIFFS || kind == Kind.ROCKY_PLATEAUS)) {
         r = new float[]{-1.0F, 1.0F};
      }

      return r != null ? r : new float[]{0.0F, 100.0F};
   }

   /** Where a filter's controls start when it is first switched on, for those whose middle setting would do nothing. */
   public static void defaults(Kind kind, FilterSettings.StackEntry e) {
      if (kind == Kind.SWIRL) {
         e.shape = 0.7F;
         e.size = 0.8F;
         e.a = 0.85F;
      }
   }
}
