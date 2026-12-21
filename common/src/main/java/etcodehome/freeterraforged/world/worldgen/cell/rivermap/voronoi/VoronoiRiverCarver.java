package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import etcodehome.freeterraforged.data.worldgen.preset.settings.RiverSettings;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.river.RiverCarverSettings;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.TerrainType;
import etcodehome.freeterraforged.world.worldgen.noise.NoiseUtil;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noise;
import etcodehome.freeterraforged.world.worldgen.noise.module.Noises;

/**
 * Level-2 chunk-time carver backed by a spatially bucketed {@link HydrologyGraph}.
 *
 * <p>Performs an O(1) 256-block bucket lookup (returning immediately with zero noise evaluations for
 * empty buckets) and carves continuous, strictly monotonic 4-zone river valleys (riverbed, banks,
 * floodplain terrace, gusseted V-valley fadeout) plus natural basin lakes, while populating
 * {@code cell.riverWaterLevel}, {@code cell.riverMask}, {@code cell.riverZone}, and {@code cell.flowAngle}.
 */
public final class VoronoiRiverCarver {

    /** What Cell.gorge says of the rocks and stones that stand in the water at a fall: they are no sides of a gorge, and stay as they are. */
    public static final float STONE = -1.0F;

    private final HydrologyGraph graph;
    private final Levels levels;
    private final float bankHeightNorm;
    private final float valleySlopeRatio;
    private final float maxLakeDepthNorm;
    private final float waterLevel;

    // Subtle high-frequency micro-variation noises (evaluated ONLY inside occupied buckets)
    private final Noise microWarpX;
    private final Noise microWarpZ;
    private final Noise detailNoise;
    private final Noise macroValleyNoise;

    private final RiverSettings settings;
    private final long seed;
    /** Whether the mark of river country (riverMask) runs out smoothly round a lake; the owner's own ends at once. */
    boolean runsOut;

    public VoronoiRiverCarver(HydrologyGraph graph, Levels levels, RiverSettings settings, long seed) {
        this.settings = settings;
        this.seed = seed;
        this.graph = graph;
        this.levels = levels;
        this.waterLevel = levels.water;
        int bankBlocks = Math.max(1, settings.channels.bankHeight);
        this.bankHeightNorm = bankBlocks * levels.unit;
        this.valleySlopeRatio = Math.clamp(settings.channels.valleySlope, 1.0F, 5.0F);
        this.maxLakeDepthNorm = Math.max(2, settings.lakes.depth) * levels.unit;

        int s = (int) (seed ^ (seed >>> 32)) ^ settings.seedOffset;
        this.microWarpX = Noises.simplex(s + 1013, 44, 2);
        this.microWarpZ = Noises.simplex(s + 2027, 44, 2);
        this.detailNoise = Noises.simplex(s + 3037, 28, 2);
        this.macroValleyNoise = Noises.simplex(s + 4099, 145, 2);
    }

    public HydrologyGraph getGraph() {
        return graph;
    }

    /** Rivers and lakes that are not to be carved because something else lies there (a glacier). */
    public interface Covered {
        /** The index of the point down to which the river is covered; 0: none of it is. */
        int upTo(HydrologyGraph.RiverReach reach);

        boolean lake(HydrologyGraph.LakeBasin lake);
    }

    /** Plans a river from a spring that is not in the network; see {@link VoronoiHydrologySolver#spring}. */
    public HydrologyGraph.RiverReach spring(Heightmap heightmap, float[] xs, float[] zs, float[] land, float size) {
        return VoronoiHydrologySolver.spring(heightmap, settings, levels, seed, xs, zs, land, size);
    }

    /** Carves one reach that is not in the network, from point {@code from} to {@code to}, as any other is carved. */
    public void apply(Cell cell, HydrologyGraph.RiverReach reach, int from, int to, float x, float z) {
        float warpX = x + (microWarpX.compute(x, z, 0) - 0.5F) * reach.warpSpan;
        float warpZ = z + (microWarpZ.compute(x, z, 0) - 0.5F) * reach.warpSpan;
        carveReach(cell, cell.height, reach, from, to, reach.maxInfluenceRadius * reach.maxInfluenceRadius, x, z, warpX, warpZ, -1.0F, 0.0F);
    }

    public void apply(Cell cell, float x, float z) {
        this.apply(cell, x, z, null);
    }

    public void apply(Cell cell, float x, float z, Covered covered) {
        boolean perf = HydrologyPerfMetrics.isActive();
        HydrologyPerfMetrics.ThreadMetrics hm = perf ? HydrologyPerfMetrics.current() : null;
        long t0 = perf ? System.nanoTime() : 0L;

        int bi = graph.getBucketIndex(x, z);
        if (bi < 0) {
            if (perf) {
                hm.carverCalls++;
                hm.carverEmptyBucketSkips++;
                hm.carverTotalNanos += System.nanoTime() - t0;
            }
            return;
        }

        if (!graph.isInsideBucketActiveBounds(bi, x, z)) {
            if (perf) {
                hm.carverCalls++;
                hm.carverEmptyBucketSkips++;
                hm.carverTotalNanos += System.nanoTime() - t0;
            }
            return;
        }

        int[] deltaIds = graph.getBucketDeltasByIndex(bi);
        int[] floodplainIds = graph.getBucketFloodplainsByIndex(bi);
        int[] reachSlices = graph.getBucketReachSlicesByIndex(bi);
        int[] lakePacked = graph.getBucketLakeCellsByIndex(bi);
        if (deltaIds == null && floodplainIds == null && reachSlices == null && lakePacked == null) {
            if (perf) {
                hm.carverCalls++;
                hm.carverEmptyBucketSkips++;
                hm.carverTotalNanos += System.nanoTime() - t0;
            }
            return;
        }

        // Compute unit micro-warp offsets in [-0.5, +0.5]; scale per feature so wide rivers get full
        // organic bank irregularity while narrow headwater creeks stay locked to their valley centerlines.
        float warpUnitX = microWarpX.compute(x, z, 0) - 0.5F;
        float warpUnitZ = microWarpZ.compute(x, z, 0) - 0.5F;

        // 1. Apply delta plain deposition & offshore submarine abyssal fan BEFORE carving distributaries
        //    so distributary channels slice cleanly through emergent delta islands.
        if (deltaIds != null) {
            long td = perf ? System.nanoTime() : 0L;
            for (int deltaIdx : deltaIds) {
                applyDeltaFan(cell, graph.deltas[deltaIdx], x, z, warpUnitX, warpUnitZ);
            }
            if (perf) {
                hm.carverDeltaCalls += deltaIds.length;
                hm.carverDeltaNanos += System.nanoTime() - td;
            }
        }

        // 2. Carve broad alluvial floodplain valley floors & oxbow lakes BEFORE active river carving
        //    so the meandering river channel flows cleanly across the leveled alluvial floor.
        if (floodplainIds != null) {
            long tf = perf ? System.nanoTime() : 0L;
            int fpEvalCount = 0;
            for (int p = 0; p < floodplainIds.length; p += 3) {
                applyFloodplain(cell, graph.floodplains[floodplainIds[p]], floodplainIds[p + 1], floodplainIds[p + 2], x, z, warpUnitX, warpUnitZ);
                fpEvalCount++;
            }
            if (perf) {
                hm.carverFloodplainCalls += fpEvalCount;
                hm.carverFloodplainNanos += System.nanoTime() - tf;
            }
        }

        if (lakePacked != null) {
            long tl = perf ? System.nanoTime() : 0L;
            float lwx = x + warpUnitX * 4.5F;
            float lwz = z + warpUnitZ * 4.5F;
            int lakeEvalCount = 0;
            for (int p = 0; p < lakePacked.length; ) {
                int lakeIdx = lakePacked[p];
                int cellCount = lakePacked[p + 1];
                int cellStart = p + 2;
                if (covered == null || !covered.lake(graph.lakes[lakeIdx])) {
                    carveLake(cell, graph.lakes[lakeIdx], lakePacked, cellStart, cellStart + cellCount, x, z, lwx, lwz, warpUnitX, warpUnitZ);
                }
                lakeEvalCount++;
                p = cellStart + cellCount;
            }
            if (perf) {
                hm.carverLakeCalls += lakeEvalCount;
                hm.carverLakeNanos += System.nanoTime() - tl;
            }
        }

        if (reachSlices != null) {
            long tr = perf ? System.nanoTime() : 0L;
            // Compute smooth lake rim-guard ceiling on dry shoreline pixels so connected outflow/inflow
            // river Zone-2/3/4 banks never undercut a lake's enclosing rim below its water surface.
            float rimLakeY = -1.0F;
            float rimWeight = 0.0F;
            if (lakePacked != null) {
                for (int p = 0; p < lakePacked.length; ) {
                    int lakeIdx = lakePacked[p];
                    int cellCount = lakePacked[p + 1];
                    HydrologyGraph.LakeBasin lake = graph.lakes[lakeIdx];
                    if (lake.rimGuard != null && (covered == null || !covered.lake(lake)) && lake.waterY > waterLevel + levels.unit * 2.0F
                            && x >= lake.minX && x <= lake.maxX && z >= lake.minZ && z <= lake.maxZ) {
                        float rw = lake.sampleRimGuard(x, z);
                        if (rw > 0.001F && lake.waterY > rimLakeY) {
                            rimLakeY = lake.waterY;
                            rimWeight = rw;
                        }
                    }
                    p += 2 + cellCount;
                }
            }
            float[] sliceBounds = graph.getBucketReachSliceBoundsByIndex(bi);
            // Capture pre-reach terrain height once so overlapping mountain reaches evaluate their
            // Zone-4 valley slopes against the true hillside and take min(carve_i), preventing
            // sequential multiplicative over-carving when 4-8 reaches overlap the same ridge.
            float preReachHeight = cell.height;
            int reachEvalCount = 0;
            for (int p = 0, sb = 0; p < reachSlices.length; p += 3, sb += 5) {
                if (x < sliceBounds[sb] || x > sliceBounds[sb + 2]
                        || z < sliceBounds[sb + 1] || z > sliceBounds[sb + 3]) {
                    continue;
                }
                HydrologyGraph.RiverReach reach = graph.reaches[reachSlices[p]];
                int segStart = reachSlices[p + 1];
                int segEnd = reachSlices[p + 2];
                if (covered != null) {
                    int upTo = covered.upTo(reach);
                    if (upTo >= reach.xs.length - 1) {
                        continue;
                    }
                    if (upTo > 0 && segStart <= upTo) {
                        segStart = upTo + 1;
                        segEnd = Math.max(segEnd, segStart);
                    }
                }
                float warpSpan = reach.warpSpan;
                float rwx = x + warpUnitX * warpSpan;
                float rwz = z + warpUnitZ * warpSpan;
                carveReach(cell, preReachHeight, reach, segStart, segEnd, sliceBounds[sb + 4], x, z, rwx, rwz, rimLakeY, rimWeight);
                reachEvalCount++;
            }
            if (perf) {
                hm.carverReachCalls += reachEvalCount;
                hm.carverReachNanos += System.nanoTime() - tr;
            }
        }

        // 5. Raise scenic emergent lake islands AFTER river carving so nearby river outer valley slopes
        //    never shave down emergent island summits (submerged shoals still blend smoothly into riverbeds
        //    so no vertical step ever forms along an island-river edge).
        if (lakePacked != null) {
            float det = Float.NaN;
            for (int p = 0; p < lakePacked.length; ) {
                int lakeIdx = lakePacked[p];
                int cellCount = lakePacked[p + 1];
                HydrologyGraph.LakeBasin lake = graph.lakes[lakeIdx];
                if (lake.islands.length > 0 && (covered == null || !covered.lake(lake)) && x >= lake.minX && x <= lake.maxX && z >= lake.minZ && z <= lake.maxZ) {
                    if (Float.isNaN(det)) {
                        det = detailNoise.compute(x, z, 0) - 0.5F;
                    }
                    float targetWaterY = Math.max(waterLevel, lake.waterY);
                    float approxBedY = targetWaterY - Math.min(this.maxLakeDepthNorm, levels.unit * 4.5F);
                    for (HydrologyGraph.LakeIsland isl : lake.islands) {
                        applyLakeIsland(cell, isl, x, z, targetWaterY, approxBedY, warpUnitX, warpUnitZ, det);
                    }
                }
                p += 2 + cellCount;
            }
        }

        if (perf) {
            hm.carverCalls++;
            hm.carverTotalNanos += System.nanoTime() - t0;
        }
    }

