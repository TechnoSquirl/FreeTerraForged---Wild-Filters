package etcodehome.freeterraforged.client.gui.screen.presetconfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.serialization.JsonOps;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.ResourceLocation;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.data.worldgen.preset.settings.SpawnType;
import etcodehome.freeterraforged.data.worldgen.preset.settings.WorldSettings;
import etcodehome.freeterraforged.registries.FTFRegistries;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.filter.CliffRelaxation;
import etcodehome.freeterraforged.world.worldgen.cell.filter.Erosion;
import etcodehome.freeterraforged.world.worldgen.cell.filter.Filter;
import etcodehome.freeterraforged.world.worldgen.cell.filter.FilterGrid;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.MountainRanges;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.RealLand;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.Terrain;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.Size;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.Filterable;
import etcodehome.freeterraforged.world.worldgen.densityfunction.tile.filter.TerrainStack;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noise;
import etcodehome.freeterraforged.world.worldgen.util.PosUtil;

/**
 * The Terrain Lab's preview: a 512 x 512 picture of a piece of land with the terrain filter stack run over it. The
 * land is a ready-made sample (mountains, hills, plains, coast) or the edited preset's own land around a point; it is
 * kept as it is before the stack (the Base), so a moved slider only runs the stack again. Drawn as a relief seen from a
 * corner or flat from above, coloured by height or by a guess at the surface, with the last edit's rises tinted orange
 * and its cuts blue.
 */
final class LabPreview extends AbstractWidget {
   /** The lands to try filters on: the real map, then one for each zone of the filter page (Mountains, Lowlands, Steep, Flat), then a coast. */
   static final String[] SAMPLES = {"Map", "Mountains", "Lowlands", "Steep", "Flat", "Coast"};
   /** Blocks across the preview. (Not more: 3000 would be 144 tiles of land to build and filter.) */
   static final int[] AREAS = {100, 250, 500, 1000, 2000};
   static volatile int sampleKind = 1;
   static volatile int areaIndex = 1;
   /** Coloured by height (0) or by surface (1). */
   static volatile int look = 0;
   static volatile int rotation = 0;
   static volatile boolean showBefore = false;
   static volatile boolean view3d = true;
   /** Tint the preview where the last change raised (orange) or lowered (blue) the land. */
   static volatile boolean showChanges = true;
   /** How far the "Map" land has been dragged away from the preset's spawn point, in blocks. */
   static volatile int panX;
   static volatile int panZ;

   private static final int SIZE = 512;
   private static final int TILE = 256;
   private static final int BORDER = 16;
   private static final int TOTAL = TILE + 2 * BORDER;
   private static final int BACKGROUND = 0xFF000000 | 42 << 16 | 31 << 8 | 24;

   private final PresetConfigScreen screen;
   private final PresetListPage.PresetEntry preset;
   private final DynamicTexture texture;
   private final ResourceLocation textureId;
   private final Object lock = new Object();
   private boolean dirty;
   private boolean closed;
   private boolean running;
   private CompletableFuture<Drawn> pending;
   private Job job;
   private String caption = "";
   private double dragX;
   private double dragY;
   private boolean dragging;
   /** Used by the job in hand only (jobs never overlap). */
   private volatile Base base;
   private volatile float[] lastHeights;
   private volatile String lastHeightsKey;
   private volatile float[] lastChange;

   /** A preset to be shown in place of what is set, while the mouse rests on it. */
   record Trial(String name, int group, int zone, String land, Map<String, FilterSettings.StackEntry> filters) {
      private boolean same(Trial o) {
         return o != null && this.name.equals(o.name) && this.group == o.group && this.zone == o.zone;
      }

      private String key(View view) {
         return this.group + "/" + this.zone + "/" + this.name + "/" + view;
      }
   }

   /** Which sample land fits a kind of ground, and the least a preset's land is shown of (blocks). */
   private static final int[] FITS = {1, 1, 2, 3, 4};
   private static final int WIDE = 768;
   /** The preset under the mouse, since when, when it was last there, and the one shown (or being made). */
   private Trial wanted;
   private long wantedSince, wantedSeen;
   private Trial trial;
   /** The trials' own land: the edited one's is kept. */
   private volatile Base trialBase;
   private Drawn own;
   private final Map<String, Drawn> trials = new LinkedHashMap<>();

   /** Told every frame the mouse rests on a preset. */
   void hover(Trial over) {
      long now = System.nanoTime();
      if (!over.same(this.wanted)) {
         this.wanted = over;
         this.wantedSince = now;
      }
      this.wantedSeen = now;
   }

   /** Goes over to the preset under the mouse once it has rested there a moment, and back when it has left. */
   private void follow() {
      long now = System.nanoTime();
      if (this.wanted != null && now - this.wantedSeen > 200_000_000L) {
         this.wanted = null;
         this.wantedSince = now;
      }
      if (this.wanted == null ? this.trial == null : this.wanted.same(this.trial)) {
         return;
      }
      if (now - this.wantedSince < (this.wanted == null ? 150_000_000L : 120_000_000L)) {
         return;
      }
      Trial was = this.trial;
      this.trial = this.wanted;
      if (this.job != null && (was != null || this.trial != null)) {
         this.job.cancelled = true;
         if (was == null) {
            // the edited filters' own picture was still being made: it is made when the mouse has left
            this.own = null;
         }
      }
      if (this.trial == null && this.own != null && !this.dirty) {
         this.show(this.own);
      } else if (this.trial == null) {
         this.dirty = true;
      } else {
         this.tryOut = true;
      }
   }

   /** A trial is to be drawn. */
   private boolean tryOut;

   private View trialView(Trial t) {
      boolean land = !t.land().isEmpty();
      return new View(FITS[Math.max(0, Math.min(4, t.zone()))], land ? Math.max(WIDE, AREAS[areaIndex]) : AREAS[areaIndex], look, rotation, false, !view3d, false, t.group(), 0, 0, 0);
   }

