package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import etcodehome.freeterraforged.FTFCommon;
import etcodehome.freeterraforged.data.worldgen.preset.settings.RiverSettings;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.continent.Continent;
import etcodehome.freeterraforged.world.worldgen.cell.continent.uplift.UpliftContinentGenerator;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.RiverGenerator;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.Rivermap;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.gen.GenWarp;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.river.Network;
import etcodehome.freeterraforged.world.worldgen.util.PosUtil;
import java.util.function.IntConsumer;

/**
 * {@link RiverGenerator} backed by the stepped multi-fidelity {@link VoronoiHydrologySolver}.
 *
 * <p>Resolves continent (or bridged landmass cluster) domain bounds, runs Level-0/Level-1 Voronoi
 * Priority-Flood hydrology, and wraps the resulting {@link HydrologyGraph} + {@link VoronoiRiverCarver}
 * into a cacheable {@link Rivermap}.
 */
public final class VoronoiRiverGenerator implements RiverGenerator {

    private final Heightmap heightmap;
    private final RiverSettings settings;
    private final long worldSeed;
    private final int tectonicScale;

    public VoronoiRiverGenerator(Heightmap heightmap, RiverSettings settings, long worldSeed, int continentScale) {
        this.heightmap = heightmap;
        this.settings = settings;
        this.worldSeed = worldSeed;
        this.tectonicScale = Math.max(2048, continentScale * 4);
    }

    private volatile boolean blind;

    @Override
    public boolean mayBeStale() {
        return this.blind;
    }

    @Override
    public boolean stale() {
        if (!this.blind) {
            return false;
        }
        Heightmap.Shape shape = this.heightmap.shape()[0];
        if (shape == null || !shape.known()) {
            return false;
        }
        this.blind = false;
        return true;
    }

    /** Work shared among the cores that plan rivers. */
    public static void spread(int n, IntConsumer work) {
        Ground.each(n, work);
    }

    private static final int LOOK = 384;
    /** A continent with less land than this many looks (about 1.5 square kilometres) has no rivers. */
    private static final int LEAST = 10;

    /**
     * Where a continent's own land lies, or null where there is next to none. Its middle says little: it can lie in
     * the sea with land all round it, and the land can reach further than any fixed box round it.
     */
    private int[] landBox(int x, int z) {
        Continent continent = this.heightmap.continent();
        float water = this.heightmap.levels().water;
        int n = (int) Math.ceil(this.tectonicScale * 1.15F / LOOK);
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        int land = 0;
        int wide = 2 * n + 1;
        // three by three to a piece: what the continent works out for one look serves those beside it
        int pieces = (wide + 2) / 3;
        boolean[] found = new boolean[wide * wide];
        Ground.each(pieces * pieces, k -> {
            Cell cell = new Cell();
            for (int c = 0; c < 9; c++) {
                int i = k % pieces * 3 + c % 3, j = k / pieces * 3 + c / 3;
                if (i >= wide || j >= wide) {
                    continue;
                }
                int px = x + (i - n) * LOOK, pz = z + (j - n) * LOOK;
                cell.reset();
                continent.apply(cell, px, pz);
                if (cell.continentX != x || cell.continentZ != z) {
                    continue;
                }
                cell.reset();
                this.heightmap.applyTerrain(cell, px, pz);
                found[j * wide + i] = cell.height > water;
            }
        });
        for (int j = -n; j <= n; j++) {
            for (int i = -n; i <= n; i++) {
                int px = x + i * LOOK, pz = z + j * LOOK;
                if (found[(j + n) * wide + i + n]) {
                    land++;
                    box[0] = Math.min(box[0], px);
                    box[1] = Math.min(box[1], pz);
                    box[2] = Math.max(box[2], px);
                    box[3] = Math.max(box[3], pz);
                }
            }
        }
        if (land < LEAST) {
            return null;
        }
        int pad = 2 * LOOK;
        return new int[] {box[0] - pad, box[1] - pad, box[2] + pad, box[3] + pad};
    }

    @Override
    public Rivermap generateRivers(int x, int z, long id) {
        Heightmap.Shape shape = this.heightmap.shape()[0];
        if (shape != null && !shape.known() && !shape.learn()) {
            FTFCommon.LOGGER.info("Rivers of the continent at {} {} are planned before the climate is known: they will be planned again", x, z);
            this.blind = true;
            Rivermap early = this.plan(x, z, null);
            if (!shape.known()) {
                return early;
            }
            // the climate became known meanwhile: these would be kept as if they had been planned with it
        }
        return this.plan(x, z, shape);
    }