    private void applyDeltaFan(
            Cell cell,
            HydrologyGraph.DeltaFan fan,
            float rawX, float rawZ,
            float warpUnitX, float warpUnitZ
    ) {
        if (rawX < fan.minX || rawX > fan.maxX || rawZ < fan.minZ || rawZ > fan.maxZ) {
            return;
        }

        float ox = rawX - fan.apexX;
        float oz = rawZ - fan.apexZ;
        float along = ox * fan.dirX + oz * fan.dirZ;
        if (along < -56.0F) {
            return;
        }
        float across = -ox * fan.dirZ + oz * fan.dirX;

        float rRaw = (float) Math.sqrt(along * along + across * across);
        float maxOuter = Math.max(fan.deltaRadius * 1.42F, fan.abyssalRadius * 1.08F);
        if (rRaw >= maxOuter) {
            return;
        }

        float unit = levels.unit;
        float det = detailNoise.compute(rawX, rawZ, 0) - 0.5F;

        // Smooth domain-warped coordinates so delta island coastlines and abyssal lobes are organic
        float warpAmp = Math.min(48.0F, 14.0F + rRaw * 0.085F);
        float wAlong = along + warpUnitX * warpAmp;
        float wAcross = across + warpUnitZ * warpAmp;
        float r = (float) Math.sqrt(wAlong * wAlong + wAcross * wAcross);
        float theta = (float) Math.atan2(wAcross, Math.max(1.0F, wAlong));

        // Smooth entry ramp from behind apex (-32..+24 blk) so sediment tucks seamlessly into existing coast
        float apexT = NoiseUtil.clamp((along + 32.0F) / 56.0F, 0.0F, 1.0F);
        float apexRamp = apexT * apexT * (3.0F - 2.0F * apexT);

        // =========================================================================
        // PART 1: Subaerial Delta Plain & Shoaling Prodelta Slope
        // =========================================================================
        if (fan.deltaRadius > 0.001F && Math.abs(theta) < fan.halfAngle * 1.24F) {
            float angRatio = Math.abs(theta) / (fan.halfAngle * 1.24F);
            float angEnv = 1.0F - angRatio * angRatio;
            angEnv = angEnv * angEnv;

            // Bird's-foot / arcuate lobe protrusion aligned with distributary mouth azimuths
            float lobeBoost = 0.0F;
            float[] lobeAngs = fan.lobeAngles;
            float[] lobeWts = fan.lobeWeights;
            for (int k = 0; k < lobeAngs.length; k++) {
                float dAng = theta - lobeAngs[k];
                float g = (float) Math.exp(-(dAng * dAng) / (2.0F * 0.155F * 0.155F));
                float cand = g * lobeWts[k];
                if (cand > lobeBoost) {
                    lobeBoost = cand;
                }
            }

            // Inter-distributary bays indent naturally between protruding distributary mouth cusps
            float localDeltaR = fan.deltaRadius
                    * (0.58F + 0.56F * lobeBoost)
                    * (1.0F + det * 0.22F + warpUnitX * 0.14F);
            float prodeltaOuter = localDeltaR * 1.42F;

            if (r < prodeltaOuter) {
                float u = r / Math.max(1.0F, localDeltaR);
                float targetY;
                if (u <= 0.84F) {
                    // Low flat alluvial delta islands extending out along distributary levees
                    float microRelief = (det * 0.65F + warpUnitZ * 0.45F) * unit;
                    targetY = waterLevel + fan.plainHeight * (1.0F - 0.36F * u) + microRelief;
                } else {
                    // Shoaling prodelta slope dipping from emergent marsh edge down into shallow shelf
                    float st = NoiseUtil.clamp((u - 0.84F) / (1.42F - 0.84F), 0.0F, 1.0F);
                    float smooth = st * st * (3.0F - 2.0F * st);
                    float topY = waterLevel + fan.plainHeight * 0.70F;
                    float footY = waterLevel - 10.0F * unit;
                    targetY = lerp(topY, footY, smooth);
                }

                // Feather smoothly at the lateral wings of the fan
                float blendWeight = apexRamp * NoiseUtil.clamp(angEnv * 1.35F, 0.0F, 1.0F);
                float depositedY = lerp(cell.height, targetY, blendWeight);

                // Strictly depositional: raise bay/shelf into delta islands, never flatten coastal hills/cliffs
                if (depositedY > cell.height) {
                    cell.height = depositedY;
                    if (cell.height > waterLevel) {
                        cell.moisture = Math.max(cell.moisture, 0.82F);
                        cell.riverMask = Math.min(cell.riverMask, 0.22F);
                        if (cell.terrain.isDeepOcean() || cell.terrain.isShallowOcean()
                                || cell.terrain == TerrainType.COAST || cell.terrain == TerrainType.BEACH) {
                            cell.terrain = (cell.height < waterLevel + 1.35F * unit)
                                    ? TerrainType.BEACH
                                    : TerrainType.FLATS;
                        }
                    } else if (cell.height > waterLevel - 10.0F * unit && cell.terrain.isDeepOcean()) {
                        cell.terrain = TerrainType.SHALLOW_OCEAN;
                    }
                }
            }
        }

        // =========================================================================
        // PART 2: Underwater Submarine Abyssal Fan (Turbidite Apron + Feeder Canyon)
        // =========================================================================
        if (fan.abyssalRadius > 0.001F && cell.height < waterLevel - 1.5F * unit
                && Math.abs(theta) < fan.abyssalHalfAngle) {
            float startR = Math.max(36.0F, fan.deltaRadius * 0.45F);
            if (r > startR && r < fan.abyssalRadius) {
                float uAbyss = (r - startR) / Math.max(1.0F, fan.abyssalRadius - startR);

                // Continental-rise fan profile: rapid rise beneath prodelta slope, broad sweeping
                // mid-fan sediment dome, then smooth concave feathering onto the abyssal plain.
                float rise = NoiseUtil.clamp(uAbyss / 0.14F, 0.0F, 1.0F);
                rise = rise * rise * (3.0F - 2.0F * rise);
                float decay = (float) Math.pow(Math.max(0.0F, 1.0F - uAbyss), 1.35);
                float cosCap = 0.5F + 0.5F * (float) Math.cos(uAbyss * Math.PI);
                float radialEnv = rise * (0.55F * decay + 0.45F * cosCap);

                // Broad lateral fan bell with distinct radiating turbidite depositional lobes
                float angNorm = Math.abs(theta) / fan.abyssalHalfAngle;
                float latCos = (float) Math.cos(angNorm * (Math.PI * 0.5));
                float latEnv = (float) Math.pow(latCos, 1.65);

                float lobeWave = 0.84F
                        + 0.16F * (float) Math.sin(theta * 4.2F + fan.phaseSeed)
                        + 0.09F * (float) Math.sin(theta * 8.4F - fan.phaseSeed * 1.3F + uAbyss * 2.2F)
                        + 0.09F * det;

                float baseDeposit = fan.abyssalThickness * radialEnv * latEnv * lobeWave * apexRamp;

                // Meandering submarine feeder canyon / turbidite channel flanked by raised submarine levees
                float chanAxisAcross = (float) Math.sin(r * 0.0068F + fan.phaseSeed) * r * 0.105F;
                float dChan = Math.abs(wAcross - chanAxisAcross);
                float chanW = 20.0F + 32.0F * uAbyss;
                float channelMod = 0.0F;
                if (dChan < chanW * 3.0F) {
                    if (dChan < chanW) {
                        float ct = dChan / chanW;
                        channelMod = -0.44F * (1.0F - ct * ct); // crisp incised submarine turbidite canyon
                    } else {
                        float lt = (dChan - chanW) / (chanW * 2.0F);
                        float levee = (float) Math.sin(lt * Math.PI);
                        channelMod = +0.24F * levee; // raised flanking submarine levees
                    }
                }

                float netDeposit = Math.max(0.0F, baseDeposit * (1.0F + channelMod));
                if (netDeposit > 0.0002F) {
                    // Strictly keep submarine fan underwater, sloping naturally deeper seaward from the shelf break
                    float offFrac = NoiseUtil.clamp(
                            (r - fan.deltaRadius) / Math.max(120.0F, fan.abyssalRadius - fan.deltaRadius), 0.0F, 1.0F);
                    float minSubmergeBlocks = 4.0F + 16.0F * offFrac;
                    float maxSubmergedY = waterLevel - minSubmergeBlocks * unit;
                    float targetBedY = Math.min(maxSubmergedY, cell.height + netDeposit);
                    if (targetBedY > cell.height) {
                        cell.height = targetBedY;
                    }
                }
            }
        }
    }

