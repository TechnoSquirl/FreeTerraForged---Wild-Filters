package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.OpenSea;

/** Where rivers end and begin: ends that lie a little short of water, and the outlets of lakes. */
final class Mouths {
    private static final float STEP = 8.0F;

    private Mouths() {
    }

    private static long key(float x, float z) {
        return (long) Math.round(x * 2.0F) << 32 ^ Math.round(z * 2.0F) & 0xFFFFFFFFL;
    }

    /** Carries rivers whose end lies a little short on into the river beside it, or out into the open sea. */
    static HydrologyGraph.RiverReach[] extend(Heightmap heightmap, OpenSea sea, HydrologyGraph.RiverReach[] reaches, HydrologyGraph.LakeBasin[] lakes, Levels levels) {
        Set<Long> starts = new HashSet<>();
        for (HydrologyGraph.RiverReach r : reaches) {
            starts.add(key(r.xs[0], r.zs[0]));
        }
        HydrologyGraph.RiverReach[] out = reaches.clone();
        Ground.each(reaches.length, i -> {
            HydrologyGraph.RiverReach r = reaches[i];
            int e = r.xs.length - 1;
            if (e < 3 || starts.contains(key(r.xs[e], r.zs[e]))) {
                return;
            }
            for (HydrologyGraph.LakeBasin lake : lakes) {
                if (Ground.covers(lake, r.xs[e], r.zs[e], 4.0F)) {
                    return;
                }
            }
            HydrologyGraph.RiverReach joined = join(r, reaches, levels.unit);
            out[i] = joined != null ? joined : toSea(heightmap, sea, r, levels);
        });
        return out;
    }

    /**
     * Starts every outlet in its lake's water. A lake often comes out smaller than planned; its outlet then started on dry land beside
     * the shore. It now starts at the point of the water nearest to it.
     */
    static void startOutletsInLakes(Heightmap heightmap, HydrologyGraph.RiverReach[] reaches, HydrologyGraph.LakeBasin[] lakes, Levels levels) {
        Set<Long> ends = new HashSet<>();
        for (HydrologyGraph.RiverReach r : reaches) {
            ends.add(key(r.xs[r.xs.length - 1], r.zs[r.xs.length - 1]));
        }
        Ground.each(reaches.length, k -> {
            HydrologyGraph.RiverReach r = reaches[k];
            int n = r.xs.length;
            if (r.isSecondaryChannel() || n < 12 || ends.contains(key(r.xs[0], r.zs[0]))) {
                return;
            }
            for (HydrologyGraph.LakeBasin lake : lakes) {
                if (lake.waterY > levels.water + levels.unit && Ground.covers(lake, r.xs[0], r.zs[0], 60.0F)) {
                    HydrologyGraph.RiverReach made = outlet(heightmap, r, lake, levels);
                    if (made != null) {
                        reaches[k] = made;
                    }
                    return;
                }
            }
        });
    }