   /** The edited settings with the preset in its place, as a range that draws it has them. */
   private static void put(FilterSettings filters, Trial t) {
      String climate = TerrainStack.GROUPS[t.group()], ground = FilterSettings.ground(climate, TerrainStack.ZONES[t.zone()]);
      boolean real = !t.land().isEmpty() && !t.land().startsWith("made_");
      filters.stack.keySet().removeIf(k -> k.startsWith(ground + "/") || real && (k.startsWith(climate + "/") || k.startsWith(climate + "@")));
      t.filters().forEach((kind, entry) -> {
         FilterSettings.StackEntry e = entry.copy();
         e.where = TerrainStack.ZONES[t.zone()];
         filters.stack.put(ground + "/" + kind, e);
      });
      filters.land.clear();
   }

   LabPreview(PresetConfigScreen screen, PresetListPage.PresetEntry preset) {
      super(0, 0, 16, 16, CommonComponents.EMPTY);
      this.screen = screen;
      this.preset = preset;
      NativeImage image = new NativeImage(SIZE, SIZE, false);
      image.fillRect(0, 0, SIZE, SIZE, BACKGROUND);
      this.texture = new DynamicTexture(image);
      this.textureId = Minecraft.getInstance().getTextureManager().register("freeterraforged_lab_preview", this.texture);
   }

   boolean isClosed() {
      return this.closed;
   }

   void regenerate() {
      this.dirty = true;
      this.trials.clear();
   }

   /** What the picture is made from, read on the render thread when a job starts. */
   private record View(int kind, int across, int look, int rotation, boolean before, boolean flat, boolean changes, int climate, int slot, int panX, int panZ) {
   }

   private record Drawn(int[] pixels, String caption) {
   }

   private static final class Job {
      private volatile boolean cancelled;
      private volatile String stage = "";
      private volatile int total;
      private final AtomicInteger done = new AtomicInteger();

      private void check() {
         if (this.cancelled) {
            throw new CancellationException("lab preview closed");
         }
      }

      private void stage(String stage, int total) {
         this.done.set(0);
         this.total = total;
         this.stage = stage;
      }
   }

   /**
    * The land before the stack, g x g columns with a 16 block margin all round (w = g + 32 a side; column i lies at
    * world x originX + i). From the world it has been through FreeTerraForged's own cliff relaxation and erosion, as
    * a world's land has when the stack gets it.
    */
   private record Base(String key, int g, int originX, int originZ, float[] h, byte[] terrain, byte[] river, byte[] edge, byte[] temperature, byte[] moisture, byte[] mask, List<Terrain> palette, Levels levels, TerrainStack.HeightSource source, GeneratorContext context) {
   }

   /** The filtered land of one preview: g x g columns, heights and settled sediment in blocks. */
   private record Area(int g, float[] h, float[] sed, byte[] wet, Levels levels) {
   }

   /** One 256 block tile with its border, as FreeTerraForged's filters and the stack see it (see StackTiles). */
   private static final class Grid implements FilterGrid, Filterable {
      private static final Size BLOCKS = Size.of(TILE, BORDER);
      private final int x0;
      private final int z0;
      private final Cell[] cells;

      Grid(int x0, int z0, Cell[] cells) {
         this.x0 = x0;
         this.z0 = z0;
         this.cells = cells;
      }

      @Override
      public int getBlockX() {
         return this.x0;
      }

      @Override
      public int getBlockZ() {
         return this.z0;
      }

      @Override
      public int getSize() {
         return TILE;
      }

      @Override
      public int getBorder() {
         return BORDER;
      }

      @Override
      public int getTotalSize() {
         return TOTAL;
      }

      @Override
      public Size getBlockSize() {
         return BLOCKS;
      }

      @Override
      public Cell[] getBacking() {
         return this.cells;
      }

      @Override
      public Cell getCellRaw(int x, int z) {
         return x < 0 || x >= TOTAL || z < 0 || z >= TOTAL ? Cell.empty() : this.cells[z * TOTAL + x];
      }
   }

   private void poll() {
      if (this.pending != null && this.pending.isDone()) {
         try {
            Drawn made = this.pending.join();
            if (this.pendingTrial == null) {
               this.own = made;
               if (this.trial == null) {
                  this.show(made);
               }
            } else {
               if (this.trials.size() > 20) {
                  this.trials.remove(this.trials.keySet().iterator().next());
               }
               this.trials.put(this.pendingTrial, made);
               if (this.trial != null && this.pendingTrial.equals(this.trial.key(this.trialView(this.trial)))) {
                  this.show(made);
               }
            }
         } catch (RuntimeException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (!(cause instanceof CancellationException)) {
               FTFCommon.LOGGER.error("Could not draw the terrain lab preview", cause);
               this.caption = "Preview failed: " + cause;
            }
         }

         this.pending = null;
         this.job = null;
      }

      this.follow();
      if (this.pending == null && this.tryOut && this.trial != null && !this.closed) {
         this.tryOut = false;
         View view = this.trialView(this.trial);
         Drawn known = this.trials.get(this.trial.key(view));
         if (known != null) {
            this.show(known);
            return;
         }
         this.start(view, this.trial);
         return;
      }
      if (this.pending == null && this.dirty && this.trial == null && !this.closed) {
         this.dirty = false;
         this.start(new View(sampleKind, AREAS[areaIndex], look, rotation, showBefore, !view3d, showChanges, TerrainStack.editorGroup, TerrainStack.editorSlot, panX, panZ), null);
      }
   }

   /** What the picture in hand is of: a trial's key, or null for the edited settings. */
   private String pendingTrial;