    private static int plans;
    private static long since, planned;

    private static synchronized void planning(int more) {
        long now = System.nanoTime();
        if (plans > 0) {
            planned += now - since;
        }
        since = now;
        plans += more;
    }

    /** For how long (nanoseconds) rivers have been planned so far, anywhere: what waits for them meanwhile is not slow by itself. */
    public static synchronized long planned() {
        return planned + (plans > 0 ? System.nanoTime() - since : 0L);
    }

    private Rivermap plan(int x, int z, Heightmap.Shape shape) {
        long started = System.nanoTime();
        planning(1);
        Rivermap map;
        try {
            map = this.plan0(x, z, shape);
        } finally {
            planning(-1);
        }
        if (shape != null) {
            FTFCommon.LOGGER.info("Rivers of the continent at {} {} planned on its real land in {} ms", x, z, (System.nanoTime() - started) / 1000000L);
        }
        return map;
    }

    private Rivermap plan0(int x, int z, Heightmap.Shape shape) {
        Continent continent = heightmap.continent();

        if (this.heightmap.extras().rivers && !(continent instanceof UpliftContinentGenerator)) {
            int[] box = this.landBox(x, z);
            if (box != null && shape != null) {
                shape.prepare(box[0], box[1], box[2], box[3]);
            }
            HydrologyGraph graph = box == null ? HydrologyGraph.empty(x, z) : VoronoiHydrologySolver.solveDomain(
                    heightmap, settings, worldSeed, box[0], box[1], box[2], box[3], true, PosUtil.pack(x, z));
            graph = IslandRivers.add(graph, heightmap, settings, worldSeed, x, z, (int) (this.tectonicScale * 1.15F));
            if (shape != null) {
                graph = TallFalls.add(graph, heightmap, settings, worldSeed, x, z);
            }
            if (box == null && graph.reaches.length == 0 && graph.lakes.length == 0) {
                return new Rivermap(x, z, new Network[0], GenWarp.EMPTY);
            }
            VoronoiRiverCarver carver = new VoronoiRiverCarver(graph, heightmap.levels(), settings, worldSeed);
            carver.runsOut = true;
            Flush.levelCarved(heightmap, graph, carver, heightmap.levels());
            return new Rivermap(x, z, carver);
        }

        // Fast skip for open-ocean Voronoi cells (skipped continents or sub-coastal cells)
        float centerEdge = continent.getEdgeValue(x, z);
        if (centerEdge < heightmap.controlPoints().shallowOcean) {
            // Double-check if Uplift bridged cluster has land before skipping
            if (!(continent instanceof UpliftContinentGenerator uplift) || !uplift.hasLandNearCentroid(x, z)) {
                if (HydrologyPerfMetrics.isActive()) {
                    HydrologyPerfMetrics.current().oceanFastSkips++;
                }
                return new Rivermap(x, z, new Network[0], GenWarp.EMPTY);
            }
        }

        int minX, minZ, maxX, maxZ;
        long owner = PosUtil.pack(x, z);
        if (continent instanceof UpliftContinentGenerator uplift) {
            UpliftContinentGenerator.HydrologyCluster cluster = uplift.resolveHydrologyCluster(x, z);
            minX = cluster.minX();
            minZ = cluster.minZ();
            maxX = cluster.maxX();
            maxZ = cluster.maxZ();
            owner = PosUtil.pack(cluster.canonicalX(), cluster.canonicalZ());
        } else {
            int halfSpan = Math.round(tectonicScale * 0.72F);
            minX = x - halfSpan;
            minZ = z - halfSpan;
            maxX = x + halfSpan;
            maxZ = z + halfSpan;
        }

        HydrologyGraph graph = VoronoiHydrologySolver.solveDomain(
                heightmap, settings, worldSeed, minX, minZ, maxX, maxZ, true, owner);
        VoronoiRiverCarver carver = new VoronoiRiverCarver(graph, heightmap.levels(), settings, worldSeed);
        if (this.heightmap.extras().rivers) {
            Flush.levelCarved(heightmap, graph, carver, heightmap.levels());
        }
        return new Rivermap(x, z, carver);
    }
}
