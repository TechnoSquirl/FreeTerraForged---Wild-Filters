package etcodehome.freeterraforged.world.worldgen.surface.rule;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import etcodehome.freeterraforged.world.worldgen.FTFRandomState;
import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.IChunkCellsHolder;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddon;
import etcodehome.freeterraforged.world.worldgen.addon.LandAddons;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import etcodehome.freeterraforged.world.worldgen.noise.NoiseUtil;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noises;
import org.jetbrains.annotations.Nullable;

import com.google.common.collect.ImmutableList;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.SurfaceRules.Context;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noise;
import etcodehome.freeterraforged.world.worldgen.surface.FTFSurfaceSystem;

public record StrataRule(ResourceLocation name, Holder<Noise> selector, List<Strata> strata, int iterations) implements SurfaceRules.RuleSource {
	public static final MapCodec<StrataRule> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			ResourceLocation.CODEC.fieldOf("name").forGetter(StrataRule::name),
			Noise.CODEC.fieldOf("selector").forGetter(StrataRule::selector),
			Strata.CODEC.listOf().fieldOf("strata").forGetter(StrataRule::strata),
			Codec.INT.fieldOf("iterations").forGetter(StrataRule::iterations)
	).apply(instance, StrataRule::new));

	public StrataRule {
		strata = ImmutableList.copyOf(strata);
	}

	/** Below this height our beds place nothing. */
	static final int MIN_Y = 8;
	/** How much of the land sees a given bed pinched out (and as much again sees it at its full thickness). */
	static final float TAPER_LOW = 0.3F;
	/** The share of beds that are hard and stand out as ledges where the ground slopes (0..1). */
	public static final float HARD_SHARE = 0.4F;

	/** The beds of the world being generated, so features can ask which bed lies at a height (see probe). */
	private record Active(StrataRule rule, Noise selector, List<List<Layer>> beds) {
	}

	private static volatile Active ACTIVE;
	private static final ThreadLocal<Source> PROBE = new ThreadLocal<>();

	/** Whether our beds are laid in this world (otherwise FreeTerraForged's own layers). */
	public static boolean bedsOn(Context ctx) {
		return bedsOn((Object) ctx.randomState instanceof FTFRandomState state ? state.generatorContext() : null);
	}

	public static boolean bedsOn(GeneratorContext context) {
		if (context == null) {
			return false;
		}
		if (!context.preset.filters().extras.rockBeds) {
			// (no beds left over from another world)
			ACTIVE = null;
			return false;
		}
		return true;
	}

	/**
	 * A reader of the beds for features: set it to a column with {@link Source#column}, then ask which rock lies at a
	 * height ({@link Source#rockAt}) and whether that bed is hard ({@link Source#hardAt}). Null before any surface was
	 * built in this world, and where our beds are off.
	 */
	public static Source probe() {
		Active active = ACTIVE;
		if (active == null) {
			return null;
		}
		Source s = PROBE.get();
		if (s == null || s.strata != active.beds()) {
			s = active.rule().new Source(null, active.selector(), active.beds());
			PROBE.set(s);
		}
		return s;
	}

	@Override
	public SurfaceRules.SurfaceRule apply(Context ctx) {
		if(ctx.system instanceof FTFSurfaceSystem ftfSurfaceSystem && (Object) ctx.randomState instanceof FTFRandomState ftfRandomState) {
			if (bedsOn(ctx)) {
				return this.beds(ctx);
			}
			return new LegacySource(ctx, ftfRandomState.seed(this.selector.value()), ftfSurfaceSystem.getOrCreateStrata(this.name, this::generateStrata));
		} else {
			throw new IllegalStateException();
		}
	}

	/** Our beds for a chunk's surface: on their own they lay their cover and, below it, each climate's rock mix. */
	public Source beds(Context ctx) {
		if(ctx.system instanceof FTFSurfaceSystem ftfSurfaceSystem && (Object) ctx.randomState instanceof FTFRandomState ftfRandomState) {
			Noise seeded = ftfRandomState.seed(this.selector.value());
			List<List<Layer>> beds = ftfSurfaceSystem.getOrCreateStrata(this.name, this::generateStrata);
			Active active = ACTIVE;
			if (active == null || active.beds() != beds) {
				ACTIVE = new Active(this, seeded, beds);
			}
			return new Source(ctx, seeded, beds);
		} else {
			throw new IllegalStateException();
		}
	}

	/**
	 * The whole rule with the beds in it: each block is what the other rules give (rest, which ends in the beds' own
	 * cover), except that where they give rock or nothing (the world's plain stone) it comes from the strata beds
	 * instead, in a rock family: the main rock in most beds, two related rocks between (see RockFamilies). With Still
	 * Life's province noises each bed takes the family of the province where its rock lies (see Provinces), held to
	 * what the column's climate could show; without them the family is set by the first rock met going down a column
	 * (the surface system works from the top down) and kept for the whole column. A land add-on may have rock of its own. Soil, sand,
	 * cave linings and everything not rock stay as the rules give them, and below y 8 nothing changes.
	 */
	public static SurfaceRules.SurfaceRule rockFirst(Context ctx, SurfaceRules.SurfaceRule rest, Source source) {
		source.coverOnly = true;
		final LandAddon.Provinces provinces = LandAddons.provinces(ctx.randomState);
		final GeneratorContext generatorContext = (Object) ctx.randomState instanceof FTFRandomState ftfRandomState ? ftfRandomState.generatorContext() : null;
		return new SurfaceRules.SurfaceRule() {
			private long column = Long.MIN_VALUE;
			private BlockState[] family;
			// per column: the family each bed took (the province where that bed's rock sits), the climate, the sand cap
			private final BlockState[][] bedFamily = new BlockState[160][];
			private int climate;
			private boolean top;
			private int sandUntil;
			private BlockState[] sandFamily;
			private double dipX, dipZ;
			private LandAddon.Rock own;
			private Cell[] cells;
			private boolean cellsRead;

			/** How much of a column is a land add-on's (the chunk's cells are built by now: the surface comes after them). */
			private float cellAddon(int x, int z) {
				if (!this.cellsRead) {
					this.cellsRead = true;
					if (generatorContext != null && ctx.chunk instanceof IChunkCellsHolder holder) {
						this.cells = holder.freeterraforged$getOrCreateChunkCells(generatorContext);
					}
				}
				Cell[] cells = this.cells;
				int i = (z & 15) * 16 + (x & 15);
				return cells != null && i < cells.length && cells[i] != null ? cells[i].addon : 0.0F;
			}

			@Override
			public BlockState tryApply(int x, int y, int z) {
				BlockState given = rest.tryApply(x, y, z);
				long here = ((long) x << 32) ^ (z & 0xFFFFFFFFL);
				if (here != this.column) {
					this.column = here;
					this.family = null;
					this.top = true;
					this.sandFamily = null;
					Arrays.fill(this.bedFamily, null);
					Holder<Biome> biome = ctx.biome.get();
					// a land add-on's own rock on its land
					this.own = LandAddons.rock(biome, this.cellAddon(x, z));
					if (provinces != null) {
						this.climate = Provinces.climate(biome);
						double a = provinces.dipAngle(x, z);
						this.dipX = Math.cos(a) * Provinces.DIP;
						this.dipZ = Math.sin(a) * Provinces.DIP;
					}
				}
				if (this.top) {
					// the column's top: under sand the first rock is sandstone, a cap some blocks deep that varies along the ground
					this.top = false;
					if (given != null && (given.is(Blocks.SAND) || given.is(Blocks.RED_SAND) || given.is(Blocks.SANDSTONE) || given.is(Blocks.RED_SANDSTONE))) {
						boolean red = given.is(Blocks.RED_SAND) || given.is(Blocks.RED_SANDSTONE);
						this.sandFamily = RockFamilies.family((red ? Blocks.RED_SANDSTONE : Blocks.SANDSTONE).defaultBlockState());
						this.sandUntil = y - 5 - (int) (14.0 * (provinces != null ? provinces.wobble(x, z) : 0.5));
					}
				}
				if (y < MIN_Y || (given != null && !RockFamilies.isRock(given))) {
					return given;
				}
				source.sync(x, z);
				if (source.rock.isEmpty()) {
					return given;
				}
				int bed = source.bedIndex(y);
				if (this.own != null) {
					return this.own.at(x, z, bed, source.stackSeed());
				}
				if (this.sandFamily != null && y > this.sandUntil) {
					return RockFamilies.pick(this.sandFamily, source.stackSeed(), bed);
				}
				if (provinces != null) {
					int slot = Math.floorMod(bed, this.bedFamily.length);
					BlockState[] f = this.bedFamily[slot];
					if (f == null) {
						// the province where this bed's rock lies: moved along the dip by its depth, and a few blocks by its own
						double down = 64.0 - y;
						long s = source.stackSeed() * 0x9E3779B97F4A7C15L + (long) bed * 104729L;
						double jx = (hash01(s, 11L) - 0.5) * 2.0 * Provinces.JITTER, jz = (hash01(s, 13L) - 0.5) * 2.0 * Provinces.JITTER;
						Block rock = provinces.rock(x + this.dipX * down + jx, z + this.dipZ * down + jz);
						f = RockFamilies.family(Provinces.fit(rock, this.climate).defaultBlockState());
						this.bedFamily[slot] = f;
					}
					return RockFamilies.pick(f, source.stackSeed(), bed);
				}
				if (this.family == null && given != null) {
					// the first rock the rules give in this column sets its family; where they give none yet, stone's
					this.family = RockFamilies.family(given);
				}
				return RockFamilies.pick(this.family != null ? this.family : RockFamilies.family(null), source.stackSeed(), bed);
			}
		};
	}

	@Override
	public KeyDispatchDataCodec<StrataRule> codec() {
		return new KeyDispatchDataCodec<>(CODEC);
	}

	private List<List<Layer>> generateStrata(RandomSource random) {
		List<List<Layer>> layers = new ArrayList<>();
		List<List<Holder<Block>>> materials = new ArrayList<>();
		for(Strata strata : this.strata) {
			materials.add(strata.materialList());
		}
		for(int i = 0; i < this.iterations; i++) {
			List<Layer> layer = new ArrayList<>();
			for(int j = 0; j < this.strata.size(); j++) {
				// every group but the last (rock) is loose cover lying on the surface: soil, sediment, clay
				boolean cover = j < this.strata.size() - 1;
				for(Layer l : this.strata.get(j).generateLayers(random, materials.get(j))) {
					layer.add(new Layer(l.material(), l.depth(), l.seed(), cover));
				}
			}
			layers.add(layer);
		}
		return layers;
	}

	public record Strata(TagKey<Block> materials, Holder<Noise> noise, int attempts, int minLayers, int maxLayers, float minDepth, float maxDepth, Optional<TagKey<Block>> required) {
		public static final Codec<Strata> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				TagKey.hashedCodec(Registries.BLOCK).fieldOf("materials").forGetter(Strata::materials),
				Noise.CODEC.fieldOf("noise").forGetter(Strata::noise),
				Codec.INT.fieldOf("attempts").forGetter(Strata::attempts),
				Codec.INT.fieldOf("min_layers").forGetter(Strata::minLayers),
				Codec.INT.fieldOf("max_layers").forGetter(Strata::maxLayers),
				Codec.FLOAT.fieldOf("min_depth").forGetter(Strata::minDepth),
				Codec.FLOAT.fieldOf("max_depth").forGetter(Strata::maxDepth),
				TagKey.hashedCodec(Registries.BLOCK).optionalFieldOf("required").forGetter(Strata::required)
		).apply(instance, Strata::new));

		public Strata(TagKey<Block> materials, Holder<Noise> noise, int attempts, int minLayers, int maxLayers, float minDepth, float maxDepth) {
			this(materials, noise, attempts, minLayers, maxLayers, minDepth, maxDepth, Optional.empty());
		}

		/** The blocks of the materials tag, less those not in the required tag (if one is given). */
		public List<Holder<Block>> materialList() {
			List<Holder<Block>> materials = new ArrayList<>();
			for (Holder<Block> block : BuiltInRegistries.BLOCK.getTagOrEmpty(this.materials)) {
				if (this.required.isPresent() && !block.is(this.required.get())) {
					FTFCommon.LOGGER.info("Block {} is in tag {} but not in tag {}: left out of the strata",
						block.getRegisteredName(), this.materials.location(), this.required.get().location());
				} else {
					materials.add(block);
				}
			}
			return materials;
		}

		public List<Layer> generateLayers(RandomSource random) {
			return this.generateLayers(random, this.materialList());
		}

		public List<Layer> generateLayers(RandomSource random, List<Holder<Block>> materials) {
			int lastIndex = -1;
			int layers = this.minLayers + NoiseUtil.round(random.nextFloat() * (this.maxLayers - this.minLayers));
			List<Layer> result = new ArrayList<>();
			if (materials.isEmpty()) {
				return result;
			}

			int seed = random.nextInt();
			for (int i = 0; i < layers; i++) {
				int attempts = this.attempts;
				int index = random.nextInt(materials.size());
				while (--attempts >= 0 && index == lastIndex) {
					index = random.nextInt(materials.size());
				}
				if (index != lastIndex) {
					lastIndex = index;
					BlockState material = materials.get(index).value().defaultBlockState();
					float depth = this.minDepth + random.nextFloat() * (this.maxDepth - this.minDepth);
					result.add(new Layer(material, Noises.shiftSeed(Noises.mul(this.noise.value(), depth), random.nextInt()), seed));
				}
			}
			return result;
		}
	}

	/** One layer of a stack; cover: loose ground lying on the surface (soil, sediment, clay), not a rock bed. */
	public record Layer(BlockState material, Noise depth, int seed, boolean cover) {
		public Layer(BlockState material, Noise depth, int seed) {
			this(material, depth, seed, false);
		}

		public float computeDepth(float x, float z) {
			return this.depth.compute(x, z, this.seed);
		}
	}

	// ---- rock beds that tilt and thin out

   /** A rock that can make up a bed: how often it is picked, and whether it only ever forms small pockets. */
   private record Rock(BlockState state, int weight, boolean pocket) {
   }

   private static Rock rock(Block block, int weight, boolean pocket) {
      return new Rock(block.defaultBlockState(), weight, pocket);
   }

   /**
    * Rock mixes by climate, meant to read like real ground in Minecraft blocks: grey stone, andesite and darker bands
    * in cold and temperate land, with lighter rocks only in pockets; terracotta colours only in badlands, sandstone in
    * deserts. Built on first use, after the block registry exists.
    */
   private static Rock[][] palettes;

   private static Rock[][] palettes() {
      if (palettes == null) {
         palettes = new Rock[][]{
            // 0 temperate
            {rock(Blocks.STONE, 34, false), rock(Blocks.ANDESITE, 22, false), rock(Blocks.TUFF, 8, false),
             rock(Blocks.DEEPSLATE, 7, false), rock(Blocks.SMOOTH_STONE, 6, false), rock(Blocks.DIORITE, 4, true),
             rock(Blocks.GRANITE, 3, true)},
            // 1 cold
            {rock(Blocks.STONE, 30, false), rock(Blocks.ANDESITE, 22, false), rock(Blocks.DEEPSLATE, 14, false),
             rock(Blocks.TUFF, 10, false), rock(Blocks.SMOOTH_STONE, 5, false), rock(Blocks.CALCITE, 4, true),
             rock(Blocks.DIORITE, 3, true)},
            // 2 hot and wet
            {rock(Blocks.STONE, 30, false), rock(Blocks.GRANITE, 14, false), rock(Blocks.ANDESITE, 14, false),
             rock(Blocks.TUFF, 8, false), rock(Blocks.DRIPSTONE_BLOCK, 6, false), rock(Blocks.DEEPSLATE, 4, false),
             rock(Blocks.DIORITE, 2, true)},
            // 3 savanna: dry warm grassland
            {rock(Blocks.STONE, 25, false), rock(Blocks.GRANITE, 18, false), rock(Blocks.ANDESITE, 14, false),
             rock(Blocks.SANDSTONE, 12, false), rock(Blocks.TUFF, 8, false), rock(Blocks.TERRACOTTA, 6, false),
             rock(Blocks.ORANGE_TERRACOTTA, 4, true)},
            // 4 desert
            {rock(Blocks.SANDSTONE, 30, false), rock(Blocks.SMOOTH_SANDSTONE, 12, false), rock(Blocks.TERRACOTTA, 8, false),
             rock(Blocks.YELLOW_TERRACOTTA, 8, false), rock(Blocks.STONE, 8, false), rock(Blocks.ORANGE_TERRACOTTA, 6, false),
             rock(Blocks.WHITE_TERRACOTTA, 6, false), rock(Blocks.GRANITE, 6, true)},
            // 5 badlands
            {rock(Blocks.TERRACOTTA, 14, false), rock(Blocks.ORANGE_TERRACOTTA, 14, false), rock(Blocks.RED_TERRACOTTA, 10, false),
             rock(Blocks.YELLOW_TERRACOTTA, 10, false), rock(Blocks.BROWN_TERRACOTTA, 10, false), rock(Blocks.RED_SANDSTONE, 10, false),
             rock(Blocks.WHITE_TERRACOTTA, 8, false), rock(Blocks.LIGHT_GRAY_TERRACOTTA, 6, false), rock(Blocks.SMOOTH_RED_SANDSTONE, 4, false)}
         };
      }

      return palettes;
   }

   /** Which rock mix a biome gets, from its temperature, whether it rains, and the badlands and savanna tags. */
   private static int climate(Holder<Biome> biome) {
      if (biome.is(BiomeTags.IS_BADLANDS)) {
         return 5;
      }

      if (biome.is(BiomeTags.IS_SAVANNA)) {
         return 3;
      }

      Biome b = biome.value();
      float t = b.getBaseTemperature();
      boolean rain = b.hasPrecipitation();
      if (t >= 1.0F && !rain) {
         return 4;
      } else if (t < 0.3F) {
         return 1;
      } else {
         return t >= 0.9F && rain ? 2 : 0;
      }
   }

   private static long mix(long v) {
      v = (v ^ (v >>> 33)) * -49064778989728563L;
      v = (v ^ (v >>> 33)) * -4265267296055464877L;
      return v ^ (v >>> 33);
   }

   private static float hash01(long a, long b) {
      return (float)(mix(a * 341873128712L + b * 132897987541L) >>> 40) / (float)(1L << 24);
   }

   /** Smooth noise 0..1 over the land, cells `size` blocks wide. */
   private static float lens(float x, float z, float size, long salt) {
      float gx = x / size;
      float gz = z / size;
      long ix = (long)Math.floor((double)gx);
      long iz = (long)Math.floor((double)gz);
      float u = gx - (float)ix;
      float v = gz - (float)iz;
      u = u * u * (3.0F - 2.0F * u);
      v = v * v * (3.0F - 2.0F * v);
      float a = hash01(ix + salt * 7919L, iz);
      float b = hash01(ix + 1L + salt * 7919L, iz);
      float c = hash01(ix + salt * 7919L, iz + 1L);
      float d = hash01(ix + 1L + salt * 7919L, iz + 1L);
      return a + (b - a) * u + (c - a + (d - c - b + a) * u) * v;
   }

   /**
    * Places the layers in a column. Loose cover (soil, sediment, clay) lies on the surface a block or two thick, as it
    * does in the real world. Rock below lies in beds at fixed heights, the way sedimentary rock forms: on a slope the
    * beds show as level bands that run on round the hill. The beds fold and dip gently over hundreds of blocks, each one
    * thickens and thins from place to place (pinching out here and there), and the stack repeats with depth.
    */
   public class Source implements SurfaceRules.SurfaceRule {
      private final Context surfaceContext;
      private final Noise selector;
      private final List<List<Layer>> strata;
      private List<Layer> layers;
      private final List<Layer> cover = new ArrayList<>();
      private final List<Layer> rock = new ArrayList<>();
      private float[] coverBottom = new float[0];
      private float[] rockTop = new float[0];
      private float rockTotal;
      private BlockState[] rockState = new BlockState[0];
      /** Pockets of rare rock: where they sit in the stack, how thick they are here (0 = none), and their rock. */
      private float[] pocketAt = new float[0];
      private float[] pocketHalf = new float[0];
      private BlockState[] pocketState = new BlockState[0];
      private int pockets;
      private float fold;
      private long lastUpdateXZ;
      private long stackSeed;
      /** How much of its own thickness each bed keeps in this column (0: pinched out, 1: full). */
      private float[] taper = new float[0];
      /** Where each bed ends in the stack once tapered (the stack rescaled to its full height, so beds do not shift). */
      private float[] taperTop = new float[0];
      /** Cover only: the rock is left to the rock-first rule around this one, which reads the beds from here. */
      boolean coverOnly;

      public Source(Context surfaceContext, Noise selector, List<List<Layer>> strata) {
         this.surfaceContext = surfaceContext;
         this.selector = selector;
         this.strata = strata;
         this.lastUpdateXZ = Long.MIN_VALUE;
      }


      public BlockState tryApply(int x, int y, int z) {
         if (y < MIN_Y) {
            // the deepslate change and bedrock stay as they are (FTF's fast path asks the strata first down there)
            return null;
         }
         if (this.lastUpdateXZ != this.surfaceContext.lastUpdateXZ) {
            this.initBuffer(x, z);
            this.lastUpdateXZ = this.surfaceContext.lastUpdateXZ;
         }

         for (int i = 0; i < this.cover.size(); i++) {
            if ((float)y > this.coverBottom[i]) {
               return this.cover.get(i).material();
            }
         }

         if (this.coverOnly) {
            return null;
         }

         if (this.rock.isEmpty()) {
            return this.cover.isEmpty() ? null : this.cover.get(this.cover.size() - 1).material();
         }

         // where in the repeating stack of beds this height falls, after the folding
         float u = (float)y + this.fold;
         float m = u - (float)Math.floor((double)(u / this.rockTotal)) * this.rockTotal;
         for (int k = 0; k < this.pockets; k++) {
            if (Math.abs(m - this.pocketAt[k]) < this.pocketHalf[k]) {
               return this.pocketState[k];
            }
         }

         return this.rockState[this.tapered(m)];
      }

      private void initBuffer(int x, int z) {
         int localX = this.surfaceContext.blockX & 15;
         int localZ = this.surfaceContext.blockZ & 15;
         int height = this.surfaceContext.chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, localX, localZ);
         this.column(x, z, height, this.surfaceContext.biomeGetter.apply(new BlockPos(x, height, z)));
      }

      /** Sets this reader to the column at x, z whose ground stands at height, in the given biome. */
      public void column(int x, int z, int height, Holder<Biome> biome) {
         this.layers = this.selectLayers(x, z);
         this.cover.clear();
         this.rock.clear();
         for (Layer layer : this.layers) {
            (layer.cover() ? this.cover : this.rock).add(layer);
         }

         if (this.coverBottom.length < this.cover.size()) {
            this.coverBottom = new float[this.cover.size()];
         }

         if (this.rockTop.length < this.rock.size()) {
            this.rockTop = new float[this.rock.size()];
         }

         if (this.rockState.length < this.rock.size()) {
            this.rockState = new BlockState[this.rock.size()];
            this.pocketAt = new float[this.rock.size()];
            this.pocketHalf = new float[this.rock.size()];
            this.pocketState = new BlockState[this.rock.size()];
         }

         Rock[] palette = palettes()[climate(biome)];
         this.stackSeed = this.rock.isEmpty() ? 0L : (long)this.rock.get(0).seed();
         int totalWeight = 0;
         for (Rock r : palette) {
            totalWeight += r.weight();
         }
         // cover: a block or two of each, following the surface
         float y = (float)height;
         for (int i = 0; i < this.cover.size(); i++) {
            y -= Math.max(0.0F, Math.min(3.0F, this.cover.get(i).computeDepth((float)x, (float)z) * 8.0F));
            this.coverBottom[i] = y;
         }

         // rock beds: 2 to about 20 blocks each, thickening and thinning across the land. Each bed's rock comes from the
         // biome's mix, the same bed keeping the same rock everywhere in that climate; rocks that only form pockets get
         // a bed that is pinched to nothing except in scattered lenses a few dozen blocks across.
         long stackSeed = this.rock.isEmpty() ? 0L : (long)this.rock.get(0).seed();
         this.pockets = 0;
         BlockState previous = null;
         float sum = 0.0F;
         for (int i = 0; i < this.rock.size(); i++) {
            Rock pick = palette[0];
            for (int attempt = 0; attempt < 4; attempt++) {
               float r = hash01(stackSeed + (long)i * 31L, (long)attempt) * (float)totalWeight;
               for (Rock candidate : palette) {
                  r -= (float)candidate.weight();
                  if (r < 0.0F) {
                     pick = candidate;
                     break;
                  }
               }

               if (pick.state() != previous) {
                  break;
               }
            }

            float thick = 2.0F + Math.max(0.0F, this.rock.get(i).computeDepth((float)x, (float)z)) * 12.0F;
            if (pick.pocket()) {
               // a lens inside the beds around it, not a bed of its own: it takes no room in the stack, so nothing
               // above it is pushed up; it shows only in scattered places a few dozen blocks across
               float l = lens((float)x, (float)z, 28.0F, stackSeed + (long)i);
               float half = thick * 0.5F * Math.max(0.0F, (l - 0.62F) / 0.38F);
               if (half > 0.25F) {
                  this.pocketAt[this.pockets] = sum;
                  this.pocketHalf[this.pockets] = half;
                  this.pocketState[this.pockets] = pick.state();
                  this.pockets++;
               }

               this.rockState[i] = previous == null ? pick.state() : previous;
               this.rockTop[i] = sum;
               continue;
            }

            this.rockState[i] = pick.state();
            previous = pick.state();
            sum += thick;
            this.rockTop[i] = sum;
         }

         this.rockTotal = Math.max(1.0F, sum);
         // Each bed swells, thins and pinches out across the land (a lens a few dozen to a hundred and fifty blocks
         // across, its own for each bed), filling more or less of its slot; the bed above swells down into what it
         // leaves. The slots themselves stay put, so the beds above do not shift when one thins.
         if (this.taper.length < this.rock.size()) {
            this.taper = new float[this.rock.size()];
         }
         for (int i = 0; i < this.rock.size(); i++) {
            long salt = this.stackSeed * 31L + (long)i * 977L + 5L;
            float size = 50.0F + 100.0F * hash01(salt, 17L);
            float l = lens((float)x, (float)z, size, salt) * 0.7F + lens((float)x + 311.0F, (float)z - 173.0F, size * 0.37F, salt + 1L) * 0.3F;
            float t = (l - TAPER_LOW) / (1.0F - 2.0F * TAPER_LOW);
            t = t <= 0.0F ? 0.0F : (t >= 1.0F ? 1.0F : t * t * (3.0F - 2.0F * t));
            // a thin bed (two or three blocks) may pinch out altogether, a thick one (ten and more) only thins by up to
            // a third: pinching out thick beds dropped every bed above by thirty blocks and more over a short way
            float own = this.rockTop[i] - (i == 0 ? 0.0F : this.rockTop[i - 1]);
            float amp = Math.max(0.3F, Math.min(1.0F, (10.0F - own) / 8.0F));
            this.taper[i] = 1.0F - amp * (1.0F - t);
         }
         // each bed keeps its tapered share and the stack is stretched back to its full height: a bed thinning out
         // lets its neighbours swell smoothly into the room, with no step anywhere, and one at nothing is pinched out
         if (this.taperTop.length < this.rock.size()) {
            this.taperTop = new float[this.rock.size()];
         }
         float kept = 0.0F;
         for (int i = 0; i < this.rock.size(); i++) {
            float lo = i == 0 ? 0.0F : this.rockTop[i - 1];
            kept += (this.rockTop[i] - lo) * this.taper[i];
            this.taperTop[i] = kept;
         }
         float stretch = kept > 1.0F ? this.rockTotal / kept : 0.0F;
         for (int i = 0; i < this.rock.size(); i++) {
            this.taperTop[i] = stretch > 0.0F ? this.taperTop[i] * stretch : this.rockTop[i];
         }
         // gentle folding and dip over hundreds of blocks: the beds rise and fall by up to about 40 blocks
         if (!this.rock.isEmpty()) {
            Layer first = this.rock.get(0);
            float a = first.depth().compute((float)x / 3.0F + 1731.0F, (float)z / 3.0F - 917.0F, first.seed() + 77);
            float b = first.depth().compute((float)x / 1.3F - 455.0F, (float)z / 1.3F + 2203.0F, first.seed() + 78);
            this.fold = (a * 50.0F + b * 12.0F) * 1.2F;
         }
      }

      /** Which bed of the stack lies at height y in the current column (-1 - k for the k-th pocket). */
      private int bedAt(int y) {
         float u = (float)y + this.fold;
         float m = u - (float)Math.floor((double)(u / this.rockTotal)) * this.rockTotal;
         for (int k = 0; k < this.pockets; k++) {
            if (Math.abs(m - this.pocketAt[k]) < this.pocketHalf[k]) {
               return -1 - k;
            }
         }
         return this.tapered(m);
      }

      /** The bed at position m in the stack, once each bed is tapered (see taperTop). */
      private int tapered(float m) {
         int n = this.rock.size();
         for (int i = 0; i < n; i++) {
            if (m < this.taperTop[i]) {
               return i;
            }
         }
         return n - 1;
      }

      /** Which bed of the stack lies at height y in the current column (negative for a pocket of rare rock). */
      public int bedIndex(int y) {
         return this.rock.isEmpty() ? 0 : this.bedAt(y);
      }

      /** The current column's stack, for picking each bed's rock from a family (see RockFamilies). */
      public long stackSeed() {
         return this.stackSeed;
      }

      /** Sets this rule's own column as the surface system moves on to a new one. */
      void sync(int x, int z) {
         if (this.lastUpdateXZ != this.surfaceContext.lastUpdateXZ) {
            this.initBuffer(x, z);
            this.lastUpdateXZ = this.surfaceContext.lastUpdateXZ;
         }
      }

      /** The rock at height y in the current column, or null where there are no beds. */
      public BlockState rockAt(int y) {
         if (this.rock.isEmpty()) {
            return null;
         }
         int b = this.bedAt(y);
         return b < 0 ? this.pocketState[-1 - b] : this.rockState[b];
      }

      /**
       * Whether the bed at height y is hard: it stands out as a ledge where the ground slopes, where softer beds
       * weather back under soil. Each bed is hard or soft everywhere it runs; pockets of rare rock count as hard.
       */
      public boolean hardAt(int y) {
         if (this.rock.isEmpty()) {
            return false;
         }
         int b = this.bedAt(y);
         return b < 0 || hash01(this.stackSeed + (long)b * 31L, 991L) < HARD_SHARE;
      }

      private List<Layer> selectLayers(int x, int z) {
         int size = this.strata.size();
         if (size == 0) {
            return List.of();
         } else {
            float selector = this.selector.compute((float)x, (float)z, 0);
            int index = (int)(selector * (float)size);
            index = Math.max(0, Math.min(size - 1, index));
            return this.strata.get(index);
         }
      }
   }

	// ---- FreeTerraForged's own layers, unchanged: used where our beds are off

	private class LegacySource implements SurfaceRules.SurfaceRule {
		private final Context surfaceContext;
		private final Noise selector;
		private final List<List<Layer>> strata;
		private List<Layer> layers;
		private float[] depthBuffer;
		private long lastUpdateXZ;

		// Chunk-quart ratio cache: 16 quarts in a chunk (4x4)
		private int currentChunkOriginX = Integer.MIN_VALUE;
		private int currentChunkOriginZ = Integer.MIN_VALUE;
		@SuppressWarnings("unchecked")
		private final List<Layer>[] quartLayers = new List[16];
		private final float[][] quartRatios = new float[16][];
		private int currentLayerIndex = 0;

		public LegacySource(Context surfaceContext, Noise selector, List<List<Layer>> strata) {
			this.surfaceContext = surfaceContext;
			this.selector = selector;
			this.strata = strata;
			this.lastUpdateXZ = Long.MIN_VALUE;
		}

		@Nullable
		@Override
		public BlockState tryApply(int x, int y, int z) {
			if (this.lastUpdateXZ != this.surfaceContext.lastUpdateXZ) {
				this.initBuffer(x, z);
				this.lastUpdateXZ = this.surfaceContext.lastUpdateXZ;
			}

			int layerCount = this.layers.size();
			if (layerCount == 0) {
				return null;
			}

			// Surface building scans down monotonically. If y was called out of order, reset.
			if (this.currentLayerIndex > 0 && y > this.depthBuffer[this.currentLayerIndex - 1]) {
				this.currentLayerIndex = 0;
			}

			while (this.currentLayerIndex < layerCount - 1 && y <= this.depthBuffer[this.currentLayerIndex]) {
				this.currentLayerIndex++;
			}

			BlockState material = this.layers.get(this.currentLayerIndex).material();
			if (material.is(Blocks.STONE)) {
				return null;
			}
			return material;
		}

		private void initBuffer(int x, int z) {
			int chunkOriginX = x & ~0xF;
			int chunkOriginZ = z & ~0xF;
			if (chunkOriginX != this.currentChunkOriginX || chunkOriginZ != this.currentChunkOriginZ) {
				this.currentChunkOriginX = chunkOriginX;
				this.currentChunkOriginZ = chunkOriginZ;
				Arrays.fill(this.quartRatios, null);
				Arrays.fill(this.quartLayers, null);
			}

			int localX = this.surfaceContext.blockX & 0xF;
			int localZ = this.surfaceContext.blockZ & 0xF;
			int qx = localX >> 2;
			int qz = localZ >> 2;
			int qIndex = (qz << 2) | qx;

			float[] ratios = this.quartRatios[qIndex];
			List<Layer> selectedLayers = this.quartLayers[qIndex];
			if (ratios == null) {
				int sampleX = chunkOriginX + (qx << 2) + 2;
				int sampleZ = chunkOriginZ + (qz << 2) + 2;
				selectedLayers = this.selectLayers(sampleX, sampleZ);
				this.quartLayers[qIndex] = selectedLayers;
				int count = selectedLayers.size();
				ratios = new float[count];
				float sum = 0.0F;
				for (int i = 0; i < count; i++) {
					float depth = selectedLayers.get(i).computeDepth(sampleX, sampleZ);
					sum += depth;
					ratios[i] = depth;
				}
				if (sum > 0.0F) {
					float invSum = 1.0F / sum;
					for (int i = 0; i < count; i++) {
						ratios[i] *= invSum;
					}
				} else if (count > 0) {
					Arrays.fill(ratios, 1.0F / count);
				}
				this.quartRatios[qIndex] = ratios;
			}

			this.layers = selectedLayers;
			int layerCount = selectedLayers.size();
			if (this.depthBuffer == null || this.depthBuffer.length < layerCount) {
				this.depthBuffer = new float[layerCount];
			}

			int height = this.surfaceContext.chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, localX, localZ);
			int y = height;
			for (int i = 0; i < layerCount; i++) {
				this.depthBuffer[i] = y -= Math.round(ratios[i] * height);
			}
			this.currentLayerIndex = 0;
		}

		private List<Layer> selectLayers(int x, int z) {
			float selector = this.selector.compute(x, z, 0);
			int index = (int) (selector * this.strata.size());
			index = Math.min(this.strata.size() - 1, Math.max(0, index));
			return this.strata.get(index);
		}
	}
}