   private void start(View view, Trial on) {
      {
         this.pendingTrial = on == null ? null : on.key(view);
         Preset edited;
         RegistryAccess.Frozen registries;
         long seed;
         try {
            Preset own = this.preset.getPreset().copy();
            edited = on == null ? own.acting() : own;
            registries = on != null ? null : this.screen.getSettings().worldgenLoadContext();
            seed = this.screen.getSettings().options().seed();
         } catch (RuntimeException e) {
            FTFCommon.LOGGER.error("Could not read the settings for the terrain lab preview", e);
            this.caption = "Preview failed: " + e;
            return;
         }

         if (on != null) {
            put(edited.filters(), on);
         }
         Job job = new Job();
         this.job = job;
         synchronized (this.lock) {
            this.running = true;
         }

         this.pending = CompletableFuture.supplyAsync(() -> {
            try {
               return on == null ? this.draw(job, edited, registries, seed, view) : this.drawTrial(job, edited, seed, view, on);
            } finally {
               synchronized (this.lock) {
                  this.running = false;
                  if (this.closed) {
                     this.releaseBase();
                  }
               }
            }
         }, Util.backgroundExecutor());
      }
   }

   private void releaseBase() {
      Base b = this.base;
      this.base = null;
      closeBase(b);
   }

   private static void closeBase(Base b) {
      if (b != null && b.context() != null) {
         try {
            b.context().close();
         } catch (RuntimeException e) {
            FTFCommon.LOGGER.error("Could not close the terrain lab's generator", e);
         }
      }
   }

   private void show(Drawn drawn) {
      if (!this.closed) {
         NativeImage pixels = this.texture.getPixels();
         int[] colors = drawn.pixels();
         if (pixels != null) {
            for (int z = 0; z < SIZE; z++) {
               for (int x = 0; x < SIZE; x++) {
                  pixels.setPixelRGBA(x, z, colors[z * SIZE + x]);
               }
            }

            this.texture.upload();
         }

         this.caption = drawn.caption();
      }
   }

   /** Stops the job in hand and lets go of the picture and the generator. The widget cannot be used afterwards. */
   void close() {
      if (this.closed) {
         return;
      }

      synchronized (this.lock) {
         this.closed = true;
         if (this.job != null) {
            this.job.cancelled = true;
         }

         if (!this.running) {
            this.releaseBase();
         }
      }

      this.job = null;
      this.pending = null;
      Minecraft.getInstance().getTextureManager().release(this.textureId);
   }

   private Drawn drawTrial(Job job, Preset edited, long seed, View view, Trial on) {
      job.check();
      int grid = Math.max(TILE, (view.across() + TILE - 1) / TILE * TILE);
      WorldSettings.Properties properties = edited.world().properties;
      String land = on.land().isEmpty() || !RealLand.has(on.land()) ? null : on.land();
      String key = "trial/" + view.kind() + "/" + land + "/" + grid + "/" + properties.terrainScaleFactor() + "/" + properties.seaLevel + "/" + properties.worldHeight + "/" + properties.worldDepth;
      Base b = this.trialBase;
      if (b == null || !key.equals(b.key())) {
         job.stage("land", 0);
         b = sampleLand(key, view.kind(), grid, new Levels(properties), land);
         this.trialBase = b;
      }
      job.check();
      Area area = filterArea(b, job, edited.filters(), seed, true, view.climate(), 0);
      job.check();
      job.stage("picture", 0);
      int[] pixels = picture(area, view.across(), view.rotation(), view.look(), view.climate(), null, view.flat());
      return new Drawn(pixels, on.name() + " - " + view.across() + " blocks - " + TerrainStack.GROUP_NAMES[Math.max(0, Math.min(6, view.climate()))]);
   }

   private Drawn draw(Job job, Preset edited, RegistryAccess.Frozen registries, long seed, View view) {
      long start = System.nanoTime();
      job.check();
      int grid = Math.max(TILE, (view.across() + TILE - 1) / TILE * TILE);
      WorldSettings.Properties properties = edited.world().properties;
      Base b = this.base;
      if (view.kind() > 0) {
         String key = "sample/" + view.kind() + "/" + grid + "/" + properties.terrainScaleFactor() + "/" + properties.seaLevel + "/" + properties.worldHeight + "/" + properties.worldDepth;
         if (b == null || !key.equals(b.key())) {
            this.base = null;
            closeBase(b);
            job.stage("Making the sample land", 0);
            b = sampleLand(key, view.kind(), grid, new Levels(properties), null);
            this.base = b;
         }
      } else {
         String key = mapKey(edited, seed, grid, view);
         if (b == null || key == null || !key.equals(b.key())) {
            this.base = null;
            closeBase(b);
            job.stage("Building the generator", 0);
            HolderLookup.Provider provider = edited.buildPreviewLookups(registries);
            HolderGetter<Preset> presets = provider.lookupOrThrow(FTFRegistries.PRESET);
            HolderGetter<Noise> noises = provider.lookupOrThrow(FTFRegistries.NOISE);
            Preset prepared = presets.getOrThrow(Preset.KEY).value();
            GeneratorContext context = GeneratorContext.makeUncached(prepared, noises, seed, 4, 0, 4);
            try {
               job.check();
               b = mapLand(key, job, context, prepared, grid, view);
            } catch (RuntimeException | Error e) {
               try {
                  context.close();
               } catch (RuntimeException closing) {
                  e.addSuppressed(closing);
               }

               throw e;
            }

            this.base = b;
         }
      }

      job.check();
      Area area = filterArea(b, job, edited.filters(), seed, !view.before(), view.climate(), view.slot());
      // what the last change did: these heights against the previous preview's, over the same land; kept while
      // nothing changes (turning or resizing the view), so the overlay stays until the next edit
      float[] change = null;
      String key = b.key() + "/" + b.g() + "/" + view.before();
      float[] before = this.lastHeights;
      if (before != null && key.equals(this.lastHeightsKey) && before.length == area.h().length) {
         float[] d = new float[before.length];
         float most = 0.0F;
         for (int i = 0; i < d.length; i++) {
            d[i] = area.h()[i] - before[i];
            most = Math.max(most, Math.abs(d[i]));
         }

         change = most < 0.01F ? this.lastChange : d;
      }

      this.lastHeights = area.h();
      this.lastHeightsKey = key;
      this.lastChange = change;
      job.check();
      job.stage("Drawing", 0);
      int[] pixels = picture(area, view.across(), view.rotation(), view.look(), view.climate(), view.changes() ? change : null, view.flat());
      String where = view.kind() > 0 ? SAMPLES[view.kind()] : "Map " + (b.originX() + BORDER + b.g() / 2) + ", " + (b.originZ() + BORDER + b.g() / 2);
      String text = where + " - " + view.across() + " blocks - " + TerrainStack.GROUP_NAMES[Math.max(0, Math.min(6, view.climate()))] + (view.before() ? " - before the filters" : "") + " - " + (System.nanoTime() - start) / 1000000L + " ms";
      return new Drawn(pixels, text);
   }