    private static HydrologyGraph.RiverReach outlet(Heightmap heightmap, HydrologyGraph.RiverReach r, HydrologyGraph.LakeBasin lake, Levels levels) {
        float shallow = heightmap.controlPoints().shallowOcean, deep = lake.waterY - 2.0F * levels.unit;
        Cell probe = new Cell();
        int n = r.xs.length, reach = 80, w = 2 * reach / 4 + 1;
        // the lake's water round its first stretch, a point every four blocks
        Map<Long, Boolean> known = new HashMap<>();
        BiPredicate<Integer, Integer> water = (x, z) -> known.computeIfAbsent((long) x << 32 ^ z & 0xFFFFFFFFL, q -> {
            if (!Ground.covers(lake, 4.0F * x, 4.0F * z, 0.0F)) {
                return false;
            }
            probe.reset();
            return !Ground.sample(heightmap, probe, 4.0F * x, 4.0F * z, shallow) && probe.height < deep;
        });
        float best = Float.MAX_VALUE, way = 0.0F, bx = 0.0F, bz = 0.0F;
        int from = -1;
        for (int i = 0; i < n - 8 && way < 320.0F; i++) {
            way += i > 0 ? (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]) : 0.0F;
            int cx = Math.round(r.xs[i] / 4.0F), cz = Math.round(r.zs[i] / 4.0F);
            for (int j = 0; j < w * w; j++) {
                int x = cx + j % w - w / 2, z = cz + j / w - w / 2;
                float d = (float) Math.hypot(4.0F * x - r.xs[i], 4.0F * z - r.zs[i]);
                // (as near further on counts for more: what lies before that only runs along the shore)
                if (d < reach && d - 0.06F * way < best && water.test(x, z)) {
                    best = d - 0.06F * way;
                    from = i;
                    bx = 4.0F * x;
                    bz = 4.0F * z;
                }
            }
        }
        if (from < 0) {
            return null;
        }
        float dx = r.xs[from] - bx, dz = r.zs[from] - bz, d = (float) Math.hypot(dx, dz);
        if (d < 3.0F) {
            return from == 0 ? null : Junctions.part(r, from, n);
        }
        // out of the lake and round into its course, in a bend
        int on = Math.min(n - 4, from + Math.max(2, Math.round(d / 12.0F))), more = Math.max(3, Math.round((float) Math.hypot(r.xs[on] - bx, r.zs[on] - bz) / 5.0F));
        float tx = r.xs[on + 1] - r.xs[on - 1], tz = r.zs[on + 1] - r.zs[on - 1], len = (float) Math.hypot(tx, tz) + 1.0E-3F, hand = 0.45F * (float) Math.hypot(r.xs[on] - bx, r.zs[on] - bz);
        float mx = r.xs[on] - tx / len * hand, mz = r.zs[on] - tz / len * hand;
        HydrologyGraph.RiverReach rest = Junctions.part(r, on, n);
        int all = more + rest.xs.length;
        float[][] now = {new float[all], new float[all]}, old = {rest.waterY, rest.terrainY, rest.discharge, rest.bedRadius, rest.bedDepth, rest.bankWidth, rest.vertexInfluence}, f = new float[old.length][];
        for (int i = 0; i < all; i++) {
            float t = i / (float) more, o = 1.0F - t;
            now[0][i] = i < more ? o * o * bx + 2.0F * o * t * mx + t * t * r.xs[on] : rest.xs[i - more];
            now[1][i] = i < more ? o * o * bz + 2.0F * o * t * mz + t * t * r.zs[on] : rest.zs[i - more];
        }
        for (int q = 0; q < old.length; q++) {
            if (old[q] != null) {
                f[q] = new float[all];
                Arrays.fill(f[q], 0, more, old[q][0]);
                System.arraycopy(old[q], 0, f[q], more, rest.xs.length);
            }
        }
        return new HydrologyGraph.RiverReach(r.id, r.strahlerOrder, r.endorheic, r.distributary, r.floodplainBraid, now[0], now[1], f[0], f[1], f[2], f[3], f[4], f[5], f[6], r.maxInfluenceRadius);
    }

    /** On to the middle of a river close by whose water is no higher, or null where there is none. */
    private static HydrologyGraph.RiverReach join(HydrologyGraph.RiverReach r, HydrologyGraph.RiverReach[] reaches, float unit) {
        int e = r.xs.length - 1;
        float x = r.xs[e], z = r.zs[e], dx = x - r.xs[e - 2], dz = z - r.zs[e - 2], best = 32.0F, tx = 0.0F, tz = 0.0F;
        boolean found = false;
        for (HydrologyGraph.RiverReach o : reaches) {
            if (o == r || o.isSecondaryChannel() || x < o.minX - 32.0F || x > o.maxX + 32.0F || z < o.minZ - 32.0F || z > o.maxZ + 32.0F) {
                continue;
            }
            for (int i = 1; i < o.xs.length; i++) {
                float ox = o.xs[i] - x, oz = o.zs[i] - z, d = (float) Math.sqrt(ox * ox + oz * oz);
                // (not back up the way it came, nor into water that stands higher)
                if (d < best && ox * dx + oz * dz >= -0.2F * d * (float) Math.sqrt(dx * dx + dz * dz) && o.waterY[i] <= r.waterY[e] + 0.3F * unit) {
                    best = d;
                    tx = o.xs[i];
                    tz = o.zs[i];
                    found = true;
                }
            }
        }
        if (!found || best < 0.5F) {
            return found ? r : null;
        }
        int more = Math.max(1, Math.round(best / STEP));
        float[] xs = Arrays.copyOf(r.xs, e + 1 + more), zs = Arrays.copyOf(r.zs, e + 1 + more);
        for (int i = 1; i <= more; i++) {
            xs[e + i] = x + (tx - x) * i / more;
            zs[e + i] = z + (tz - z) * i / more;
        }
        return longer(r, xs, zs);
    }

    private static HydrologyGraph.RiverReach toSea(Heightmap heightmap, OpenSea sea, HydrologyGraph.RiverReach r, Levels levels) {
        int n = r.xs.length;
        if (r.waterY[n - 1] > levels.water + 0.6F * levels.unit) {
            return r;
        }
        float shallow = heightmap.controlPoints().shallowOcean;
        int from = Math.max(0, n - 6), more = 0;
        double way = Math.atan2(r.zs[n - 1] - r.zs[from], r.xs[n - 1] - r.xs[from]), turn = 0.0, least = Double.MAX_VALUE;
        Cell probe = new Cell();
        for (double a : new double[] {0.0, 0.35, -0.35, 0.7, -0.7, 1.1, -1.1, 1.5, -1.5}) {
            float x = r.xs[n - 1], z = r.zs[n - 1];
            int open = 0, i = 0;
            double b = way;
            for (; i < 32 && open < 2; i++) {
                b += i < 4 ? a / 4.0 : 0.0;
                x += (float) (Math.cos(b) * STEP);
                z += (float) (Math.sin(b) * STEP);
                probe.reset();
                heightmap.sampleHydrologyTerrain(probe, x, z, shallow);
                if (probe.height > levels.water + 6.0F * levels.unit) {
                    break;
                }
                open = probe.height < levels.water - levels.unit && sea.at(x, z) ? open + 1 : 0;
            }
            if (open >= 2 && i + Math.abs(a) * 6.0 < least) {
                least = i + Math.abs(a) * 6.0;
                more = i;
                turn = a;
            }
        }
        if (more == 0) {
            return r;
        }
        float[] xs = Arrays.copyOf(r.xs, n + more), zs = Arrays.copyOf(r.zs, n + more);
        double b = way;
        for (int i = 0; i < more; i++) {
            b += i < 4 ? turn / 4.0 : 0.0;
            xs[n + i] = xs[n + i - 1] + (float) (Math.cos(b) * STEP);
            zs[n + i] = zs[n + i - 1] + (float) (Math.sin(b) * STEP);
        }
        return longer(r, xs, zs);
    }

    /** The same river with more points at its end, where all else stays as it was at the last. */
    private static HydrologyGraph.RiverReach longer(HydrologyGraph.RiverReach r, float[] xs, float[] zs) {
        int n = r.xs.length, all = xs.length;
        float[][] f = {r.waterY, r.terrainY, r.discharge, r.bedRadius, r.bedDepth, r.bankWidth, r.vertexInfluence};
        for (int k = 0; k < f.length; k++) {
            if (f[k] != null) {
                f[k] = Arrays.copyOf(f[k], all);
                Arrays.fill(f[k], n, all, f[k][n - 1]);
            }
        }
        return new HydrologyGraph.RiverReach(r.id, r.strahlerOrder, r.endorheic, r.distributary, r.floodplainBraid, xs, zs, f[0], f[1], f[2], f[3], f[4], f[5], f[6], r.maxInfluenceRadius);
    }
}
