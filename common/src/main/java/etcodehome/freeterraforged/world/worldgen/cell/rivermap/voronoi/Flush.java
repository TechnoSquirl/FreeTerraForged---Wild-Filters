package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Keeps rivers from standing above the land beside them. Where a bank is lower than the water, the water is lowered to it, and with
 * it everything downstream. Rivers that join come down to the new height over their last stretch.
 */
public final class Flush {
    private Flush() {
    }

    /** How far above the river it joins a river may still stand, at a distance of so many blocks before the junction. */
    public static float eased(float left) {
        return 0.08F * Math.max(0.0F, left - 24.0F) + 0.004F * left * left;
    }

    /** Lowers rivers, their side channels, floodplains and oxbow lakes in place. Returns whether anything was lowered. */
    static boolean level(Heightmap heightmap, HydrologyGraph.RiverReach[] reaches, HydrologyGraph.LakeBasin[] lakes,
                         HydrologyGraph.FloodplainZone[] floors, Levels levels) {
        return level(reaches, floors, levels, reach -> banks(heightmap, reach, lakes, levels));
    }

    /**
     * The same by the banks as they are once every river is carved: the valley of a lower river can cut into the bank of a brook on
     * its side, after the brook's height was set. Only where the water stands more than two blocks above its bank.
     */
    static void levelCarved(Heightmap heightmap, HydrologyGraph graph, VoronoiRiverCarver carver, Levels levels) {
        Set<HydrologyGraph.RiverReach> look = null;
        for (int round = 0; round < 3; round++) {
            Map<HydrologyGraph.RiverReach, float[]> before = new HashMap<>();
            for (HydrologyGraph.RiverReach reach : graph.reaches) {
                before.put(reach, reach.waterY.clone());
            }
            Set<HydrologyGraph.RiverReach> now = look;
            level(graph.reaches, graph.floodplains, levels, reach -> {
                if (now == null || now.contains(reach)) {
                    carvedBanks(heightmap, reach, carver, levels);
                }
            });
            // a river that went down may have taken the bank of another near it: only those are looked at again
            List<HydrologyGraph.RiverReach> moved = new ArrayList<>();
            for (HydrologyGraph.RiverReach reach : graph.reaches) {
                if (!Arrays.equals(before.get(reach), reach.waterY)) {
                    moved.add(reach);
                }
            }
            if (moved.isEmpty()) {
                return;
            }
            look = new HashSet<>();
            for (HydrologyGraph.RiverReach reach : graph.reaches) {
                for (HydrologyGraph.RiverReach other : moved) {
                    if (reach.minX <= other.maxX && reach.maxX >= other.minX && reach.minZ <= other.maxZ && reach.maxZ >= other.minZ) {
                        look.add(reach);
                        break;
                    }
                }
            }
        }
    }