   private static String mapKey(Preset edited, long seed, int grid, View view) {
      try {
         JsonElement json = Preset.DIRECT_CODEC.encodeStart(JsonOps.INSTANCE, edited).getOrThrow();
         json.getAsJsonObject().remove("filters");
         // the test plots are a filter setting that changes the land itself
         return "map/" + grid + "/" + seed + "/" + view.panX() + "/" + view.panZ() + "/" + edited.filters().testPlots + "/" + json;
      } catch (RuntimeException e) {
         return null;
      }
   }

   private static float hash2(int x, int z, int salt) {
      int h = x * 374761393 + z * 668265263 + salt * 1274126177;
      h = (h ^ h >>> 13) * 1274126177;
      return (float)((h ^ h >>> 16) & 0xFFFFFF) / 16777215.0F;
   }

   private static float valueNoise(float x, float z, int salt) {
      int x0 = (int)Math.floor((double)x);
      int z0 = (int)Math.floor((double)z);
      float fx = x - (float)x0;
      float fz = z - (float)z0;
      fx = fx * fx * (3.0F - 2.0F * fx);
      fz = fz * fz * (3.0F - 2.0F * fz);
      float a = hash2(x0, z0, salt) + (hash2(x0 + 1, z0, salt) - hash2(x0, z0, salt)) * fx;
      float b = hash2(x0, z0 + 1, salt) + (hash2(x0 + 1, z0 + 1, salt) - hash2(x0, z0 + 1, salt)) * fx;
      return a + (b - a) * fz;
   }

   /** 0..1; ridged gives sharp crests. */
   private static float fbm(float x, float z, float scale, int octaves, boolean ridged, int salt) {
      float sum = 0.0F;
      float amp = 1.0F;
      float total = 0.0F;

      for (int o = 0; o < octaves; o++) {
         float v = valueNoise(x / scale, z / scale, salt + o * 17);
         if (ridged) {
            v = 1.0F - Math.abs(v * 2.0F - 1.0F);
            v *= v;
         }

         sum += v * amp;
         total += amp;
         amp *= 0.5F;
         scale *= 0.5F;
      }

      return sum / total;
   }

   /** Ready-made land to try filters on: 1 mountains, 2 lowlands (rolling hills), 3 steep, 4 flat, 5 coast. Not taken from the world. Blocks. */
   private static float sampleHeight(int kind, String land, float x, float z, Levels levels) {
      float sea = levels.water / levels.unit;
      if (land != null) {
         // (of those cut from our own worlds the middle, or what there is to see: the volcano)
         boolean volcano = land.equals("made_fantasy_hot_wet");
         float cx = volcano ? 2150.0F : land.startsWith("made_") ? land.endsWith("_low") ? 900.0F : 1600.0F : 600.0F, cz = volcano ? 520.0F : cx;
         return Math.max(4.0F, Math.min((float)levels.worldHeight - 2.0F, sea + RealLand.show(land, x + cx, z + cz)));
      }
      float room = (float)levels.worldHeight - 6.0F - sea;
      float h;
      if (kind == 1) {
         float ridge = fbm(x, z, 170.0F, 3, true, 11);
         float range = fbm(x, z, 900.0F, 2, false, 13);
         float mass = fbm(x, z, 210.0F, 2, false, 12) * (0.35F + 0.65F * Math.min(1.0F, range * 1.7F));
         h = sea + 14.0F + Math.min(room - 14.0F, 185.0F) * (0.25F * mass + 0.75F * ridge * (0.45F + 0.55F * mass));
      } else if (kind == 2) {
         h = sea + 8.0F + 62.0F * fbm(x, z, 95.0F, 4, false, 21) * (0.4F + 0.9F * fbm(x, z, 700.0F, 2, false, 23)) + 10.0F * fbm(x, z, 40.0F, 2, true, 22);
      } else if (kind == 3) {
         // steep ground below mountain height: sharp ridges and deep cuts, slopes past the steep line almost everywhere
         float ridges = fbm(x, z, 60.0F, 3, true, 51);
         float mass = fbm(x, z, 260.0F, 2, false, 52);
         h = sea + 6.0F + 82.0F * ridges * (0.55F + 0.45F * mass) + 6.0F * fbm(x, z, 18.0F, 2, true, 53);
      } else if (kind == 4) {
         h = sea + 5.0F + 16.0F * fbm(x, z, 130.0F, 3, false, 31) + 3.0F * fbm(x, z, 24.0F, 2, false, 32);
      } else {
         float inland = (x + 0.6F * z) / 410.0F + 0.35F * (fbm(x, z, 110.0F, 3, false, 41) - 0.5F);
         h = sea - 18.0F + 95.0F * Math.max(0.0F, Math.min(1.6F, inland)) * (0.5F + fbm(x, z, 70.0F, 4, false, 42));
      }

      return Math.max(4.0F, Math.min((float)levels.worldHeight - 2.0F, h));
   }

