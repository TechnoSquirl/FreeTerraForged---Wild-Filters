package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import etcodehome.freeterraforged.data.worldgen.preset.settings.RiverSettings;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.continent.Continent;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.util.PosUtil;

/**
 * The rivers and lakes of the islands in the open sea. A continent's plan is too coarse for them, and takes them for sea: each island that is
 * large enough is planned on its own, finer, and added to the plan of the continent whose sea it lies in. One that lies in the seas
 * of two is planned alike for both, so that its rivers meet.
 */
final class IslandRivers {
    /** How far apart (blocks) islands are looked for, and how far apart their land is walked. */
    private static final int LOOK = 256, STEP = 64;
    /** The smallest island that has streams (steps of land: about 300 blocks across), and the largest that is walked. */
    private static final int LEAST = 22, MOST = 9000;
    /** The sea round an island that is planned with it (blocks), and how much smaller the land is that feeds a stream than on a continent. */
    private static final int ROUND = 160;
    private static final float MORE = 2.8F;
    /** One lake to so many blocks of an island at most, how far apart two lie, and their radius (blocks). */
    private static final int LAND_PER_LAKE = 220_000, APART = 150;
    /** How many places at most the land round is looked at for a lake: that takes the time. */
    private static final int TRIES = 60;
    private static final float SMALLEST = 11.0F, LARGEST = 34.0F;

    private IslandRivers() {
    }

    /** The plan with the rivers of all islands in it that lie in this continent's sea. */
    static HydrologyGraph add(HydrologyGraph graph, Heightmap heightmap, RiverSettings settings, long seed, int x, int z, int reach) {
        List<long[]> islands = find(heightmap, x, z, reach);
        if (islands.isEmpty()) {
            return graph;
        }
        RiverSettings finer = settings.copy();
        finer.drainageDensity = Math.min(3.0F, settings.drainageDensity * MORE);
        List<HydrologyGraph.RiverReach> reaches = new ArrayList<>(Arrays.asList(graph.reaches));
        List<HydrologyGraph.LakeBasin> lakes = new ArrayList<>(Arrays.asList(graph.lakes));
        int minX = graph.domainMinX, minZ = graph.domainMinZ, maxX = graph.domainMaxX, maxZ = graph.domainMaxZ, had = reaches.size() + lakes.size();
        Found[] found = new Found[islands.size()];
        Ground.each(found.length, k -> found[k] = plan(islands.get(k), heightmap, finer, seed));
        for (Found f : found) {
            reaches.addAll(f.streams);
            lakes.addAll(f.lakes);
            if (!f.streams.isEmpty() || !f.lakes.isEmpty()) {
                minX = Math.min(minX, f.own.domainMinX);
                minZ = Math.min(minZ, f.own.domainMinZ);
                maxX = Math.max(maxX, f.own.domainMaxX);
                maxZ = Math.max(maxZ, f.own.domainMaxZ);
            }
        }
        if (reaches.size() + lakes.size() == had) {
            return graph;
        }
        return new HydrologyGraph(minX, minZ, maxX, maxZ, reaches.toArray(new HydrologyGraph.RiverReach[0]), lakes.toArray(new HydrologyGraph.LakeBasin[0]), graph.deltas, graph.floodplains, graph.stats);
    }

    private record Found(HydrologyGraph own, List<HydrologyGraph.RiverReach> streams, List<HydrologyGraph.LakeBasin> lakes) {
    }

    /** One island's streams and lakes. */
    private static Found plan(long[] island, Heightmap heightmap, RiverSettings finer, long seed) {
        Set<Long> land = new HashSet<>();
        int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
        for (long p : island) {
            int px = PosUtil.unpackLeft(p) * STEP, pz = PosUtil.unpackRight(p) * STEP;
            ax = Math.min(ax, px);
            az = Math.min(az, pz);
            bx = Math.max(bx, px);
            bz = Math.max(bz, pz);
            land.add(p);
        }
        HydrologyGraph own = VoronoiHydrologySolver.solveDomain(heightmap, finer, seed, ax - ROUND, az - ROUND, bx + ROUND, bz + ROUND, false, VoronoiHydrologySolver.ISLAND);
        List<HydrologyGraph.RiverReach> streams = new ArrayList<>();
        List<HydrologyGraph.LakeBasin> lakes = new ArrayList<>();
        for (HydrologyGraph.RiverReach r : own.reaches) {
            // (what else lies in the same box is another island's, or the mainland's)
            int m = r.xs.length / 2;
            if (on(land, r.xs[m], r.zs[m]) || on(land, r.xs[0], r.zs[0])) {
                streams.add(r);
            }
        }
        // a stream comes from higher up: what lies at the sea's height from end to end is a notch in the beach
        float sea = heightmap.levels().water + 2.0F * heightmap.levels().unit;
        Set<HydrologyGraph.RiverReach> fed = new HashSet<>();
        for (boolean more = true; more; ) {
            more = false;
            for (HydrologyGraph.RiverReach r : streams) {
                if (!fed.contains(r) && (r.waterY[0] >= sea || fed.stream().anyMatch(up -> meets(up, r)))) {
                    fed.add(r);
                    more = true;
                }
            }
        }
        streams.removeIf(r -> !fed.contains(r));
        for (HydrologyGraph.LakeBasin l : own.lakes) {
            if (l.cellXs.length > 0 && on(land, l.cellXs[0], l.cellZs[0])) {
                lakes.add(l);
            }
        }
        lakes.addAll(lakes(heightmap, streams, own.lakes, Math.clamp(island.length * (long) (STEP * STEP) / LAND_PER_LAKE, 1, 6), seed));
        return new Found(own, streams, lakes);
    }