    private static void carvedBanks(Heightmap heightmap, HydrologyGraph.RiverReach r, VoronoiRiverCarver carver, Levels levels) {
        Cell cell = new Cell();
        int n = r.xs.length;
        float since = 100.0F;
        for (int i = 1; i < n - 1; i++) {
            since += (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
            if (since < 4.0F && r.waterY[i - 1] - r.waterY[i + 1] < levels.unit || r.waterY[i] <= levels.water + 2.0F * levels.unit) {
                continue;
            }
            if (r.bowl != null && Math.hypot(r.xs[i] - r.bowl.x(), r.zs[i] - r.bowl.z()) < r.bowl.reach()) {
                // (the cliff of a tall fall is no bank that gave way)
                continue;
            }
            since = 0.0F;
            float dx = r.xs[i + 1] - r.xs[i - 1], dz = r.zs[i + 1] - r.zs[i - 1], len = (float) Math.hypot(dx, dz) + 1.0E-3F;
            for (int side = -1; side <= 1; side += 2) {
                for (float d = 1.0F; d <= r.bedRadius[i] + 8.0F; d++) {
                    float x = Math.round(r.xs[i] - dz / len * side * d), z = Math.round(r.zs[i] + dx / len * side * d);
                    cell.reset();
                    Ground.terrain(heightmap, cell, x, z);
                    carver.apply(cell, x, z);
                    if (cell.terrain.isRiver() || cell.terrain.isLake() || cell.terrain.isWetland() || cell.rock) {
                        continue;
                    }
                    if (r.waterY[i] > cell.height + 2.0F * levels.unit) {
                        r.waterY[i] = Math.max(levels.water, cell.height - 0.3F * levels.unit);
                    }
                    break;
                }
            }
        }
    }

    private static boolean level(HydrologyGraph.RiverReach[] reaches, HydrologyGraph.FloodplainZone[] floors, Levels levels,
                                 Consumer<HydrologyGraph.RiverReach> banks) {
        float unit = levels.unit;
        int n = reaches.length;
        float[][] was = new float[n][];
        for (int k = 0; k < n; k++) {
            was[k] = reaches[k].waterY.clone();
        }
        Ground.each(n, k -> {
            if (!reaches[k].isSecondaryChannel()) {
                banks.accept(reaches[k]);
            }
        });
        Map<Long, List<Integer>> starts = new HashMap<>();
        for (int k = 0; k < n; k++) {
            if (!reaches[k].isSecondaryChannel()) {
                starts.computeIfAbsent(Junctions.at(reaches[k], 0), q -> new ArrayList<>()).add(k);
            }
        }
        boolean more = true;
        for (int round = 0; round < 400 && more; round++) {
            more = false;
            for (int k = 0; k < n; k++) {
                HydrologyGraph.RiverReach r = reaches[k];
                if (r.isSecondaryChannel()) {
                    continue;
                }
                for (int i = 1; i < r.xs.length; i++) {
                    r.waterY[i] = Math.min(r.waterY[i], r.waterY[i - 1]);
                }
                int e = r.xs.length - 1;
                for (int q : starts.getOrDefault(Junctions.at(r, e), List.of())) {
                    HydrologyGraph.RiverReach on = reaches[q];
                    if (q == k) {
                        continue;
                    }
                    if (on.waterY[0] > r.waterY[e] + 1.0E-6F) {
                        on.waterY[0] = r.waterY[e];
                        more = true;
                    } else if (on.waterY[0] < r.waterY[e] - 1.0E-6F) {
                        // down to the river it joins over its last stretch, not in one step at the end
                        float left = 0.0F;
                        for (int i = e; i >= 0; i--) {
                            r.waterY[i] = Math.min(r.waterY[i], on.waterY[0] + eased(left) * unit);
                            left += i > 0 ? (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]) : 0.0F;
                        }
                        more = true;
                    }
                }
            }
        }
        boolean any = false;
        Map<Long, List<float[]>> moved = new HashMap<>();
        for (int k = 0; k < n; k++) {
            HydrologyGraph.RiverReach r = reaches[k];
            for (int i = 0; i < r.xs.length && !r.isSecondaryChannel(); i++) {
                float down = was[k][i] - r.waterY[i];
                any |= down > 0.3F * unit;
                moved.computeIfAbsent(cell(r.xs[i], r.zs[i], 0, 0), q -> new ArrayList<>()).add(new float[] {r.xs[i], r.zs[i], down});
            }
        }
        if (!any) {
            return false;
        }
        for (HydrologyGraph.RiverReach r : reaches) {
            if (r.isSecondaryChannel()) {
                lower(r.xs, r.zs, r.waterY, moved, levels.water);
                banks.accept(r);
                for (int i = 1; i < r.xs.length; i++) {
                    r.waterY[i] = Math.min(r.waterY[i], r.waterY[i - 1]);
                }
            }
        }
        for (HydrologyGraph.FloodplainZone floor : floors) {
            lower(floor.xs, floor.zs, floor.waterY, moved, levels.water);
            for (int o = 0; o < floor.oxbows.length; o++) {
                HydrologyGraph.OxbowLake bow = floor.oxbows[o];
                int mid = bow.xs.length / 2;
                float[] water = {bow.waterY};
                lower(new float[] {bow.xs[mid]}, new float[] {bow.zs[mid]}, water, moved, levels.water);
                if (water[0] < bow.waterY) {
                    floor.oxbows[o] = new HydrologyGraph.OxbowLake(bow.xs, bow.zs, water[0], bow.bedRadius, bow.bedDepth);
                }
            }
        }
        return true;
    }