   private static Base sampleLand(String key, int kind, int g, Levels levels, String land) {
      int w = g + 2 * BORDER;
      float[] heights = new float[w * w];
      byte[] terrains = new byte[w * w];
      byte[] rivers = new byte[w * w];
      List<Terrain> palette = new ArrayList<>();
      palette.add(kind == 1 ? TerrainType.MOUNTAINS_1 : (kind == 4 ? TerrainType.FLATS : TerrainType.HILLS));
      palette.add(TerrainType.COAST);
      float sea = levels.water / levels.unit;
      // the same land whatever the area: a bigger area shows more of it around the same middle
      int shift = 128 - w / 2;
      IntStream.range(0, w).parallel().forEach(zi -> {
         for (int xi = 0; xi < w; xi++) {
            float h = sampleHeight(kind, land, (float)(xi + shift), (float)(zi + shift), levels);
            heights[zi * w + xi] = h;
            terrains[zi * w + xi] = (byte)(kind == 5 && h <= sea + 3.0F ? 1 : 0);
            rivers[zi * w + xi] = 127;
         }
      });
      // column i lies at world x i - 16
      TerrainStack.HeightSource source = (x, z) -> sampleHeight(kind, land, x + (float)BORDER + (float)shift, z + (float)BORDER + (float)shift, levels) * levels.unit;
      return new Base(key, g, -BORDER, -BORDER, heights, terrains, rivers, null, null, null, null, palette, levels, source, null);
   }

   private static int paletteIndex(List<Terrain> palette, Terrain terrain) {
      synchronized (palette) {
         int i = palette.indexOf(terrain);
         if (i < 0 && palette.size() < 120) {
            palette.add(terrain);
            i = palette.size() - 1;
         }

         return Math.max(0, i);
      }
   }

   private static byte unit(float value, float scale) {
      return (byte)Math.round(Math.max(0.0F, Math.min(1.0F, value)) * scale);
   }

   private static final ThreadLocal<Cell> SAMPLE = ThreadLocal.withInitial(Cell::new);

   private static void ground(Heightmap heightmap, Cell cell, float x, float z) {
      heightmap.applyTerrain(cell, x, z);
      heightmap.applyRivers(cell, x, z, heightmap.continent().getRivermap(cell));
   }

   /** The edited preset's own land around a point, as it is when the stack gets it. */
   private static Base mapLand(String key, Job job, GeneratorContext context, Preset prepared, int g, View view) {
      Heightmap heightmap = context.heightmap;
      WorldSettings.Properties properties = prepared.world().properties;
      int centerX = 0;
      int centerZ = 0;
      if (properties.spawnType == SpawnType.CONTINENT_CENTER) {
         long center = heightmap.continent().getNearestCenter(0.0F, 0.0F);
         centerX = PosUtil.unpackLeft(center);
         centerZ = PosUtil.unpackRight(center);
      } else if (properties.spawnType == SpawnType.USER_SELECTED) {
         centerX = properties.spawnX;
         centerZ = properties.spawnZ;
      }

      int w = g + 2 * BORDER;
      int originX = centerX + view.panX() - w / 2;
      int originZ = centerZ + view.panZ() - w / 2;
      float[] heights = new float[w * w];
      byte[] terrains = new byte[w * w];
      byte[] rivers = new byte[w * w];
      byte[] edges = new byte[w * w];
      byte[] temperatures = new byte[w * w];
      byte[] moistures = new byte[w * w];
      byte[] masks = new byte[w * w];
      List<Terrain> palette = new ArrayList<>();
      Levels levels = context.levels;
      // FreeTerraForged's own height filters, which a world runs on the tile ahead of the stack
      Filter[] own = {CliffRelaxation.factory(context, 1).apply(0), Erosion.factory(context).apply(0), CliffRelaxation.factory(context, 2).apply(0)};
      int tiles = g / TILE;
      job.stage("Building the land", tiles * tiles * TOTAL);
      IntStream.range(0, tiles * tiles).parallel().forEach(t -> {
         int tx = t % tiles;
         int tz = t / tiles;
         int x0 = originX + tx * TILE;
         int z0 = originZ + tz * TILE;
         Cell[] cells = new Cell[TOTAL * TOTAL];
         for (int z = 0; z < TOTAL; z++) {
            job.check();
            for (int x = 0; x < TOTAL; x++) {
               Cell cell = new Cell();
               heightmap.apply(cell, (float)(x0 + x), (float)(z0 + z), true);
               cells[z * TOTAL + x] = cell;
            }

            job.done.incrementAndGet();
         }

         Grid grid = new Grid(x0, z0, cells);
         for (Filter filter : own) {
            job.check();
            filter.apply(grid, x0, z0, 1);
         }

         for (int z = 0; z < TOTAL; z++) {
            int bz = tz * TILE + z;
            for (int x = 0; x < TOTAL; x++) {
               int bx = tx * TILE + x;
               boolean inner = x >= BORDER && x < BORDER + TILE && z >= BORDER && z < BORDER + TILE;
               boolean margin = bx < BORDER || bx >= BORDER + g || bz < BORDER || bz >= BORDER + g;
               if (!inner && !margin) {
                  // the inside of a neighbouring tile, which writes it itself
                  continue;
               }

               Cell cell = cells[z * TOTAL + x];
               int i = bz * w + bx;
               heights[i] = cell.height / levels.unit;
               terrains[i] = (byte)paletteIndex(palette, cell.terrain);
               rivers[i] = unit(cell.riverMask, 127.0F);
               edges[i] = unit(cell.terrainRegionEdge, 127.0F);
               // FreeTerraForged's climate runs -1..1, the stack reads 0..1
               temperatures[i] = unit(0.5F + 0.5F * cell.temperature, 127.0F);
               moistures[i] = unit(0.5F + 0.5F * cell.moisture, 127.0F);
               masks[i] = (byte)(cell.erosionMask ? 1 : 0);
            }
         }
      });
      TerrainStack.HeightSource source = (x, z) -> {
         Cell cell = SAMPLE.get().reset();
         ground(heightmap, cell, x, z);
         return cell.height;
      };
      return new Base(key, g, originX, originZ, heights, terrains, rivers, edges, temperatures, moistures, masks, palette, levels, source, context);
   }