    /** Whether one stream runs on into the other's start. */
    private static boolean meets(HydrologyGraph.RiverReach up, HydrologyGraph.RiverReach down) {
        int end = up.xs.length - 1;
        return up != down && Math.hypot(up.xs[end] - down.xs[0], up.zs[end] - down.zs[0]) < 12.0;
    }

    private static float hash(float x, float z, int salt) {
        int h = Math.round(x) * 0x2C1B3C6D ^ Math.round(z) * 0x297A2D39 ^ salt * 0x9E3779B9;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return (h >>> 8 & 0xFFFF) / 65535.0F;
    }

    private record Place(HydrologyGraph.RiverReach reach, int at, float drop) {
    }

    /**
     * Lakes the island's streams run through: where a stream is nearly level, and the land all round is high enough to hold the water. (The
     * land of islands has next to no hollows of its own.) The streams are level with the lake where they cross it.
     */
    private static List<HydrologyGraph.LakeBasin> lakes(Heightmap heightmap, List<HydrologyGraph.RiverReach> streams, HydrologyGraph.LakeBasin[] have, int most, long seed) {
        List<Place> places = new ArrayList<>();
        for (HydrologyGraph.RiverReach r : streams) {
            for (int i = 1; i < r.xs.length - 1; i++) {
                float before = r.waterY[Math.max(0, i - 3)], after = r.waterY[Math.min(r.xs.length - 1, i + 3)];
                places.add(new Place(r, i, before - after));
            }
        }
        places.sort((a, b) -> Float.compare(a.drop, b.drop));
        List<HydrologyGraph.LakeBasin> made = new ArrayList<>();
        int[] tries = {TRIES};
        for (Place p : places) {
            if (made.size() >= most || tries[0] <= 0) {
                break;
            }
            float x = p.reach.xs[p.at], z = p.reach.zs[p.at];
            boolean near = false;
            for (HydrologyGraph.LakeBasin l : made) {
                near |= Math.hypot(l.cellXs[0] - x, l.cellZs[0] - z) < APART;
            }
            for (HydrologyGraph.LakeBasin l : have) {
                near |= Ground.covers(l, x, z, APART);
            }
            for (int size = 0; !near && size < 3; size++) {
                float radius = (SMALLEST + (LARGEST - SMALLEST) * hash(x, z, 5)) * (1.0F - 0.28F * size);
                HydrologyGraph.LakeBasin lake = radius < 0.8F * SMALLEST ? null : lake(heightmap, streams, p, x, z, radius, tries);
                if (lake != null) {
                    made.add(lake);
                    break;
                }
            }
        }
        return made;
    }