    private void applyFloodplain(
            Cell cell,
            HydrologyGraph.FloodplainZone fp,
            int segStart,
            int segEnd,
            float rawX, float rawZ,
            float warpUnitX, float warpUnitZ
    ) {
        if (rawX < fp.minX || rawX > fp.maxX || rawZ < fp.minZ || rawZ > fp.maxZ) {
            return;
        }
        // Floodplains are inland alluvial valleys — never alter open ocean
        if (cell.height <= waterLevel + levels.unit * 0.4F) {
            return;
        }

        float[] xs = fp.xs;
        float[] zs = fp.zs;
        int n = xs.length;
        if (n < 2) return;

        float macro = macroValleyNoise.compute(rawX, rawZ, 0) - 0.5F;
        // Smooth macro-scale domain warp for natural sweeping valley walls (no high-frequency pimpling)
        float wx = rawX + macro * 42.0F + warpUnitX * 10.0F;
        float wz = rawZ + (macroValleyNoise.compute(rawX + 317.0F, rawZ - 241.0F, 0) - 0.5F) * 42.0F + warpUnitZ * 10.0F;

        // Minimize signed capsule distance (dist - benchR) across ALL segments of this floodplain (only 8..44
        // vertices). Because min_i(dist_i - R_i) is strictly 1-Lipschitz continuous even across concave bends
        // and tapered ends, floodplain bluffs never jump discontinuously across medial-axis creases.
        float benchMod = 1.0F + macro * 0.28F + warpUnitX * 0.05F;
        float maxBenchR = Math.min(fp.peakHalfWidth * 1.32F, fp.maxInfluenceRadius * 0.52F);
        float maxInfSq = fp.maxInfluenceRadius * fp.maxInfluenceRadius;

        float bestSd = Float.MAX_VALUE;
        float bestDist = Float.MAX_VALUE;
        float bestBenchR = 0.0F;
        int bestSeg = -1;
        float bestT = 0.0F;

        for (int i = 1; i < n; i++) {
            float ax = xs[i - 1], az = zs[i - 1];
            float dx = xs[i] - ax, dz = zs[i] - az;
            float lenSq = dx * dx + dz * dz;
            float t;
            if (lenSq < 1.0e-5F) {
                t = 0.0F;
            } else {
                t = ((wx - ax) * dx + (wz - az) * dz) / lenSq;
                if (t < 0.0F) t = 0.0F;
                else if (t > 1.0F) t = 1.0F;
            }

            float ex = wx - (ax + t * dx);
            float ez = wz - (az + t * dz);
            float d2 = ex * ex + ez * ez;
            if (d2 >= maxInfSq) {
                continue;
            }
            float baseHW = lerp(fp.halfWidth[i - 1], fp.halfWidth[i], t);
            if (baseHW <= 0.01F) {
                continue;
            }
            float segBenchR = Math.min(maxBenchR, baseHW * benchMod);
            float d = (float) Math.sqrt(d2);
            float sd = d - segBenchR;
            if (sd < bestSd) {
                bestSd = sd;
                bestDist = d;
                bestBenchR = segBenchR;
                bestSeg = i - 1;
                bestT = t;
            }
        }

        if (bestSeg < 0) {
            return;
        }

        // Compute unwarped waterY projection only around bestSeg (+/-3 segments)
        float bestRawDistSq = Float.MAX_VALUE;
        int bestRawSeg = bestSeg;
        float bestRawT = bestT;
        int rStart = Math.max(1, bestSeg - 2);
        int rEnd = Math.min(n - 1, bestSeg + 4);
        for (int i = rStart; i <= rEnd; i++) {
            float ax = xs[i - 1], az = zs[i - 1];
            float dx = xs[i] - ax, dz = zs[i] - az;
            float lenSq = dx * dx + dz * dz;
            float rt = lenSq < 1.0e-5F ? 0.0F : NoiseUtil.clamp(((rawX - ax) * dx + (rawZ - az) * dz) / lenSq, 0.0F, 1.0F);
            float rex = rawX - (ax + rt * dx);
            float rez = rawZ - (az + rt * dz);
            float rd2 = rex * rex + rez * rez;
            if (rd2 < bestRawDistSq) {
                bestRawDistSq = rd2;
                bestRawSeg = i - 1;
                bestRawT = rt;
            }
        }

        int ri0 = bestRawSeg >= 0 ? bestRawSeg : bestSeg;
        float localWaterY = Math.max(waterLevel, lerp(fp.waterY[ri0], fp.waterY[ri0 + 1], bestRawT));
        float unit = levels.unit;
        float det = detailNoise.compute(rawX, rawZ, 0) - 0.5F;

        float dist = bestDist;
        float benchR = bestBenchR;
        float benchBaseY = localWaterY + Math.min(bankHeightNorm, 2.3F * unit);

        float heightDiff = Math.max(0.0F, cell.height - benchBaseY);
        float heightDiffBlocks = heightDiff / unit;
        float bluffSlope = Math.max(2.3F, this.valleySlopeRatio * 1.25F);
        // Use a floodplain-uniform bluff fade width bounded by (maxInfluenceRadius - maxBenchR) so
        // t = bestSd / bluffFadeW is strictly continuous across segment bisectors (zero step jumps!).
        float maxBluffFade = Math.max(24.0F, fp.maxInfluenceRadius - maxBenchR);
        float bluffFadeW = Math.min(maxBluffFade, Math.max(fp.peakHalfWidth * 0.45F, heightDiffBlocks * bluffSlope));

        if (bestSd >= bluffFadeW) {
            return;
        }

        if (bestSd < 0.0F) {
            // Smooth, gently undulating alluvial terrace with subtle scroll bars and coherent backswamp meadows
            float frac = NoiseUtil.clamp(1.0F + bestSd / Math.max(1.0F, benchR), 0.0F, 1.0F);
            float scrollBar = (float) Math.sin(dist * 0.085F + macro * 5.0F) * 0.30F * unit;
            // Gentle backswamp swale dip across outer 45..88% of terrace
            float backswamp = 0.0F;
            if (frac > 0.45F && frac < 0.90F) {
                float bt = (frac - 0.45F) / 0.45F;
                backswamp = (float) Math.sin(bt * Math.PI) * 0.72F * unit;
            }
            float edgeRise = frac > 0.82F ? ((frac - 0.82F) / 0.18F) * 1.35F * unit : 0.0F;
            float floorY = Math.max(
                    localWaterY + 0.65F * unit,
                    benchBaseY + scrollBar - backswamp + edgeRise
            );

            if (floorY < cell.height) {
                cell.height = floorY;
                cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.ValleyFloor);
                cell.riverMask = Math.min(cell.riverMask, 0.20F + 0.36F * frac);
                cell.moisture = Math.max(cell.moisture, 0.80F + 0.18F * (backswamp > 0.22F * unit ? 1.0F : 0.0F));
                if (!cell.terrain.isRiver() && !cell.terrain.isLake()
                        && !cell.terrain.isDeepOcean() && !cell.terrain.isShallowOcean()) {
                    // Use coherent macro + medium noise so backswamp wetlands form natural 40-100 block meadows
                    float marshField = macro * 0.70F + warpUnitZ * 0.30F;
                    if (backswamp > 0.28F * unit && marshField < -0.06F) {
                        cell.terrain = TerrainType.WETLAND;
                    } else {
                        cell.terrain = TerrainType.FLATS;
                    }
                }
            }
        } else {
            // Smooth sweeping alluvial valley bluffs rising naturally into surrounding hillsides
            float t = bestSd / Math.max(1.0F, bluffFadeW);
            float st = t * t * (3.0F - 2.0F * t);
            float gully = 1.0F + macro * 0.18F * (1.0F - Math.abs(2.0F * t - 1.0F));
            float rimY = benchBaseY + 1.35F * unit;
            float bluffY = lerp(rimY, cell.height, NoiseUtil.clamp(st * gully, 0.0F, 1.0F));
            if (bluffY < cell.height) {
                cell.height = bluffY;
                cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.ValleyFadeout);
                cell.riverMask = Math.min(cell.riverMask, 0.56F + 0.44F * st);
            }
        }

        // Carve any abandoned organic oxbow lakes nestled on this alluvial floodplain bench
        // (do not gate on benchR * 0.96F, which would slice an oxbow's smooth rim taper abruptly!)
        if (fp.oxbows.length > 0) {
            float oxWx = rawX + warpUnitX * 13.0F;
            float oxWz = rawZ + warpUnitZ * 13.0F;
            for (HydrologyGraph.OxbowLake ox : fp.oxbows) {
                carveOxbowLake(cell, ox, rawX, rawZ, oxWx, oxWz, det);
            }
        }
    }

    private void carveOxbowLake(
            Cell cell,
            HydrologyGraph.OxbowLake ox,
            float rawX, float rawZ,
            float wx, float wz,
            float det
    ) {
        if (wx < ox.minX || wx > ox.maxX || wz < ox.minZ || wz > ox.maxZ) {
            return;
        }
        if (cell.terrain.isRiver()) {
            return;
        }

        float[] oxs = ox.xs;
        float[] ozs = ox.zs;
        int n = oxs.length;
        if (n < 2) return;

        float bestDistSq = Float.MAX_VALUE;
        float bestArcFrac = 0.5F;
        for (int i = 1; i < n; i++) {
            float ax = oxs[i - 1], az = ozs[i - 1];
            float dx = oxs[i] - ax, dz = ozs[i] - az;
            float lenSq = dx * dx + dz * dz;
            float t = lenSq > 1.0e-5F ? NoiseUtil.clamp(((wx - ax) * dx + (wz - az) * dz) / lenSq, 0.0F, 1.0F) : 0.0F;
            float ex = wx - (ax + t * dx);
            float ez = wz - (az + t * dz);
            float d2 = ex * ex + ez * ez;
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                bestArcFrac = ((i - 1) + t) / (n - 1);
            }
        }

        // Taper smoothly toward both silted-up crescent horn tips with organic shoreline variation
        float tipTaper = 0.34F + 0.66F * (float) Math.sin(bestArcFrac * Math.PI);
        float effRad = Math.max(2.0F, ox.bedRadius * tipTaper * (1.0F + det * 0.32F));
        float rimRad = effRad + 9.0F;
        if (bestDistSq >= rimRad * rimRad) {
            return;
        }

        float dist = (float) Math.sqrt(bestDistSq);
        float targetWaterY = Math.max(waterLevel, ox.waterY);

        if (dist < effRad) {
            float rNorm = dist / effRad;
            float bowl = 1.0F - rNorm * rNorm;
            float bedY = targetWaterY - ox.bedDepth * tipTaper * (0.25F + 0.75F * bowl);
            if (bedY < cell.height) {
                cell.height = bedY;
            }
            if (cell.height < targetWaterY) {
                cell.terrain = TerrainType.LAKE;
                cell.erosionMask = true;
                cell.moisture = 1.0F;
                cell.riverMask = 0.0F;
                cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
                cell.riverWaterLevel = targetWaterY;
            }
        } else {
            float t = (dist - effRad) / Math.max(1.0F, rimRad - effRad);
            float st = t * t * (3.0F - 2.0F * t);
            float rimY = targetWaterY + levels.unit * 1.15F;
            float blended = lerp(rimY, cell.height, st);
            if (bluffOk(blended, cell.height)) {
                cell.height = blended;
                cell.moisture = Math.max(cell.moisture, 0.92F);
                cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.Banks);
            }
        }
    }

    private static boolean bluffOk(float candidate, float current) {
        return candidate < current;
    }

    private void carveReach(
            Cell cell,
            float preReachHeight,
            HydrologyGraph.RiverReach reach,
            int segStart,
            int segEnd,
            float sliceMaxInfSq,
            float rawX, float rawZ,
            float wx, float wz,
            float rimLakeY,
            float rimWeight
    ) {
        if (wx < reach.minX || wx > reach.maxX || wz < reach.minZ || wz > reach.maxZ) {
            return;
        }

        float[] xs = reach.xs;
        float[] zs = reach.zs;
        int n = xs.length;
        if (n < 2) return;

        // Find closest point along ONLY this bucket's overlapping segment slice [segStart..segEnd]:
        //  - micro-warped (wx, wz) drives organic bank/channel distance (dist)
        //  - unwarped (rawX, rawZ) is then projected locally around bestSeg to preserve monotonic waterY
        float bestDistSq = Float.MAX_VALUE;
        int bestSeg = -1;
        float bestT = 0.0F;
        float bestProjX = 0.0F;
        float bestProjZ = 0.0F;

        float maxInfSq = reach.maxInfluenceRadius * reach.maxInfluenceRadius;

        if (HydrologyPerfMetrics.isActive()) {
            HydrologyPerfMetrics.current().carverReachSegChecks += (segEnd - segStart + 1);
        }

        float[] sDx = reach.segDx;
        float[] sDz = reach.segDz;
        float[] sInvLenSq = reach.segInvLenSq;

        for (int i = segStart; i <= segEnd; i++) {
            float ax = xs[i - 1];
            float az = zs[i - 1];
            float dx = sDx[i];
            float dz = sDz[i];
            float invL2 = sInvLenSq[i];
            float t;
            if (invL2 == 0.0F) {
                t = 0.0F;
            } else {
                t = ((wx - ax) * dx + (wz - az) * dz) * invL2;
                if (t < 0.0F) t = 0.0F;
                else if (t > 1.0F) t = 1.0F;
            }

            float px = ax + t * dx;
            float pz = az + t * dz;
            float ex = wx - px;
            float ez = wz - pz;
            float d2 = ex * ex + ez * ez;
            if (d2 < bestDistSq) {
                bestDistSq = d2;
                bestSeg = i - 1;
                bestT = t;
                bestProjX = px;
                bestProjZ = pz;
            }
        }

        if (bestSeg < 0 || bestDistSq >= sliceMaxInfSq) {
            return;
        }

        // Local unwarped projection around bestSeg (+/-3 segments, strictly covers <=11-block micro-warp)
        float bestRawDistSq = Float.MAX_VALUE;
        int bestRawSeg = bestSeg;
        float bestRawT = bestT;
        int rStart = Math.max(1, bestSeg - 2);
        int rEnd = Math.min(n - 1, bestSeg + 4);
        for (int i = rStart; i <= rEnd; i++) {
            float ax = xs[i - 1];
            float az = zs[i - 1];
            float dx = sDx[i];
            float dz = sDz[i];
            float invL2 = sInvLenSq[i];
            float rt;
            if (invL2 == 0.0F) {
                rt = 0.0F;
            } else {
                rt = ((rawX - ax) * dx + (rawZ - az) * dz) * invL2;
                if (rt < 0.0F) rt = 0.0F;
                else if (rt > 1.0F) rt = 1.0F;
            }
            float rex = rawX - (ax + rt * dx);
            float rez = rawZ - (az + rt * dz);
            float rd2 = rex * rex + rez * rez;
            if (rd2 < bestRawDistSq) {
                bestRawDistSq = rd2;
                bestRawSeg = i - 1;
                bestRawT = rt;
            }
        }

        // At a waterfall a place belongs to the river above it or to the one below, never to something between the two (that made the
        // rock behind the water jagged), and the edge between them winds
        float toEdge = -1.0F, shallow = 0.0F, onRock = -99.0F, prow = -99.0F, stone = -99.0F;
        // how many blocks lower the water lies on the steps before the edge, and how many higher on those at the fall's foot
        int tips = 0, lifts = 0;
        Cliff cliff = null;
        if (reach.open != null) {
            cliff = this.cliff(reach, bestRawSeg, rawX, rawZ);
            if (cliff != null && cliff.below && reach.bowl != null && Math.hypot(rawX - reach.bowl.x(), rawZ - reach.bowl.z()) < CLIFF) {
                // (in the bowl of a tall fall no rubble lies by the river: heaped up by the height of the fall it stood in front of it)
                cliff = null;
            }
            int fall = -1;
            float down = 99.0F, across = 0.0F;
            boolean tailed = false;
            float here = lerp(reach.bedRadius[bestRawSeg], reach.bedRadius[bestRawSeg + 1], bestRawT);
            for (int i = Math.max(1, bestRawSeg - (reach.rockTail == null ? 7 : 30)); i <= Math.min(n - 1, bestRawSeg + (reach.shoe == null ? 9 : 15)); i++) {
                float length = (float) Math.sqrt(sDx[i] * sDx[i] + sDz[i] * sDz[i]);
                if (length < 0.05F || length > 1.8F || reach.waterY[i - 1] - reach.waterY[i] < 1.4F * levels.unit) {
                    continue;
                }
                float ox = rawX - 0.5F * (xs[i - 1] + xs[i]), oz = rawZ - 0.5F * (zs[i - 1] + zs[i]);
                float d = (ox * sDx[i] + oz * sDz[i]) / length;
                if (reach.rock != null && reach.rock[i] > 0.0F && d < 0.0F && -d < reach.rockLong[i] + Falls.STRAYS && bestRawSeg < i) {
                    // the rock that divides a fall reaches further up the river than the fall's edge strays (looked for no further than that, it was cut
                    // off straight across); up there the river may wind, and its middle is the river's own
                    float near = NoiseUtil.clamp((-d - 3.0F) / 6.0F, 0.0F, 1.0F), line = (ox * sDz[i] - oz * sDx[i]) / length;
                    float segX = sDx[bestRawSeg + 1], segZ = sDz[bestRawSeg + 1], side = (rawX - xs[bestRawSeg]) * segZ - (rawZ - zs[bestRawSeg]) * segX;
                    float out = lerp(line, Math.copySign((float) Math.sqrt(bestRawDistSq), side), near), bed = reach.bedRadius[i - 1];
                    if (Math.abs(out) < bed) {
                        // (where its streams do not go over side by side the rock is whole as far up as the first of them does)
                        float half = reach.rock[i], before = -d + Falls.edge(rawX, rawZ, line, Math.max(1.0F, bed), xs[i], zs[i], 0.0F, half) * (1.0F - near);
                        onRock = Falls.onRock(rawX, rawZ, out, Math.max(Math.min(before, 0.0F), before - Falls.after(line, half, Math.max(1.0F, bed), xs[i], zs[i], false) * (1.0F - near)), half, reach.rockLong[i], bed, lerp(bed, here, near), xs[i], zs[i]);
                    }
                }
                if (reach.rockTail != null && reach.rockTail[i] > 0.0F && d > -Falls.STRAYS && d < reach.rockTail[i] + Falls.STRAYS && bestRawSeg >= i - 1) {
                    // the same down the river, where the streams run on apart
                    float near = NoiseUtil.clamp((d - 3.0F) / 6.0F, 0.0F, 1.0F), line = (ox * sDz[i] - oz * sDx[i]) / length;
                    float segX = sDx[bestRawSeg + 1], segZ = sDz[bestRawSeg + 1], side = (rawX - xs[bestRawSeg]) * segZ - (rawZ - zs[bestRawSeg]) * segX;
                    float out = lerp(line, Math.copySign((float) Math.sqrt(bestRawDistSq), side), near), bed = Math.max(1.0F, reach.bedRadius[i - 1]);
                    if (Math.abs(out) < bed) {
                        prow = Falls.prow(rawX, rawZ, out, d - Falls.edge(rawX, rawZ, line, bed, xs[i], zs[i], 0.0F, reach.rock[i]) * (1.0F - near), reach.rock[i], bed, Math.min(bed, lerp(bed, here, near)), xs[i], zs[i],
                            (reach.waterY[i - 1] - reach.waterY[i]) / levels.unit, reach.rockTail[i]);
                        tailed = true;
                    }
                }
                if (Math.abs(d) < Math.abs(down) && Math.abs(d) < Falls.STRAYS + 1.0F + (reach.shoe == null || d > 0.0F ? 0.0F : reach.shoe[i])) {
                    fall = i;
                    down = d;
                    across = (ox * sDz[i] - oz * sDx[i]) / length;
                }
            }
            if (fall > 0 && Math.abs(across) < reach.bedRadius[fall] + 30.0F) {
                float edge = Falls.edge(rawX, rawZ, across, Math.max(1.0F, reach.bedRadius[fall - 1]), xs[fall], zs[fall], reach.shoe == null ? 0.0F : reach.shoe[fall], reach.rock == null ? 0.0F : reach.rock[fall]);
                boolean below = down > edge;
                if (!below) {
                    prow = -99.0F;
                }
                toEdge = below ? -1.0F : edge - down;
                shallow = Falls.lip(xs[fall], zs[fall]);
                float high = (reach.waterY[fall - 1] - reach.waterY[fall]) / levels.unit, bed = Math.max(1.0F, reach.bedRadius[fall - 1]);
                if (below) {
                    // (highest in the middle of the fall: at its sides the pool reaches up to the rock)
                    lifts = Falls.steps(rawX, rawZ, down - edge + 0.9F * Math.max(0.0F, Math.abs(across) - 0.45F * bed), xs[fall], zs[fall], high, true);
                    if (Math.abs(across) < bed && (reach.rock == null || reach.rock[fall] <= 0.0F) && (reach.shoe == null || reach.shoe[fall] <= 0.0F)) {
                        lifts = Math.max(lifts, Falls.ledge(rawX, rawZ, across, down - edge, xs[fall], zs[fall], high));
                    }
                } else {
                    tips = Falls.steps(rawX, rawZ, toEdge, xs[fall], zs[fall], high, false);
                }
                if (below && !tailed && reach.rock != null && reach.rock[fall] > 0.0F) {
                    float tall = (reach.waterY[fall - 1] - reach.waterY[fall]) / levels.unit;
                    prow = Falls.prow(rawX, rawZ, across, down - edge, reach.rock[fall], bed, bed, xs[fall], zs[fall], tall, 0.0F);
                }
                if (reach.shoe != null && reach.shoe[fall] > 0.0F && Math.abs(across) < reach.bedRadius[fall - 1]) {
                    stone = Falls.stone(rawX, rawZ, across, edge - down, reach.bedRadius[fall - 1], xs[fall], zs[fall], (reach.waterY[fall - 1] - reach.waterY[fall]) / levels.unit);
                }
                if (below) {
                    onRock = -99.0F;
                }
                if (below ? bestRawSeg < fall : bestRawSeg >= fall - 1) {
                    bestRawSeg = fall - 1;
                    bestRawT = below ? 1.0F : 0.0F;
                }
                if (below ? bestSeg < fall : bestSeg >= fall - 1) {
                    bestSeg = fall - 1;
                    bestT = below ? 1.0F : 0.0F;
                }
            }
        }

        int i0 = bestSeg;
        int i1 = bestSeg + 1;
        int ri0 = (bestRawSeg >= 0) ? bestRawSeg : i0;
        int ri1 = ri0 + 1;

        float targetWaterY = Math.max(waterLevel, lerp(reach.waterY[ri0], reach.waterY[ri1], bestRawT));
        float bedRadius = lerp(reach.bedRadius[i0], reach.bedRadius[i1], bestT);
        float bedDepth = lerp(reach.bedDepth[i0], reach.bedDepth[i1], bestT);
        float baseBankW = lerp(reach.bankWidth[i0], reach.bankWidth[i1], bestT);
        float localMaxInf = (reach.vertexInfluence != null && i1 < reach.vertexInfluence.length)
                ? lerp(reach.vertexInfluence[i0], reach.vertexInfluence[i1], bestT)
                : reach.maxInfluenceRadius;

        float dist = (float) Math.sqrt(bestDistSq);

        boolean secondary = reach.isSecondaryChannel();

        // Foreshorten the radial cap behind fine headwater spring tips (C1-continuous at behind=0)
        // so shallow Order-1 headwaters begin as pointed hillside gullies rather than semicircular bowls,
        // while fading out smoothly on deeply incised canyon headwalls (>10 blk) so they never steepen.
        if (!secondary && bestSeg == 0 && bestT <= 1.0e-4F && reach.bedRadius[0] <= 1.25F) {
            float rawExcess = Math.max(0.0F, (preReachHeight - targetWaterY) / levels.unit);
            float tipFade = 1.0F - NoiseUtil.clamp((rawExcess - 10.0F) / 14.0F, 0.0F, 1.0F);
            if (tipFade > 0.01F) {
                float segDx0 = xs[1] - xs[0];
                float segDz0 = zs[1] - zs[0];
                float segLen0 = (float) Math.sqrt(segDx0 * segDx0 + segDz0 * segDz0);
                if (segLen0 > 1.0e-4F) {
                    float behind = -((wx - xs[0]) * segDx0 + (wz - zs[0]) * segDz0) / segLen0;
                    if (behind > 0.0F) {
                        float bScaled = behind * (0.80F * tipFade);
                        dist = (float) Math.sqrt(bestDistSq + bScaled * bScaled);
                    }
                }
            }
        }

        // Stream-size scaling: fine Order-1 tendrils stay tight hillside rills (streamScale ~ 0),
        // while major confluences and trunks open into broad, flat-floored valleys (streamScale -> 1).
        float streamScale = NoiseUtil.clamp((bedRadius - 1.4F) / 12.6F, 0.0F, 1.0F);
        float valleyScale = streamScale * streamScale * (3.0F - 2.0F * streamScale);

        // Local bank width & subtle organic width variation
        float det = detailNoise.compute(rawX, rawZ, 0) - 0.5F;
        float widthMult = 1.0F + det * 0.28F;
        float zone1Radius = Math.max(0.85F, bedRadius * widthMult);
        float upperY = targetWaterY;
        if (tips > 0) {
            targetWaterY = Math.max(waterLevel, targetWaterY - tips * levels.unit);
        }
        // the bank goes down beside those steps, and less so further out
        float tipped = dist > zone1Radius ? tips * NoiseUtil.clamp(1.0F - (dist - zone1Radius - 1.0F) / (3.0F + tips), 0.0F, 1.0F) * levels.unit : 0.0F;
        // Beside a waterfall the valley's side keeps its even slope: it does not step down with the water
        if (reach.valleyY != null && dist > zone1Radius) {
            targetWaterY = Math.max(waterLevel, besideFall(reach, ri0, ri1, bestRawT, dist - zone1Radius));
            if (cliff != null) {
                targetWaterY = cliff.at(targetWaterY, dist - zone1Radius);
            }
            targetWaterY = Math.max(waterLevel, targetWaterY - tipped);
        }
        float minBankShoulder = lerp(1.8F, 3.8F, streamScale);
        float zone2Radius = zone1Radius + Math.max(minBankShoulder, baseBankW * lerp(0.22F, 0.34F, streamScale));

        float effBankHeight = secondary
                ? Math.min(bankHeightNorm, levels.unit * 1.85F)
                : bankHeightNorm * lerp(0.42F, 1.05F, streamScale);
        float valleyFloorY = targetWaterY + effBankHeight;
        float heightDiff = Math.max(0.0F, preReachHeight - valleyFloorY);
        float heightDiffBlocks = heightDiff / levels.unit;

        // Floodplain bench widens naturally in lowlands and opens dramatically on large confluences,
        // while fine headwater tendrils keep tight V-notch profiles with minimal flat benches.
        float gorgePinch = 1.0F - NoiseUtil.clamp(heightDiffBlocks / 36.0F, 0.0F, 0.85F);
        float floodplainMult = secondary ? 0.22F : lerp(0.05F, 0.72F, valleyScale);
        float floodplainW = baseBankW * floodplainMult * gorgePinch * (0.85F + det * 0.30F);
        float zone3Radius = Math.min(zone2Radius + floodplainW, Math.max(zone2Radius, localMaxInf * lerp(0.32F, 0.52F, valleyScale)));

        // Gusseted V-shape valley wall fadeout driven by preset valleySlope ratio, scaled by stream size
        // Tightens modestly on shallow headwaters, while relaxing to full valleySlopeRatio on deep cuts
        // (heightDiffBlocks > 12) so incised hillsides never steepen into vertical cliffs.
        float deepRelax = NoiseUtil.clamp((heightDiffBlocks - 12.0F) / 14.0F, 0.0F, 1.0F);
        float slopeMult = lerp(lerp(0.85F, 1.12F, valleyScale), Math.max(1.0F, lerp(0.85F, 1.12F, valleyScale)), deepRelax);
        float effSlopeRatio = (secondary && heightDiffBlocks <= 10.0F)
                ? Math.min(this.valleySlopeRatio, 1.8F)
                : Math.max(2.4F, this.valleySlopeRatio * slopeMult);
        float incisedSpread = 1.0F + 0.16F * NoiseUtil.clamp((heightDiffBlocks - 12.0F) / 14.0F, 0.0F, 1.0F);
        float slopeRun = heightDiffBlocks * effSlopeRatio * incisedSpread;
        float fadeWidth = Math.max(baseBankW * (secondary ? 0.45F : lerp(0.42F, 1.05F, streamScale)), slopeRun);
        float zone4Radius = Math.min(zone3Radius + fadeWidth, localMaxInf);

        // On steep cascade slices OR multi-segment curved U-bend slices, smoothly blend waterY,
        // bedRadius, bankWidth, and localMaxInf across nearly-tied segments (exponential softmin on
        // d - bestDist, vanishing smoothly at dist == zone1Radius). This keeps riverbeds & banks locked
        // to exact targetWaterY (zero bank undercutting) while melting concave-bend Voronoi medial-axis
        // creases out on the hillsides into C-infinity smooth slopes.
        if (dist > zone1Radius && segEnd > segStart
                && ((reach.waterY[segStart - 1] - reach.waterY[segEnd]) > levels.unit * 2.0F
                || Math.abs(reach.bankWidth[segEnd] - reach.bankWidth[segStart - 1]) > 2.5F
                || (segEnd - segStart) >= 3)) {
            float scale = (dist - zone1Radius) * 0.24F;
            if (scale > 0.35F) {
                float invScale = 1.0F / scale;
                float wSum = 0.0F;
                float wySum = 0.0F;
                float bedSum = 0.0F;
                float bankSum = 0.0F;
                float infSum = 0.0F;
                boolean hasVInf = reach.vertexInfluence != null;
                for (int i = segStart; i <= segEnd; i++) {
                    float ax = xs[i - 1], az = zs[i - 1];
                    float dx = sDx[i], dz = sDz[i];
                    float invL2 = sInvLenSq[i];
                    float stSeg = invL2 == 0.0F ? 0.0F : NoiseUtil.clamp(((wx - ax) * dx + (wz - az) * dz) * invL2, 0.0F, 1.0F);
                    float ex = wx - (ax + stSeg * dx);
                    float ez = wz - (az + stSeg * dz);
                    float d2 = ex * ex + ez * ez;
                    if (d2 >= maxInfSq) continue;
                    float sDist = (float) Math.sqrt(d2);
                    float delta = Math.max(0.0F, sDist - dist) * invScale;
                    if (delta > 12.0F) continue;
                    float w = (float) Math.exp(-delta);
                    float sBed = lerp(reach.bedRadius[i - 1], reach.bedRadius[i], stSeg);
                    float sWy = Math.max(waterLevel, reach.valleyY == null ? lerp(reach.waterY[i - 1], reach.waterY[i], stSeg) : besideFall(reach, i - 1, i, stSeg, sDist - Math.max(0.85F, sBed * widthMult)));
                    float sBank = lerp(reach.bankWidth[i - 1], reach.bankWidth[i], stSeg);
                    float sInf = hasVInf ? lerp(reach.vertexInfluence[i - 1], reach.vertexInfluence[i], stSeg) : reach.maxInfluenceRadius;
                    wSum += w;
                    wySum += w * sWy;
                    bedSum += w * sBed;
                    bankSum += w * sBank;
                    infSum += w * sInf;
                }
                if (wSum > 0.0F) {
                    float blendedWy = wySum / wSum;
                    if (cliff != null) {
                        blendedWy = cliff.at(cliff.below ? lerp(blendedWy, Math.min(blendedWy, targetWaterY), cliff.near) : blendedWy, dist - zone1Radius);
                    }
                    blendedWy = Math.max(waterLevel, blendedWy - tipped);
                    float blendedBed = bedSum / wSum;
                    float blendedBank = bankSum / wSum;
                    float blendedInf = infSum / wSum;
                    // Ramp hillside softmin smoothly outside zone1 so steep creeks and concave U-bends never form cliffs
                    float bankBlend = NoiseUtil.clamp((dist - zone1Radius) / Math.max(8.0F, (zone2Radius - zone1Radius) * 1.6F), 0.0F, 1.0F);
                    float sb = bankBlend * bankBlend * (3.0F - 2.0F * bankBlend);
                    targetWaterY = lerp(targetWaterY, blendedWy, sb);
                    bedRadius = lerp(bedRadius, blendedBed, sb);
                    baseBankW = lerp(baseBankW, blendedBank, sb);
                    localMaxInf = lerp(localMaxInf, blendedInf, sb);
                    streamScale = NoiseUtil.clamp((bedRadius - 1.4F) / 12.6F, 0.0F, 1.0F);
                    valleyScale = streamScale * streamScale * (3.0F - 2.0F * streamScale);
                    zone1Radius = Math.max(0.85F, bedRadius * widthMult);
                    minBankShoulder = lerp(1.8F, 3.8F, streamScale);
                    zone2Radius = zone1Radius + Math.max(minBankShoulder, baseBankW * lerp(0.22F, 0.34F, streamScale));
                    effBankHeight = secondary
                            ? Math.min(bankHeightNorm, levels.unit * 1.85F)
                            : bankHeightNorm * lerp(0.42F, 1.05F, streamScale);
                    valleyFloorY = targetWaterY + effBankHeight;
                    heightDiff = Math.max(0.0F, preReachHeight - valleyFloorY);
                    heightDiffBlocks = heightDiff / levels.unit;
                    gorgePinch = 1.0F - NoiseUtil.clamp(heightDiffBlocks / 36.0F, 0.0F, 0.85F);
                    floodplainMult = secondary ? 0.22F : lerp(0.05F, 0.72F, valleyScale);
                    floodplainW = baseBankW * floodplainMult * gorgePinch * (0.85F + det * 0.30F);
                    zone3Radius = Math.min(zone2Radius + floodplainW, Math.max(zone2Radius, localMaxInf * lerp(0.32F, 0.52F, valleyScale)));
                    float deepRelax2 = NoiseUtil.clamp((heightDiffBlocks - 12.0F) / 14.0F, 0.0F, 1.0F);
                    float slopeMult2 = lerp(lerp(0.85F, 1.12F, valleyScale), Math.max(1.0F, lerp(0.85F, 1.12F, valleyScale)), deepRelax2);
                    effSlopeRatio = (secondary && heightDiffBlocks <= 10.0F)
                            ? Math.min(this.valleySlopeRatio, 1.8F)
                            : Math.max(2.4F, this.valleySlopeRatio * slopeMult2);
                    float incisedSpread2 = 1.0F + 0.16F * NoiseUtil.clamp((heightDiffBlocks - 12.0F) / 14.0F, 0.0F, 1.0F);
                    slopeRun = heightDiffBlocks * effSlopeRatio * incisedSpread2;
                    fadeWidth = Math.max(baseBankW * (secondary ? 0.45F : lerp(0.42F, 1.05F, streamScale)), slopeRun);
                    zone4Radius = Math.min(zone3Radius + fadeWidth, localMaxInf);
                }
            }
        }

        TallFalls.Bowl bowl = reach.bowl;
        if (bowl != null && Math.hypot(rawX - bowl.x(), rawZ - bowl.z()) < 2.0F * bowl.reach()) {
            float most = bowl.most(rawX, rawZ) * levels.unit, own = lerp(reach.waterY[ri0], reach.waterY[ri1], bestRawT);
            boolean above = own > (bowl.floor() + 0.5F * bowl.tall()) * levels.unit, front = most < 1.0E6F * levels.unit && bowl.past(rawX, rawZ) > 0.0F;
            own -= tipped;
            float soft = above ? 0.0F : bowl.soft(rawX, rawZ) * levels.unit, cut = cell.height - most;
            // (round the stream above the fall the land is that stream's)
            if (cut > -soft && (front || !above)) {
                // (the two run into each other: where they only crossed, the bowl had an edge all round)
                float to = Math.min(cell.height, most) - (Math.abs(cut) < soft ? (soft - Math.abs(cut)) * (soft - Math.abs(cut)) / (4.0F * soft) : 0.0F);
                cut = (cell.height - to) / levels.unit;
                cell.height = to;
                cell.rock = true;
                // its walls and floor are worn by their climate as all land is, gullies and all, but right by the water
                float off = NoiseUtil.clamp((dist - zone1Radius - 3.0F) / 9.0F, 0.0F, 1.0F), deep = NoiseUtil.clamp((cut - 3.0F) / 22.0F, 0.0F, 1.0F);
                // (what is done for the sides of gorges comes in with how deep it is cut: at once, it left a step of fifteen blocks all along the bowl's edge)
                cell.gorge = Math.max(cell.gorge, off * deep * deep * (3.0F - 2.0F * deep));
                if (front) {
                    cell.riverMask = Math.min(cell.riverMask, 0.01F + 0.99F * off * off);
                    cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.ValleyFloor);
                }
            }
            // (beside the falling water too, where the pool is wider than the fall: it reached back there behind the edge, a slot as tall as the fall)
            if (!front && (dist > zone1Radius || bowl.across(rawX, rawZ) > bowl.bed() - 0.3F) && !above && bowl.behind(rawX, rawZ)) {
                // behind the bowl's wall the stream at its foot digs nothing
                // (nor is it a bank of that stream, to be made gentle: pits were dug behind the wall, and it stood between them as a blade)
                cell.rock = true;
                return;
            }
            if (dist > zone1Radius && front) {
                // (the bowl alone shapes the land here: a bank along the stream cut both its sides back in two straight, even slopes)
                return;
            }
            // round it the stream has a bank, and no valley: that is the bowl's
            if (dist > zone2Radius) {
                // (by the water it has here: evened out along the stream it was the lower one's too, and the bank above the fall gave way)
                // (gentler here and steeper there, and worn by the climate: one even slope all along it was a trench)
                float slope = 0.6F + 0.55F * (1.0F + Falls.noise(rawX, rawZ, 21.0F, 33.0F)) + 0.2F * Falls.noise(rawX, rawZ, 7.0F, 35.0F), beyond = dist - zone2Radius;
                float bank = (above ? Math.max(valleyFloorY, own + effBankHeight) : valleyFloorY) + (slope * beyond + 0.02F * beyond * beyond) * levels.unit;
                if (cell.height > bank) {
                    cell.height = bank;
                    float off = NoiseUtil.clamp(beyond / 9.0F, 0.0F, 1.0F);
                    cell.gorge = Math.max(cell.gorge, off);
                    cell.riverMask = Math.min(cell.riverMask, 0.1F + 0.9F * off * off);
                    cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.Banks);
                }
                return;
            }
        }

        if (dist >= zone4Radius) {
            return;
        }

        // Update continuous riparian mask (0 at riverbed, 1 outside valley)
        float valleyFrac = NoiseUtil.clamp((dist - zone1Radius) / Math.max(1.0F, zone4Radius - zone1Radius), 0.0F, 1.0F);
        float maskVal = valleyFrac * valleyFrac * (3.0F - 2.0F * valleyFrac);
        // the sides of a gorge below a fall are the land's, not the river's: the filters of their climate shape them from a few blocks
        // off the water on, as they do the land above
        if (reach.open != null && dist > zone1Radius) {
            float deep = (lerp(reach.valleyY[ri0], reach.valleyY[ri1], bestRawT) - lerp(reach.waterY[ri0], reach.waterY[ri1], bestRawT)) / levels.unit;
            float off = NoiseUtil.clamp((dist - zone1Radius - 2.0F) / 12.0F, 0.0F, 1.0F);
            // (coming in with the gorge's own opening and out again at its edge: else it ended on a line straight across the slopes)
            float wide = GORGE_SIDES * deep + 10.0F, edge = NoiseUtil.clamp((wide - dist + zone1Radius) / (0.5F * wide), 0.0F, 1.0F);
            float much = NoiseUtil.clamp((deep - 3.0F) / 9.0F, 0.0F, 1.0F) * lerp(reach.open[ri0], reach.open[ri1], bestRawT) * edge * edge * (3.0F - 2.0F * edge);
            maskVal = lerp(maskVal, Math.max(maskVal, 0.9F * off * off * (3.0F - 2.0F * off)), much);
            cell.gorge = Math.max(cell.gorge, much);
        }
        cell.riverMask = Math.min(cell.riverMask, maskVal);

        float carvedHeight;
        RiverCarverSettings.RiverZone zoneTag;

        if (dist < zone1Radius) {
            // Zone 1: U/parabolic riverbed profile
            float rNorm = dist / zone1Radius;
            float profile = 1.0F - rNorm * rNorm;
            float depthVar = 1.0F + det * 0.22F;
            carvedHeight = targetWaterY - bedDepth * depthVar * (0.20F + 0.80F * profile);
            if (toEdge >= 0.0F && toEdge < Falls.RISES) {
                // the bed comes up to the lip: the water goes over it one block deep, seldom two
                float t = Math.max(0.0F, (toEdge - 1.5F) / (Falls.RISES - 1.5F));
                float lip = ((float) Math.floor(targetWaterY / levels.unit + 0.001F) - shallow + 0.5F) * levels.unit;
                carvedHeight = Math.max(carvedHeight, lip - 3.5F * t * t * (3.0F - 2.0F * t) * levels.unit);
            }
            if (reach.rock != null && toEdge >= 0.0F && zone1Radius - dist > 0.4F) {
                // (a whole block of water up to the bank: an arm round the rock is narrow, and fell dry where the water steps down to the edge)
                carvedHeight = Math.min(carvedHeight, ((float) Math.floor(targetWaterY / levels.unit + 0.001F) - 0.5F) * levels.unit);
            }
            if (stone > 0.0F) {
                // a loose stone or a tooth of the rock; the water goes round it
                cell.height = Math.min(Math.max(preReachHeight, targetWaterY + 2.6F * levels.unit), targetWaterY + stone * levels.unit);
                cell.rock = true;
                cell.gorge = STONE;
                cell.riverZone = RiverCarverSettings.RiverZone.Banks;
                return;
            }
            if (stone > -6.0F) {
                carvedHeight = Math.max(carvedHeight, targetWaterY + (stone - 0.6F) * levels.unit);
            }
            if (prow > 1.0F && preReachHeight > targetWaterY + 1.2F * levels.unit) {
                // the same rock in front of the edge, as far as the land stood there
                cell.height = Math.min(preReachHeight, targetWaterY + prow * levels.unit);
                cell.rock = true;
                cell.gorge = STONE;
                cell.riverZone = RiverCarverSettings.RiverZone.Banks;
                return;
            }
            if (lifts > 0 && zone1Radius - dist > 1.2F && preReachHeight >= targetWaterY + lifts * levels.unit) {
                // the fall runs out over ledges of the rock it has not worn away yet, down to its pool
                targetWaterY += lifts * levels.unit;
                carvedHeight = ((float) Math.floor(targetWaterY / levels.unit + 0.001F) - 0.5F) * levels.unit;
                cell.height = Math.max(cell.height, carvedHeight + 0.01F * levels.unit);
            }
            if (onRock > -4.0F && preReachHeight > targetWaterY - 9.0F * levels.unit) {
                // rock the river has not worn away: it runs round it on both sides (land that is there; where that has come down to
                // the water at the edge, up to the water's top, as the banks)
                // (by the river's height above the steps before the edge: the rock does not step down with the water)
                float by = onRock >= 0.2F ? upperY : targetWaterY;
                float rock = Math.min(Math.max(preReachHeight, ((float) Math.floor(by / levels.unit + 0.001F) + 0.2F) * levels.unit), by + onRock * levels.unit);
                if (onRock >= 0.2F) {
                    cell.height = rock;
                    cell.rock = true;
                    cell.gorge = STONE;
                    cell.riverZone = RiverCarverSettings.RiverZone.Banks;
                    return;
                }
                carvedHeight = Math.max(carvedHeight, rock);
            }
            zoneTag = RiverCarverSettings.RiverZone.Riverbed;
        } else if (dist < zone2Radius) {
            // Zone 2: Smooth bank transition from water surface to valley floor
            float t = (dist - zone1Radius) / Math.max(0.5F, zone2Radius - zone1Radius);
            float st = t * t * (3.0F - 2.0F * t);
            carvedHeight = lerp(targetWaterY, valleyFloorY, st);
            zoneTag = RiverCarverSettings.RiverZone.Banks;
        } else if (dist < zone3Radius) {
            // Zone 3: Gentle floodplain terrace
            float t = (dist - zone2Radius) / Math.max(0.5F, zone3Radius - zone2Radius);
            carvedHeight = valleyFloorY + t * (levels.unit * 1.25F);
            zoneTag = RiverCarverSettings.RiverZone.ValleyFloor;
        } else {
            // Zone 4: Gusseted organic slope fadeout into surrounding hillsides/mountains.
            // When a river's outer radius is clamped against a tall mountain flank (availFade < slopeRun),
            // relax smoothstep's 1.5x midpoint steepening toward linear and damp gully teeth so the
            // outer fadeout never piles an artificial vertical cliff onto the mountain flank.
            float availFade = Math.max(1.0F, zone4Radius - zone3Radius);
            float t = (dist - zone3Radius) / availFade;
            float st = t * t * (3.0F - 2.0F * t);
            float compress = NoiseUtil.clamp((slopeRun / availFade) - 1.0F, 0.0F, 1.0F);
            float profile = lerp(st, t, compress * 0.95F);
            float gullyAmp = 0.22F * (1.0F - compress);
            float gully = 1.0F + det * gullyAmp * (1.0F - Math.abs(2.0F * t - 1.0F));
            float baseFloor = valleyFloorY + levels.unit * 1.25F;
            carvedHeight = lerp(baseFloor, preReachHeight, NoiseUtil.clamp(profile * gully, 0.0F, 1.0F));
            zoneTag = RiverCarverSettings.RiverZone.ValleyFadeout;
        }

        // Smoothly protect lake basins & enclosing rims from being undercut by nearby river Zone-2/3/4
        // valley cones using a C1-continuous envelope in both distance (dist > zone1Radius) and height
        // (safeFloor = min(preReachHeight, rimLakeY + 0.75*unit)) so zero vertical step ever forms.
        if (rimWeight > 0.001F && rimLakeY > 0.0F && dist > zone1Radius) {
            float dropBlocks = Math.max(0.0F, (rimLakeY - targetWaterY) / levels.unit);
            float dSpan = NoiseUtil.clamp(Math.max(4.5F, dropBlocks * 1.85F), 4.5F, 72.0F);
            float dt = NoiseUtil.clamp((dist - zone1Radius) / dSpan, 0.0F, 1.0F);
            float distEnv = dt * dt * (3.0F - 2.0F * dt);
            float safeFloor = Math.min(preReachHeight, rimLakeY + levels.unit * 0.75F);
            if (carvedHeight < safeFloor) {
                carvedHeight = lerp(carvedHeight, safeFloor, rimWeight * distEnv);
            }
        }

        if (reach.valleyY != null && dist >= zone1Radius && carvedHeight < cell.height) {
            carvedHeight = Math.max(carvedHeight, Math.min(cell.height, shoulder(reach, segStart, segEnd, wx, wz, widthMult, targetWaterY) - tipped));
        }

        // At the very seaward mouth tip of a delta distributary where surrounding seabed is already
        // open shallow ocean, keep carving the submerged mouth-bar trough while transitioning terrain
        // naturally into ocean so channels open cleanly instead of terminating as blunt stubs.
        boolean openSeaMouthTip = reach.distributary
                && bestSeg >= n - 3
                && cell.height < waterLevel - levels.unit * 1.25F
                && (cell.terrain.isShallowOcean() || cell.terrain.isDeepOcean());

        if (carvedHeight < cell.height) {
            cell.height = carvedHeight;
            cell.riverZone = pickStrongerZone(cell.riverZone, zoneTag);

            if (dist < zone1Radius && carvedHeight < targetWaterY && !openSeaMouthTip) {
                boolean keepLake = cell.terrain.isLake()
                        && (reach.endorheic || targetWaterY >= cell.riverWaterLevel - levels.unit * 1.5F);
                if (!keepLake) {
                    cell.terrain = TerrainType.RIVER;
                    if (cell.riverWaterLevel <= 0.0F || targetWaterY < cell.riverWaterLevel) {
                        cell.riverWaterLevel = targetWaterY;
                    }
                }
                cell.erosionMask = true;
                cell.moisture = 1.0F;
                bakeFlowVector(cell, xs[i1] - xs[i0], zs[i1] - zs[i0], bestProjX - wx, bestProjZ - wz, dist, zone1Radius);
            }
        } else if (dist < zone1Radius && cell.height < targetWaterY
                && !cell.terrain.isDeepOcean() && !cell.terrain.isShallowOcean()) {
            // Existing valley floor is already below targetWaterY (e.g., entering a lake or confluence)
            boolean keepLake = cell.terrain.isLake()
                    && (reach.endorheic || targetWaterY >= cell.riverWaterLevel - levels.unit * 1.5F);
            if (!keepLake) {
                cell.terrain = TerrainType.RIVER;
                if (cell.riverWaterLevel <= 0.0F || targetWaterY < cell.riverWaterLevel) {
                    cell.riverWaterLevel = targetWaterY;
                }
            }
            cell.erosionMask = true;
            cell.moisture = 1.0F;
            cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
            bakeFlowVector(cell, xs[i1] - xs[i0], zs[i1] - zs[i0], bestProjX - wx, bestProjZ - wz, dist, zone1Radius);
        }
    }

    /** How far from a waterfall (blocks) the land goes by its cliff, wholly and at all. */
    private static final float CLIFF_WHOLE = 26.0F, CLIFF = 46.0F;

    /**
     * The cliff a waterfall comes over, at a place beside the river. It runs out from the lip to both sides, and on from there down the valley: the
     * river below dug its valley out behind the lip too, and the land there stood beside the water as a nose with the fall running
     * down it.
     */
    private record Cliff(boolean below, float near, float upper, float lower, float past, float unit) {
        /** What the land goes by (as if it were the water's height) so far out from the river's edge. */
        float at(float y, float out) {
            if (out <= 1.0F) {
                return y;
            }
            if (!this.below) {
                // no river below the fall digs here
                return Math.max(y, y + (this.upper - y) * this.near);
            }
            // beside the fall the rock goes down from its lip to the pool in steps that grow less, and the further out the longer they run
            // (nothing by the water stands higher than what lies behind it: that was a blade of rock along the fall)
            float tall = (this.upper - this.lower) / this.unit, t = NoiseUtil.clamp((out - 1.0F) / (2.0F + 0.25F * tall), 0.0F, 1.0F);
            float left = Math.max(0.0F, 1.0F - this.past / (NoiseUtil.clamp(0.5F * tall, 4.0F, 8.0F) + 0.4F * Math.min(out, 12.0F)));
            float heap = this.lower + (this.upper - this.lower) * left * left * t;
            return Math.max(y, y + (heap - y) * this.near);
        }
    }

    /** The cliff of the nearest fall, or null where none is near. */
    private Cliff cliff(HydrologyGraph.RiverReach reach, int seg, float x, float z) {
        int n = reach.xs.length;
        float best = CLIFF;
        Cliff found = null;
        for (int i = Math.max(1, seg - 24); i <= Math.min(n - 1, seg + 26); i++) {
            float dx = reach.segDx[i], dz = reach.segDz[i], length = (float) Math.sqrt(dx * dx + dz * dz), drop = reach.waterY[i - 1] - reach.waterY[i];
            if (length < 0.05F || length > 1.8F || drop < 4.0F * levels.unit) {
                continue;
            }
            float ox = x - 0.5F * (reach.xs[i - 1] + reach.xs[i]), oz = z - 0.5F * (reach.zs[i - 1] + reach.zs[i]), far = (float) Math.sqrt(ox * ox + oz * oz);
            if (far >= best) {
                continue;
            }
            best = far;
            float down = (ox * dx + oz * dz) / length, across = (ox * dz - oz * dx) / length;
            float bed = Math.max(1.0F, reach.bedRadius[i - 1]), beside = Math.abs(across) - bed, edge = Falls.edge(x, z, across, bed, reach.xs[i], reach.zs[i], reach.shoe == null ? 0.0F : reach.shoe[i], reach.rock == null ? 0.0F : reach.rock[i]);
            // (beside the water the cliff comes forward, the water has worn itself in: where it fell back a pocket lay behind the lip's corner)
            float past = down - (beside > 0.0F ? Math.max(edge, -1.0F) + Math.min(3.0F, 0.8F * beside) : edge);
            float t = NoiseUtil.clamp((far - CLIFF_WHOLE) / (CLIFF - CLIFF_WHOLE), 0.0F, 1.0F);
            // (the cliff turns down the valley further out)
            past -= 0.012F * across * across;
            found = new Cliff(past > 0.0F, 1.0F - t * t * (3.0F - 2.0F * t), reach.waterY[i - 1], reach.waterY[i], Math.max(0.0F, past), levels.unit);
        }
        return found;
    }

    /** How far out (blocks) the side of a gorge below a waterfall runs for every block it rises. */
    private static final float GORGE_SIDES = 3.8F;

    /**
     * What a valley's side goes by (as if it were the water's height) so far out from the river's edge, where the river has come down
     * in falls: from the water up to where it would have run without them. Over the more ground the deeper it lies: within seven
     * blocks whatever the fall, a tall one ran in a slot cut out of the land.
     */
    private float besideFall(HydrologyGraph.RiverReach reach, int a, int b, float t, float out) {
        float water = lerp(reach.waterY[a], reach.waterY[b], t), side = lerp(reach.valleyY[a], reach.valleyY[b], t);
        float open = reach.open == null ? 0.0F : lerp(reach.open[a], reach.open[b], t);
        float run = 7.0F + GORGE_SIDES * open * Math.max(0.0F, (side - water) / levels.unit);
        float up = NoiseUtil.clamp((out + 1.5F) / run, 0.0F, 1.0F), eased = up * up * (3.0F - 2.0F * up);
        return lerp(water, side, lerp(eased, up, 0.6F * NoiseUtil.clamp((run - 7.0F) / 14.0F, 0.0F, 1.0F)));
    }

    /**
     * How high the ground beside a waterfall has to stay to hold the water above the fall, or 0 where that water is not near. The
     * ground at the lip lies nearest to the pool below, and carved for the pool alone it would leave the river open at that corner.
     */
    private float shoulder(HydrologyGraph.RiverReach reach, int from, int to, float x, float z, float widthMult, float poolY) {
        float height = 0.0F;
        for (int i = from; i <= to; i++) {
            float above = Math.max(reach.waterY[i - 1], reach.waterY[i]);
            if (above < poolY + levels.unit) {
                continue;
            }
            float dx = reach.segDx[i], dz = reach.segDz[i], ax = reach.xs[i - 1], az = reach.zs[i - 1];
            float t = reach.segInvLenSq[i] == 0.0F ? 0.0F : NoiseUtil.clamp(((x - ax) * dx + (z - az) * dz) * reach.segInvLenSq[i], 0.0F, 1.0F);
            float water = lerp(reach.waterY[i - 1], reach.waterY[i], t);
            float bed = Math.max(0.85F, lerp(reach.bedRadius[i - 1], reach.bedRadius[i], t) * widthMult);
            float away = (float) Math.hypot(x - ax - t * dx, z - az - t * dz) - bed;
            // level with the water right at its edge only (any further, and the land stood as a wall along the pool below)
            height = Math.max(height, water + levels.unit * (0.5F - 30.0F * Math.max(0.0F, away - 1.2F)));
        }
        return height;
    }

    private void carveLake(
            Cell cell,
            HydrologyGraph.LakeBasin lake,
            int[] packedCells,
            int cellStart,
            int cellEnd,
            float rawX, float rawZ,
            float wx, float wz,
            float warpUnitX, float warpUnitZ
    ) {
        if (wx < lake.minX || wx > lake.maxX || wz < lake.minZ || wz > lake.maxZ) {
            return;
        }

        // Fast O(1) exact 2D topographic basin flood-fill: fills the true terrain contour
        // cell.height < targetWaterY inside the verified drainage basin (zero circles, zero crater walls).
        if (lake.basinMask != null) {
            float m = lake.sampleMask(rawX, rawZ);
            float rw = lake.rimGuard != null ? lake.sampleRimGuard(rawX, rawZ) : 0.0F;
            if (m <= 0.12F && rw <= 0.01F) {
                return;
            }
            float targetWaterY = Math.max(waterLevel, lake.waterY);
            if (cell.height < targetWaterY && m >= 0.48F) {
                float submerge = targetWaterY - cell.height;
                float shoreT = NoiseUtil.clamp(submerge / (levels.unit * 8.0F), 0.0F, 1.0F);
                float smoothShore = shoreT * shoreT * (3.0F - 2.0F * shoreT);
                float maskT = NoiseUtil.clamp((m - 0.48F) / 0.42F, 0.0F, 1.0F);
                float smoothMask = maskT * maskT * (3.0F - 2.0F * maskT);
                float det = detailNoise.compute(rawX, rawZ, 0) - 0.5F;
                float desiredDepth = Math.min(this.maxLakeDepthNorm, levels.unit * (6.5F + det * 2.0F));
                float targetBed = targetWaterY - desiredDepth;
                if (targetBed < cell.height) {
                    cell.height = lerp(cell.height, targetBed, smoothShore * smoothMask * 0.72F);
                }
                cell.terrain = TerrainType.LAKE;
                cell.erosionMask = true;
                cell.moisture = 1.0F;
                cell.riverMask = 0.0F;
                cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
                cell.riverWaterLevel = targetWaterY;
            } else if (cell.height >= targetWaterY) {
                if (m >= 0.35F) {
                    float above = cell.height - targetWaterY;
                    if (above < levels.unit * 5.0F) {
                        float t = 1.0F - above / (levels.unit * 5.0F);
                        cell.moisture = Math.max(cell.moisture, 0.68F * t * m);
                    }
                }
                // Protect the lake's enclosing rim (rimGuard apron) from TerrainFilters (CliffRelaxation
                // and Phacelle Erosion) eroding the dry shoreline below targetWaterY and leaving the lake
                // floating behind stone gasket walls.
                float rimProtect = Math.max(rw, m >= 0.35F ? NoiseUtil.clamp((m - 0.35F) / 0.45F, 0.0F, 1.0F) : 0.0F);
                if (rimProtect > 0.01F && cell.height < targetWaterY + levels.unit * 28.0F) {
                    float hFade = 1.0F - NoiseUtil.clamp(
                            (cell.height - (targetWaterY + levels.unit * 12.0F)) / (levels.unit * 16.0F), 0.0F, 1.0F);
                    float effProtect = rimProtect * hFade;
                    float lakeRimMask;
                    if (effProtect >= 0.70F) {
                        lakeRimMask = 0.002F;
                    } else {
                        float u = 1.0F - effProtect / 0.70F;
                        lakeRimMask = 0.002F + (u * u) * 0.15F;
                        if (this.runsOut) {
                            // (it went from 0.15 to 1 within a block, and what goes by it broke off along that line: a wall of fifteen blocks for half a mile)
                            float end = NoiseUtil.clamp((u - 0.25F) / 0.72F, 0.0F, 1.0F);
                            lakeRimMask = Math.max(lakeRimMask, end * end * (3.0F - 2.0F * end));
                        }
                    }
                    cell.riverMask = Math.min(cell.riverMask, lakeRimMask);
                }
            }
            return;
        }

        float[] lxs = lake.cellXs;
        float[] lzs = lake.cellZs;
        float[] lds = lake.cellDepths;
        float[] sectorRadii = lake.cellSectorRadii;
        float r = lake.cellRadius;
        float outerR = r * 2.15F;
        float outerRSq = outerR * outerR;

        // Smooth metaball-like normalized distance to ONLY this bucket's overlapping lake Voronoi cells
        if (HydrologyPerfMetrics.isActive()) {
            HydrologyPerfMetrics.current().carverLakeCellChecks += (cellEnd - cellStart);
        }
        float minNorm = Float.MAX_VALUE;
        float nearestDepth = 0.0F;
        if (sectorRadii == null) {
            float minDistSq = Float.MAX_VALUE;
            for (int p = cellStart; p < cellEnd; p++) {
                int i = packedCells[p];
                float dx = wx - lxs[i];
                float dz = wz - lzs[i];
                float d2 = dx * dx + dz * dz;
                if (d2 < minDistSq) {
                    minDistSq = d2;
                    nearestDepth = lds[i];
                }
            }
            if (minDistSq >= outerRSq) {
                return;
            }
            minNorm = (float) Math.sqrt(minDistSq) / Math.max(1.0F, r);
        } else {
            for (int p = cellStart; p < cellEnd; p++) {
                int i = packedCells[p];
                float dx = wx - lxs[i];
                float dz = wz - lzs[i];
                float d2 = dx * dx + dz * dz;
                if (d2 >= outerRSq) {
                    continue;
                }
                float effR = d2 > 1.0e-4F ? sampleLakeSectorRadius(sectorRadii, i, dx, dz) : r;
                float norm = (float) Math.sqrt(d2) / Math.max(4.0F, effR);
                if (norm < minNorm) {
                    minNorm = norm;
                    nearestDepth = lds[i];
                }
            }
            if (minNorm >= 2.15F) {
                return;
            }
        }

        float det = detailNoise.compute(rawX, rawZ, 0) - 0.5F;
        float targetWaterY = Math.max(waterLevel, lake.waterY);
        boolean elevatedContour = sectorRadii != null && targetWaterY > waterLevel + levels.unit * 2.0F;
        float shoreNorm = elevatedContour ? (1.04F + det * 0.12F) : (0.98F + det * 0.24F);

        if (!elevatedContour) {
            // Lowland / sea-level lake: smooth, slope-proportional shallow basin that naturally carves
            // into gentle lowland plains (<= 14 blocks above sea level) with wide sweeping grassy shores
            // and zero vertical crater walls or interior Voronoi depth bisector steps.
            float lakeDepth = Math.min(this.maxLakeDepthNorm, levels.unit * (6.2F + det * 1.8F));
            if (minNorm < shoreNorm) {
                float t = minNorm / shoreNorm;
                float bowl = 1.0F - t * t;
                float bedY = targetWaterY - lakeDepth * bowl;
                if (bedY < cell.height) {
                    cell.height = bedY;
                }
                if (cell.height < targetWaterY) {
                    cell.terrain = TerrainType.LAKE;
                    cell.erosionMask = true;
                    cell.moisture = 1.0F;
                    cell.riverMask = 0.0F;
                    cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
                    cell.riverWaterLevel = targetWaterY;
                }
            } else {
                float rimY = targetWaterY + levels.unit * 0.65F;
                float excess = Math.max(0.0F, cell.height - rimY);
                float excessBlocks = excess / levels.unit;
                float shoreSlope = Math.max(2.8F, this.valleySlopeRatio * 1.40F);
                float maxFade = Math.max(24.0F, (2.15F - shoreNorm) * r);
                float fadeW = Math.min(maxFade, Math.max(22.0F, excessBlocks * shoreSlope));
                float distPastShore = (minNorm - shoreNorm) * r;
                if (distPastShore < fadeW) {
                    float ft = distPastShore / Math.max(1.0F, fadeW);
                    float st = ft * ft * (3.0F - 2.0F * ft);
                    float bankY = lerp(targetWaterY, cell.height, st);
                    if (bankY < cell.height) {
                        cell.height = bankY;
                        cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.ValleyFadeout);
                        cell.riverMask = Math.min(cell.riverMask, 0.20F + 0.80F * st);
                        cell.moisture = Math.max(cell.moisture, 0.72F * (1.0F - st));
                    }
                }
            }
            return;
        }

        if (minNorm < shoreNorm) {
            float t = minNorm / shoreNorm;
            float bowl = 1.0F - t * t;
            float lakeDepth = Math.min(this.maxLakeDepthNorm, Math.max(levels.unit * 2.5F, nearestDepth));
            float bedY = targetWaterY - lakeDepth * (0.20F + 0.80F * bowl);

            // Pure C1-continuous topographic lake fill for elevated highland lakes:
            // - Naturally submerged pixels (origH < targetWaterY) flood and deepen smoothly into the lakebed.
            // - Shallow interior bumps (<= 2.5 blocks above targetWaterY inside minNorm < 0.88) gently submerge
            //   so basins & island moats stay continuous; taller surrounding hills are NEVER carved into sheer
            //   vertical crater walls.
            if (cell.height < targetWaterY) {
                float submergeFrac = NoiseUtil.clamp((targetWaterY - cell.height) / (levels.unit * 10.0F), 0.0F, 1.0F);
                float smoothSub = submergeFrac * submergeFrac * (3.0F - 2.0F * submergeFrac);
                float edgeFade = 1.0F - t * t;
                float sculptedBedY = lerp(cell.height, Math.min(cell.height, bedY), smoothSub * edgeFade);
                cell.height = Math.min(cell.height, sculptedBedY);
                cell.terrain = TerrainType.LAKE;
                cell.erosionMask = true;
                cell.moisture = 1.0F;
                cell.riverMask = 0.0F;
                cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
                cell.riverWaterLevel = targetWaterY;
            } else if (minNorm < 0.88F) {
                float excess = cell.height - targetWaterY;
                float maxBump = levels.unit * 2.5F;
                if (excess < maxBump) {
                    float rt = NoiseUtil.clamp((minNorm - 0.38F) / 0.50F, 0.0F, 1.0F);
                    float radialEnv = 1.0F - rt * rt * (3.0F - 2.0F * rt);
                    float ht = excess / maxBump;
                    float heightEnv = 1.0F - ht * ht * (3.0F - 2.0F * ht);
                    float w = radialEnv * heightEnv;
                    if (w > 0.001F) {
                        float blendedY = lerp(cell.height, bedY, w);
                        if (blendedY < cell.height) {
                            cell.height = blendedY;
                            if (cell.height < targetWaterY) {
                                cell.terrain = TerrainType.LAKE;
                                cell.erosionMask = true;
                                cell.moisture = 1.0F;
                                cell.riverMask = 0.0F;
                                cell.riverZone = RiverCarverSettings.RiverZone.Riverbed;
                                cell.riverWaterLevel = targetWaterY;
                            } else {
                                cell.riverZone = pickStrongerZone(cell.riverZone, RiverCarverSettings.RiverZone.Banks);
                                cell.riverMask = Math.min(cell.riverMask, 1.0F - w);
                            }
                        }
                    }
                }
            }
        }
    }

    private static float sampleLakeSectorRadius(float[] sectorRadii, int cellIdx, float dx, float dz) {
        double ang = Math.atan2(dz, dx);
        if (ang < 0.0) {
            ang += Math.PI * 2.0;
        }
        float pos = (float) (ang * (4.0 / Math.PI));
        int s0 = ((int) pos) & 7;
        int s1 = (s0 + 1) & 7;
        float frac = pos - (int) pos;
        int base = cellIdx << 3;
        float r0 = sectorRadii[base + s0];
        float r1 = sectorRadii[base + s1];
        return r0 + (r1 - r0) * frac;
    }

    private void applyLakeIsland(
            Cell cell,
            HydrologyGraph.LakeIsland isl,
            float rawX, float rawZ,
            float targetWaterY,
            float lakeBedY,
            float warpUnitX, float warpUnitZ,
            float det
    ) {
        if (rawX < isl.minX || rawX > isl.maxX || rawZ < isl.minZ || rawZ > isl.maxZ) {
            return;
        }

        float dx = rawX - isl.x;
        float dz = rawZ - isl.z;
        // Transform into island's local rotated frame
        float lx = dx * isl.cosAngle + dz * isl.sinAngle;
        float lz = -dx * isl.sinAngle + dz * isl.cosAngle;

        float meanR = 0.5F * (isl.radiusX + isl.radiusZ);
        float wAmp = Math.min(14.0F, meanR * 0.24F);
        float wlx = lx + warpUnitX * wAmp + det * (wAmp * 0.35F);
        float wlz = lz + warpUnitZ * wAmp + det * (wAmp * 0.35F);

        float ang = (float) Math.atan2(wlz, wlx);
        // 2-lobe and 3-lobe angular harmonics produce natural coves, headlands, and asymmetric islands
        float lobeMod = 1.00F
                + 0.14F * (float) Math.sin(2.0F * ang + isl.shapeSeed)
                + 0.09F * (float) Math.sin(3.0F * ang - isl.shapeSeed * 1.4F);

        float nx = wlx / Math.max(4.0F, isl.radiusX * lobeMod);
        float nz = wlz / Math.max(4.0F, isl.radiusZ * lobeMod);
        float u = (float) Math.sqrt(nx * nx + nz * nz);
        // Ensure submerged shoal apron always spans >= 16 blocks even on tiny islets in deep lakes
        float shoalSpanU = Math.max(0.55F, 16.0F / Math.max(4.0F, meanR));
        float maxU = 1.0F + shoalSpanU;
        if (u >= maxU) {
            return;
        }

        float unit = levels.unit;
        if (u < 1.0F) {
            // Emergent island rising organically from a gentle shoreline to a rounded/rocky summit knoll
            float radial = 1.0F - u * u;
            float hill = (float) Math.pow(radial, 1.15) * isl.peakHeight;
            float knoll = (det * 1.35F + warpUnitX * 0.65F) * unit * (1.0F - u * 0.7F);
            float islandY = targetWaterY + Math.max(unit * 0.35F, hill + knoll);

            if (islandY > cell.height) {
                cell.height = islandY;
            }
            if (cell.height > targetWaterY) {
                cell.erosionMask = false;
                cell.riverWaterLevel = 0.0F;
                cell.riverMask = Math.min(1.0F, 0.35F + 0.65F * (1.0F - u));
                cell.riverZone = RiverCarverSettings.RiverZone.Banks;
                cell.moisture = Math.max(cell.moisture, 0.72F);
                if (cell.height < targetWaterY + unit * 1.55F) {
                    cell.terrain = TerrainType.BEACH;
                } else if (isl.peakHeight > unit * 11.0F && u < 0.52F) {
                    cell.terrain = TerrainType.HILLS;
                } else {
                    cell.terrain = TerrainType.FLATS;
                }
            }
        } else {
            // Smooth submerged shoal apron sloping gently from island shore down to the actual lake bed
            // (blending directly to cell.height guarantees exact C1 continuity at u == maxU for any lake depth).
            float st = (u - 1.0F) / shoalSpanU;
            float smooth = st * st * (3.0F - 2.0F * st);
            float shoalY = lerp(targetWaterY - unit * 0.25F, cell.height, smooth);
            if (shoalY > cell.height && shoalY < targetWaterY) {
                cell.height = shoalY;
            }
        }
    }

    private static void bakeFlowVector(
            Cell cell,
            float segDx, float segDz,
            float inwardX, float inwardZ,
            float dist, float zone1Radius
    ) {
        float segLen = (float) Math.sqrt(segDx * segDx + segDz * segDz);
        if (segLen < 1.0e-4F) return;

        float dsX = segDx / segLen;
        float dsZ = segDz / segLen;

        float inLen = (float) Math.sqrt(inwardX * inwardX + inwardZ * inwardZ);
        float inX = inLen > 1.0e-4F ? inwardX / inLen : 0.0F;
        float inZ = inLen > 1.0e-4F ? inwardZ / inLen : 0.0F;

        float bankProx = NoiseUtil.clamp(dist / Math.max(1.0F, zone1Radius), 0.0F, 1.0F);
        float pull = bankProx * bankProx * 0.35F;
        float fx = dsX * (1.0F - pull) + inX * pull;
        float fz = dsZ * (1.0F - pull) + inZ * pull;

        // Pack 3-bit magnitude (1..7) + 5-bit angle (0..31), matching UpliftRiverCarver & ChunkFlowField
        int mag = Math.clamp(Math.round((1.0F - bankProx * 0.45F) * 6.0F), 1, 7);
        double angle = Math.atan2(fz, fx);
        if (angle < 0.0) angle += Math.PI * 2.0;
        int dir = ((int) Math.round((angle / (Math.PI * 2.0)) * 32.0)) & 31;

        cell.flowAngle = (byte) ((mag << 5) | dir);
        cell.hasFlow = true;
    }

    private static RiverCarverSettings.RiverZone pickStrongerZone(
            RiverCarverSettings.RiverZone current,
            RiverCarverSettings.RiverZone candidate
    ) {
        return zonePriority(candidate) > zonePriority(current) ? candidate : current;
    }

    private static int zonePriority(RiverCarverSettings.RiverZone z) {
        return switch (z) {
            case Riverbed -> 4;
            case Banks -> 3;
            case ValleyFloor -> 2;
            case ValleyFadeout -> 1;
            default -> 0;
        };
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