    private static long cell(float x, float z, int dx, int dz) {
        return (long) (Math.floorDiv((int) x, 64) + dx) << 32 ^ Math.floorDiv((int) z, 64) + dz & 0xFFFFFFFFL;
    }

    /** Lowers water beside a river by as much as the river itself was lowered. */
    private static void lower(float[] xs, float[] zs, float[] water, Map<Long, List<float[]>> moved, float sea) {
        for (int i = 0; i < water.length && i < xs.length; i++) {
            float best = 100.0F * 100.0F, down = 0.0F;
            for (int c = 0; c < 25; c++) {
                for (float[] m : moved.getOrDefault(cell(xs[i], zs[i], c % 5 - 2, c / 5 - 2), List.of())) {
                    float d = (m[0] - xs[i]) * (m[0] - xs[i]) + (m[1] - zs[i]) * (m[1] - zs[i]);
                    if (d < best) {
                        best = d;
                        down = m[2];
                    }
                }
            }
            water[i] = Math.max(Math.min(sea, water[i]), water[i] - down);
        }
    }

    /** Lowers a river to the lower of its two banks wherever it stands above it. */
    private static void banks(Heightmap heightmap, HydrologyGraph.RiverReach r, HydrologyGraph.LakeBasin[] lakes, Levels levels) {
        Cell probe = new Cell();
        float shallow = heightmap.controlPoints().shallowOcean, unit = levels.unit;
        List<HydrologyGraph.LakeBasin> near = new ArrayList<>();
        for (HydrologyGraph.LakeBasin lake : lakes) {
            if (lake.maxX > r.minX - 40.0F && lake.minX < r.maxX + 40.0F && lake.maxZ > r.minZ - 40.0F && lake.minZ < r.maxZ + 40.0F) {
                near.add(lake);
            }
        }
        int n = r.xs.length;
        for (int i = 0; i < n; i++) {
            if (r.waterY[i] <= levels.water || water(near, r.xs[i], r.zs[i]) >= 0.0F) {
                continue;
            }
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            float dx = r.xs[b] - r.xs[a], dz = r.zs[b] - r.zs[a], len = (float) Math.hypot(dx, dz) + 1.0E-3F, low = Float.MAX_VALUE;
            for (int q = -2; q <= 2; q++) {
                float side = q == 0 ? 0.0F : Math.signum(q) * (r.bedRadius[i] + (Math.abs(q) == 1 ? 2.0F : 5.0F));
                float x = r.xs[i] - dz / len * side, z = r.zs[i] + dx / len * side;
                probe.reset();
                Ground.sample(heightmap, probe, x, z, shallow);
                // (a bank that is a lake's water stands as high as that)
                low = Math.min(low, Math.max(probe.height, water(near, x, z)));
            }
            if (r.waterY[i] > low - 0.3F * unit) {
                r.waterY[i] = Math.max(levels.water, low - unit);
            }
        }
    }

    private static float water(List<HydrologyGraph.LakeBasin> lakes, float x, float z) {
        for (HydrologyGraph.LakeBasin lake : lakes) {
            if (Ground.covers(lake, x, z, 0.0F)) {
                return lake.waterY;
            }
        }
        return -1.0F;
    }
}