    private static HydrologyGraph.LakeBasin lake(Heightmap heightmap, List<HydrologyGraph.RiverReach> streams, Place p, float x, float z, float radius, int[] tries) {
        float unit = heightmap.levels().unit, shallow = heightmap.controlPoints().shallowOcean;
        // a few round pieces that overlap: no lake is a circle
        int pieces = 3 + (int) (2.9F * hash(x, z, 7));
        float[] xs = new float[pieces], zs = new float[pieces], deep = new float[pieces];
        float turn = 6.2831855F * hash(x, z, 11);
        for (int k = 0; k < pieces; k++) {
            float far = k == 0 ? 0.0F : radius * (0.55F + 0.5F * hash(x, z, 13 + k)), way = turn + k * 2.2F + hash(x, z, 31 + k);
            xs[k] = x + far * (float) Math.cos(way);
            zs[k] = z + far * (float) Math.sin(way);
            deep[k] = 4.0F * unit;
        }
        HydrologyGraph.LakeBasin shape = new HydrologyGraph.LakeBasin(900_000 + (Math.round(x) * 31 + Math.round(z) & 0xFFFF), 0.0F, false, radius, xs, zs, deep);
        // level with the stream where it leaves
        int out = p.at;
        while (out < p.reach.xs.length && Ground.covers(shape, p.reach.xs[out], p.reach.zs[out], 2.0F)) {
            out++;
        }
        if (out >= p.reach.xs.length) {
            return null;
        }
        float water = p.reach.waterY[out];
        if (water < heightmap.levels().water + 2.0F * unit) {
            return null;
        }
        for (HydrologyGraph.RiverReach r : streams) {
            for (int i = 0; i < r.xs.length; i++) {
                if (Ground.covers(shape, r.xs[i], r.zs[i], 0.0F) && (r.waterY[i] < water - 0.01F * unit || r.waterY[i] > water + 4.0F * unit)) {
                    return null;
                }
            }
        }
        tries[0]--;
        // the land round it holds the water, but for where the stream leaves, and no high bank has to be cut
        Cell cell = new Cell();
        float high = 0.0F;
        int asked = 0;
        for (int k = 0; k < pieces; k++) {
            for (int a = 0; a < 14; a++) {
                float px = xs[k] + 1.3F * radius * (float) Math.cos(a * 0.4488F), pz = zs[k] + 1.3F * radius * (float) Math.sin(a * 0.4488F);
                if (Ground.covers(shape, px, pz, 1.0F)) {
                    continue;
                }
                Ground.sample(heightmap, cell.reset(), px, pz, shallow);
                boolean outlet = Math.hypot(px - p.reach.xs[out], pz - p.reach.zs[out]) < 0.5F * radius + 6.0F;
                if (cell.height < water + 0.2F * unit && !outlet || cell.height > water + 14.0F * unit) {
                    return null;
                }
                high += cell.height - water;
                asked++;
            }
        }
        if (asked == 0 || high / asked > 7.0F * unit) {
            return null;
        }
        for (HydrologyGraph.RiverReach r : streams) {
            for (int i = 0; i < r.xs.length; i++) {
                if (Ground.covers(shape, r.xs[i], r.zs[i], 0.0F)) {
                    r.waterY[i] = water;
                }
            }
        }
        return new HydrologyGraph.LakeBasin(shape.id, water, false, radius, xs, zs, deep);
    }

    private static boolean on(Set<Long> land, float x, float z) {
        int px = Math.round(x / STEP), pz = Math.round(z / STEP);
        for (int i = 0; i < 9; i++) {
            if (land.contains(PosUtil.pack(px + i % 3 - 1, pz + i / 3 - 1))) {
                return true;
            }
        }
        return false;
    }

    /** Every island large enough with land in this continent's sea: all its land, in steps, the same from wherever it is found. */
    private static List<long[]> find(Heightmap heightmap, int x, int z, int reach) {
        Continent continent = heightmap.continent();
        float shallow = heightmap.controlPoints().shallowOcean;
        int n = reach / LOOK, wide = 2 * n + 1;
        boolean[] found = new boolean[wide * wide];
        Ground.each(wide, j -> {
            Cell cell = new Cell();
            for (int i = 0; i < wide; i++) {
                int px = Math.floorDiv(x + (i - n) * LOOK, STEP) * STEP, pz = Math.floorDiv(z + (j - n) * LOOK, STEP) * STEP;
                cell.reset();
                continent.apply(cell, px, pz);
                found[j * wide + i] = cell.continentX == x && cell.continentZ == z && cell.controlPoint <= shallow && !heightmap.sampleHydrologyTerrain(cell.reset(), px, pz, shallow);
            }
        });
        Map<Long, Boolean> known = new LinkedHashMap<>();
        Set<Long> taken = new HashSet<>();
        List<long[]> islands = new ArrayList<>();
        Cell cell = new Cell();
        for (int k = 0; k < found.length; k++) {
            if (!found[k]) {
                continue;
            }
            long first = PosUtil.pack(Math.floorDiv(x + (k % wide - n) * LOOK, STEP), Math.floorDiv(z + (k / wide - n) * LOOK, STEP));
            if (taken.contains(first)) {
                continue;
            }
            List<Long> island = new ArrayList<>();
            ArrayDeque<Long> next = new ArrayDeque<>(List.of(first));
            taken.add(first);
            boolean whole = true;
            while (!next.isEmpty()) {
                long p = next.poll();
                island.add(p);
                if (island.size() > MOST) {
                    whole = false;
                    break;
                }
                for (int d = 0; d < 4; d++) {
                    long q = PosUtil.pack(PosUtil.unpackLeft(p) + (d == 0 ? 1 : d == 1 ? -1 : 0), PosUtil.unpackRight(p) + (d == 2 ? 1 : d == 3 ? -1 : 0));
                    if (!taken.contains(q) && known.computeIfAbsent(q, o -> land(heightmap, cell, o, shallow))) {
                        taken.add(q);
                        next.add(q);
                    }
                }
            }
            if (whole && island.size() >= LEAST) {
                Collections.sort(island);
                islands.add(island.stream().mapToLong(Long::longValue).toArray());
            }
        }
        return islands;
    }

    private static boolean land(Heightmap heightmap, Cell cell, long p, float shallow) {
        float x = PosUtil.unpackLeft(p) * STEP, z = PosUtil.unpackRight(p) * STEP;
        boolean sea = heightmap.sampleHydrologyTerrain(cell.reset(), x, z, shallow);
        return !sea && cell.height > heightmap.levels().water && cell.controlPoint <= shallow;
    }
}