   /** Runs the stack over the base, 256 blocks at a time with the same 16 block border a world's tiles have. */
   private static Area filterArea(Base b, Job job, FilterSettings filters, long seed, boolean filtered, int climate, int slot) {
      int g = b.g();
      int w = g + 2 * BORDER;
      Levels levels = b.levels();
      float water = levels.water / levels.unit;
      float[] outH = new float[g * g];
      float[] outSed = new float[g * g];
      byte[] outWet = new byte[g * g];
      int tiles = g / TILE;
      TerrainStack stack = null;
      if (filtered) {
         // the stack treats the whole picture as the climate being edited
         TerrainStack.PREVIEW_GROUP.set(climate);
         TerrainStack.PREVIEW_SLOT.set(slot);
         try {
            stack = new TerrainStack(filters, levels, (int)seed);
         } finally {
            TerrainStack.PREVIEW_GROUP.remove();
            TerrainStack.PREVIEW_SLOT.remove();
         }

         if (b.context() != null) {
            Heightmap heightmap = b.context().heightmap;
            int originX = b.originX();
            int originZ = b.originZ();
            stack.climate((x, z, reach, out) -> {
               int ix = Math.max(0, Math.min(w - 1, Math.round(x) - originX));
               int iz = Math.max(0, Math.min(w - 1, Math.round(z) - originZ));
               out[0] = (float)b.temperature()[iz * w + ix] / 127.0F;
               out[1] = (float)b.moisture()[iz * w + ix] / 127.0F;
               out[2] = 1.0F;
               out[3] = x;
               out[4] = z;
               out[20] = 1.0F;
               return 1;
            });
            stack.ground((cell, x, z) -> ground(heightmap, cell, x, z));
         }
      }

      // a preset with a real place's land: the same land a world's ranges get, over the preview's own
      String climateName = TerrainStack.GROUPS[Math.max(0, Math.min(6, climate))];
      String low = TerrainStack.editorZone == 2 ? filters.land.get(climateName + "@lowlands") : null;
      String place = !filtered || b.context() == null ? null : low != null ? low : filters.land.get(FilterSettings.presetGroup(climateName, slot));
      RealLand real = place == null ? null : new RealLand(
         new MountainRanges(b.context()), (x, z) -> place, (int)b.context().seed.root(), levels.unit, levels.water
      );
      TerrainStack.HeightSource source = real == null ? b.source() : (x, z) -> {
         Cell cell = SAMPLE.get().reset();
         Heightmap heightmap = b.context().heightmap;
         heightmap.applyTerrain(cell, x, z);
         real.apply(cell, x, z);
         heightmap.applyRivers(cell, x, z, heightmap.continent().getRivermap(cell));
         return cell.height;
      };
      if (real != null && stack != null) {
         stack.ground((cell, x, z) -> {
            Heightmap heightmap = b.context().heightmap;
            heightmap.applyTerrain(cell, x, z);
            real.apply(cell, x, z);
            heightmap.applyRivers(cell, x, z, heightmap.continent().getRivermap(cell));
         });
      }

      TerrainStack run = stack;
      job.stage(filtered ? "Running the filters" : "Reading the land", tiles * tiles);
      IntStream.range(0, tiles * tiles).parallel().forEach(t -> {
         job.check();
         int tx = t % tiles;
         int tz = t / tiles;
         Cell[] cells = new Cell[TOTAL * TOTAL];

         for (int z = 0; z < TOTAL; z++) {
            for (int x = 0; x < TOTAL; x++) {
               int i = (tz * TILE + z) * w + tx * TILE + x;
               Cell cell = new Cell();
               cell.terrain = b.palette().get(b.terrain()[i]);
               cell.temperature = b.temperature() != null ? (float)b.temperature()[i] / 127.0F : 0.5F;
               cell.moisture = b.moisture() != null ? (float)b.moisture()[i] / 127.0F : 0.5F;
               cell.riverMask = (float)b.river()[i] / 127.0F;
               cell.terrainRegionEdge = b.edge() != null ? (float)b.edge()[i] / 127.0F : 0.0F;
               cell.erosionMask = b.mask() != null && b.mask()[i] != 0;
               cell.height = real == null ? b.h()[i] * levels.unit : source.height(b.originX() + tx * TILE + x, b.originZ() + tz * TILE + z);
               cells[z * TOTAL + x] = cell;
            }
         }

         if (run != null) {
            Grid grid = new Grid(b.originX() + tx * TILE, b.originZ() + tz * TILE, cells);
            run.apply(grid, source);
            job.check();
            run.gullies(grid, source);
            run.addons().forEach(addon -> addon.shape(grid));
         }

         for (int z = 0; z < TILE; z++) {
            for (int x = 0; x < TILE; x++) {
               Cell cell = cells[(z + BORDER) * TOTAL + x + BORDER];
               int o = (tz * TILE + z) * g + tx * TILE + x;
               float v = cell.height / levels.unit;
               outH[o] = v;
               outSed[o] = cell.sediment / levels.unit;
               outWet[o] = (byte)(v <= water || cell.terrain.isRiver() || cell.terrain.isLake() || cell.addonWater > 0.0F ? 1 : 0);
            }
         }

         job.done.incrementAndGet();
      });
      return new Area(g, outH, outSed, outWet, levels);
   }

   private static int source(int x, int z, int n, int rot) {
      return switch (rot & 3) {
         case 1 -> (n - 1 - x) * n + z;
         case 2 -> (n - 1 - z) * n + (n - 1 - x);
         case 3 -> x * n + (n - 1 - z);
         default -> z * n + x;
      };
   }

   private static final int[][] GROUND = {
      {96, 150, 70}, {150, 160, 130}, {78, 112, 84}, {150, 165, 85}, {70, 150, 60}, {222, 202, 142}, {50, 140, 52}
   };
   private static final int[][] ROCK = {
      {125, 125, 128}, {118, 120, 126}, {112, 116, 122}, {130, 128, 124}, {122, 124, 122}, {184, 104, 62}, {108, 114, 104}
   };
   private static final int[][] SEDIMENT = {
      {146, 122, 92}, {152, 148, 142}, {134, 120, 104}, {160, 140, 104}, {132, 108, 80}, {238, 224, 176}, {112, 86, 60}
   };
   /** Blocks above the sea where snow starts in each climate; 0 = never. */
   private static final int[] SNOW_LINE = {150, 40, 30, 150, 140, 0, 0};

   /**
    * The middle n x n columns of an area, 512 x 512 pixels: a lit relief seen from a corner, or flat from above. look 0
    * colours by height; look 1 by a guess at the surface: rock where steep, sediment where the filters laid it down,
    * snow up high, sand at the shore, the climate's ground elsewhere.
    */
   private static int[] picture(Area area, int n, int rot, int look, int climate, float[] change, boolean flat) {
      int size = SIZE;
      int[] out = new int[size * size];
      Arrays.fill(out, BACKGROUND);
      int g = area.g();
      n = Math.min(n, g);
      int off = (g - n) / 2;
      Levels levels = area.levels();
      float water = levels.water / levels.unit;
      float[] h = new float[n * n];
      float[] sed = new float[n * n];
      byte[] wetAt = new byte[n * n];
      float[] moved = change == null ? null : new float[n * n];
      float min = Float.MAX_VALUE;
      float max = -Float.MAX_VALUE;

      for (int z = 0; z < n; z++) {
         for (int x = 0; x < n; x++) {
            int from = source(x, z, n, rot);
            int i = (from / n + off) * g + from % n + off;
            float v = Math.max(water, area.h()[i]);
            h[z * n + x] = v;
            sed[z * n + x] = area.sed()[i];
            wetAt[z * n + x] = area.wet()[i];
            if (moved != null) {
               moved[z * n + x] = change[i];
            }

            min = Math.min(min, v);
            max = Math.max(max, v);
         }
      }

      float span = Math.max(1.0F, max - min);
      float k = 256.0F / (float)n;
      int step = Math.max(1, n / (flat ? 512 : 384));
      int thick = (int)Math.ceil((double)(k * (float)step)) + 1;
      float vertical = Math.min(200.0F / span, k * (float)Math.max(1.0, Math.sqrt((double)n / 256.0)));
      float y0 = (float)size - 24.0F - (float)(2 * n) * 0.5F * k;
      float colorSpan = Math.max(span, 48.0F);
      float[][] ramp = {{55.0F, 150.0F, 60.0F}, {120.0F, 185.0F, 50.0F}, {205.0F, 205.0F, 45.0F}, {235.0F, 150.0F, 40.0F}, {215.0F, 80.0F, 45.0F}};
      climate = Math.max(0, Math.min(6, climate));

      for (int z = 0; z < n; z += step) {
         for (int x = 0; x < n; x += step) {
            int i = z * n + x;
            float v = h[i];
            boolean wet = wetAt[i] != 0;
            int xa = Math.max(0, x - step);
            int xb = Math.min(n - 1, x + step);
            int za = Math.max(0, z - step);
            int zb = Math.min(n - 1, z + step);
            float gx = (h[z * n + xb] - h[z * n + xa]) / (float)Math.max(1, xb - xa);
            float gz = (h[zb * n + x] - h[za * n + x]) / (float)Math.max(1, zb - za);
            float slope = (float)Math.sqrt((double)(gx * gx + gz * gz));
            float light = (0.6F + 0.5F * gx + 0.35F * gz) / (float)Math.sqrt((double)(1.0F + gx * gx + gz * gz));
            float shade = Math.max(0.45F, Math.min(1.25F, 0.4F + light));
            float r;
            float gr;
            float b;
            if (wet) {
               r = 45.0F;
               gr = 135.0F;
               b = 215.0F;
               shade = 1.0F;
            } else if (look == 1) {
               int[] c;
               float above = v - water;
               if (SNOW_LINE[climate] > 0 && above > (float)SNOW_LINE[climate] && slope < 1.3F) {
                  c = new int[]{240, 245, 250};
               } else if (slope > 0.9F) {
                  c = ROCK[climate];
               } else if (sed[i] > 1.5F) {
                  c = SEDIMENT[climate];
               } else if (above < 3.0F) {
                  c = new int[]{226, 212, 162};
               } else {
                  c = GROUND[climate];
               }

               r = (float)c[0];
               gr = (float)c[1];
               b = (float)c[2];
            } else {
               float f = Math.max(0.0F, Math.min(0.999F, (v - min) / colorSpan)) * 4.0F;
               int s0 = (int)f;
               float a = f - (float)s0;
               r = ramp[s0][0] + (ramp[s0 + 1][0] - ramp[s0][0]) * a;
               gr = ramp[s0][1] + (ramp[s0 + 1][1] - ramp[s0][1]) * a;
               b = ramp[s0][2] + (ramp[s0 + 1][2] - ramp[s0][2]) * a;
            }

            if (moved != null && Math.abs(moved[i]) >= 0.5F) {
               // the last change: orange where the land rose, blue where it was cut down, stronger the more it moved
               float d = moved[i];
               float t = Math.min(0.75F, 0.3F + Math.abs(d) / 16.0F);
               float tr = d > 0.0F ? 255.0F : 60.0F, tg = d > 0.0F ? 140.0F : 170.0F, tb = d > 0.0F ? 20.0F : 255.0F;
               r = r + (tr - r) * t;
               gr = gr + (tg - gr) * t;
               b = b + (tb - b) * t;
            }

            int top = 0xFF000000 | Math.min(255, (int)(b * shade)) << 16 | Math.min(255, (int)(gr * shade)) << 8 | Math.min(255, (int)(r * shade));
            if (flat) {
               int px0 = x * size / n;
               int px1 = Math.max(px0 + 1, Math.min(size, (x + step) * size / n));
               int py0 = z * size / n;
               int py1 = Math.max(py0 + 1, Math.min(size, (z + step) * size / n));
               for (int py = py0; py < py1 && py < size; py++) {
                  for (int px = px0; px < px1 && px < size; px++) {
                     out[py * size + px] = top;
                  }
               }

               continue;
            }

            int side = 0xFF000000 | (int)(b * 0.5F) << 16 | (int)(gr * 0.5F) << 8 | (int)(r * 0.5F);
            float ground = y0 + (float)(x + z) * 0.5F * k;
            int sx = (int)((float)(x - z) * k + 256.0F);
            int yTop = (int)(ground - (v - min) * vertical);
            int yBase = (int)(ground + 10.0F);

            for (int px = sx; px < sx + thick; px++) {
               if (px >= 0 && px < size) {
                  for (int py = Math.max(0, yTop); py <= yBase && py < size; py++) {
                     out[py * size + px] = py < yTop + thick ? top : side;
                  }
               }
            }
         }
      }

      return out;
   }

   @Override
   protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
      if (this.closed) {
         return;
      }

      this.poll();
      int x = this.getX();
      int y = this.getY();
      RenderSystem.enableBlend();
      graphics.blit(this.textureId, x, y, 0.0F, 0.0F, this.width, this.height, this.width, this.height);
      Font font = Minecraft.getInstance().font;
      String text = this.caption;
      if (sampleKind == 0 && !text.isEmpty()) {
         text = text + " - drag to move";
      }

      if (font.width(text) > this.width) {
         text = font.plainSubstrByWidth(text, Math.max(0, this.width - font.width(".."))) + "..";
      }

      graphics.drawString(font, text, x, y + this.height + 3, 0xFFC8C8D0, false);
      Job job = this.job;
      if (this.pending != null && job != null) {
         int total = job.total;
         String working = (this.pendingTrial != null && this.trial != null ? "Building preview of " + this.trial.name() + ": " : "Working: ") + job.stage + (total > 0 ? " " + Math.min(100, job.done.get() * 100 / total) + "%" : "");
         graphics.fill(x + 2, y + 2, x + 8 + font.width(working), y + 14, 0xC0101014);
         graphics.drawString(font, working, x + 5, y + 4, 0xFFFFE08A, false);
      } else if (this.trial != null) {
         String shown = "Preview: " + this.trial.name();
         graphics.fill(x + 2, y + 2, x + 8 + font.width(shown), y + 14, 0xC0101014);
         graphics.drawString(font, shown, x + 5, y + 4, 0xFFB6E07A, false);
      } else if (this.dragging && sampleKind == 0) {
         String moving = "Release to move the map";
         graphics.fill(x + 2, y + 2, x + 8 + font.width(moving), y + 14, 0xC0101014);
         graphics.drawString(font, moving, x + 5, y + 4, 0xFFFFE08A, false);
      }
   }

   @Override
   public void playDownSound(SoundManager sounds) {
   }

   @Override
   public void onClick(double mouseX, double mouseY) {
      this.dragX = 0.0;
      this.dragY = 0.0;
      this.dragging = false;
   }

   @Override
   protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
      this.dragX += dragX;
      this.dragY += dragY;
      this.dragging = Math.abs(this.dragX) + Math.abs(this.dragY) > 3.0;
   }

   /** The map follows the pointer: a drag over the picture is turned back into blocks east and south. */
   @Override
   public void onRelease(double mouseX, double mouseY) {
      if (this.dragging && sampleKind == 0 && this.width > 0) {
         int n = AREAS[areaIndex];
         double px = this.dragX * (double)SIZE / (double)this.width;
         double py = this.dragY * (double)SIZE / (double)this.width;
         double dx;
         double dz;
         if (view3d) {
            double k = 256.0 / (double)n;
            dx = (px / k + 2.0 * py / k) * 0.5;
            dz = (2.0 * py / k - px / k) * 0.5;
         } else {
            dx = px * (double)n / (double)SIZE;
            dz = py * (double)n / (double)SIZE;
         }

         double sx;
         double sz;
         switch (rotation & 3) {
            case 1 -> {
               sx = dz;
               sz = -dx;
            }
            case 2 -> {
               sx = -dx;
               sz = -dz;
            }
            case 3 -> {
               sx = -dz;
               sz = dx;
            }
            default -> {
               sx = dx;
               sz = dz;
            }
         }

         panX -= (int)Math.round(sx);
         panZ -= (int)Math.round(sz);
         this.regenerate();
      }

      this.dragging = false;
      this.dragX = 0.0;
      this.dragY = 0.0;
   }

   @Override
   protected void updateWidgetNarration(NarrationElementOutput output) {
   }
}
