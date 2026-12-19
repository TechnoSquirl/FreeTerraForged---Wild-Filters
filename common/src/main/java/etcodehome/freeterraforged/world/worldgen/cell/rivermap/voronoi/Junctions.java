package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;

/**
 * Where rivers join. The planner lets two rivers meet in one point at whatever angle they come, often head on. Here the smaller one
 * is turned downstream before it arrives: the junction moves a little down the larger river, which runs through it without a
 * corner, and the smaller one swings in beside it.
 */
final class Junctions {
    /** Where there is no room for that: how much further or less far down they meet, at what angle, and how much of the room between them counts. */
    private static final double[][] TRIES = {{1.0, 24.0, 1.0}, {0.5, 24.0, 1.0}, {1.8, 24.0, 1.0}, {0.0, 30.0, 1.0}, {1.0, 40.0, 0.6}, {0.4, 40.0, 0.6}, {2.6, 40.0, 0.6}, {1.0, 48.0, 0.25}, {0.4, 48.0, 0.25}, {1.8, 48.0, 0.25}, {0.0, 50.0, 0.0}, {0.7, 50.0, 0.0}, {1.6, 50.0, 0.0}};
    private static final float STEP = 9.0F;

    private Junctions() {
    }

    /** Turns all that meet in one point; the courses only, their water is fitted to the land afterwards. */
    static void ease(HydrologyGraph.RiverReach[] reaches, List<HydrologyGraph.LakeBasin> lakes) {
        // (turning one can spoil the next where there is but a short stretch between them: those still sharp are gone over again)
        for (int pass = 0; pass < 4; pass++) {
            ease(reaches, lakes, pass > 0);
        }
    }

    /** The same for what is still sharp after the rivers have been fitted to the land; water that has moved is fitted to the ground there, only ever lower. */
    static void settle(Heightmap heightmap, HydrologyGraph.RiverReach[] reaches, List<HydrologyGraph.LakeBasin> lakes, float unit) {
        HydrologyGraph.RiverReach[] before = reaches.clone();
        for (int pass = 0; pass < 4; pass++) {
            ease(reaches, lakes, true);
        }
        float shallow = heightmap.controlPoints().shallowOcean, sea = heightmap.levels().water;
        Cell probe = new Cell();
        for (int k = 0; k < reaches.length; k++) {
            HydrologyGraph.RiverReach r = reaches[k];
            if (r == before[k] || r.isSecondaryChannel()) {
                continue;
            }
            Set<Long> were = new HashSet<>();
            for (int i = 0; i < before[k].xs.length; i++) {
                were.add(at(before[k], i));
            }
            int n = r.xs.length;
            for (int i = 0; i < n; i++) {
                if (were.contains(at(r, i)) || lakeAt(lakes, r.xs[i], r.zs[i], 2.0F) >= 0) {
                    continue;
                }
                int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
                float dx = r.xs[b] - r.xs[a], dz = r.zs[b] - r.zs[a], len = (float) Math.hypot(dx, dz) + 1.0E-3F, side = r.bedRadius[i] + 2.0F, low = Float.MAX_VALUE;
                for (int q = -1; q <= 1; q++) {
                    probe.reset();
                    Ground.sample(heightmap, probe, r.xs[i] - dz / len * side * q, r.zs[i] + dx / len * side * q, shallow);
                    low = Math.min(low, probe.height);
                }
                r.waterY[i] = Math.max(sea, Math.min(r.waterY[i], low - 1.2F * unit));
            }
        }
        // downstream no water lies higher than what runs into it
        Map<Long, List<Integer>> starts = new HashMap<>();
        for (int k = 0; k < reaches.length; k++) {
            if (!reaches[k].isSecondaryChannel()) {
                starts.computeIfAbsent(at(reaches[k], 0), q -> new ArrayList<>()).add(k);
            }
        }
        boolean more = true;
        for (int round = 0; round < 400 && more; round++) {
            more = false;
            for (HydrologyGraph.RiverReach r : reaches) {
                for (int i = 1; i < r.xs.length; i++) {
                    if (r.waterY[i] > r.waterY[i - 1]) {
                        r.waterY[i] = r.waterY[i - 1];
                        more = true;
                    }
                }
                if (!r.isSecondaryChannel()) {
                    int e = r.xs.length - 1;
                    for (int k : starts.getOrDefault(at(r, e), List.of())) {
                        if (reaches[k].waterY[0] > r.waterY[e]) {
                            reaches[k].waterY[0] = r.waterY[e];
                            more = true;
                        }
                    }
                }
            }
        }
    }

    private static void ease(HydrologyGraph.RiverReach[] reaches, List<HydrologyGraph.LakeBasin> lakes, boolean sharp) {
        Map<Long, Integer> starts = new HashMap<>();
        Map<Long, List<Integer>> ends = new LinkedHashMap<>();
        for (int k = 0; k < reaches.length; k++) {
            HydrologyGraph.RiverReach r = reaches[k] = dense(reaches[k]);
            if (r.isSecondaryChannel() || r.xs.length < 3) {
                continue;
            }
            starts.put(at(r, 0), k);
            ends.computeIfAbsent(at(r, r.xs.length - 1), q -> new ArrayList<>()).add(k);
        }
        for (Map.Entry<Long, List<Integer>> meeting : ends.entrySet()) {
            List<Integer> in = meeting.getValue();
            Integer next = starts.get(meeting.getKey());
            if (next == null || in.size() < 2 || in.contains(next)) {
                continue;
            }
            if (sharp) {
                double[] on = way(reaches[next], 0, 1, 18.0F);
                boolean any = false;
                for (int k : in) {
                    double[] d = way(reaches[k], reaches[k].xs.length - 1, -1, 18.0F);
                    any |= -d[0] * on[0] - d[1] * on[1] < 0.57;
                }
                if (!any) {
                    continue;
                }
            }
            HydrologyGraph.RiverReach out = reaches[next];
            if (lakeAt(lakes, out.xs[0], out.zs[0], 12.0F) >= 0) {
                continue;
            }
            int main = in.get(0);
            for (int k : in) {
                HydrologyGraph.RiverReach a = reaches[k], b = reaches[main];
                float wa = a.bedRadius[a.xs.length - 1], wb = b.bedRadius[b.xs.length - 1];
                if (wa > wb || wa == wb && a.discharge[a.xs.length - 2] > b.discharge[b.xs.length - 2]) {
                    main = k;
                }
            }
            // rivers that came through one lake leave it as one: the others end in it, on the way of the greatest
            boolean one = false;
            for (int k : in) {
                int[] left = k == main ? null : through(reaches[k], reaches[main], lakes);
                if (left != null) {
                    reaches[k] = spliced(reaches[k], left[0], reaches[main], left[1]);
                    one = true;
                }
            }
            if (one) {
                continue;
            }
            // (the greater one first of all: its own corner there stayed, and looked like a T whatever the other did)
            double[] into = way(reaches[main], reaches[main].xs.length - 1, -1, 40.0F), away = way(out, 0, 1, 40.0F);
            if (into[0] * away[0] + into[1] * away[1] > -0.9) {
                HydrologyGraph.RiverReach eased = corner(reaches, in, main, out, 5.0F * out.bedRadius[0] + 30.0F, lakes);
                if (eased != null) {
                    reaches[next] = out = eased;
                }
            }
            // the further round the other has to turn, the further down they meet
            double[] down = way(out, 0, 1, 50.0F);
            double turn = 0.0;
            for (int k : in) {
                if (k != main) {
                    double[] d = way(reaches[k], reaches[k].xs.length - 1, -1, 50.0F);
                    turn = Math.max(turn, 0.5 + 0.5 * (d[0] * down[0] + d[1] * down[1]));
                }
            }
            float wide = out.bedRadius[0];
            HydrologyGraph.RiverReach[] turned = null;
            HydrologyGraph.RiverReach after = null;
            boolean good = false;
            for (double[] how : TRIES) {
            float shift = (float) (how[0] * Math.clamp(6.0F * wide, 30.0F, 90.0F) * Math.min(1.0, 0.25 + 1.5 * turn));
            int at = 0;
            float gone = 0.0F;
            while (at < out.xs.length - 5 && gone < shift) {
                at++;
                gone += length(out, at);
                if (lakeAt(lakes, out.xs[at], out.zs[at], 12.0F) >= 0) {
                    at--;
                    break;
                }
            }
            HydrologyGraph.RiverReach trunk = reaches[main], rest = out;
            int corner = trunk.xs.length - 1;
            if (at > 0) {
                trunk = joined(trunk, out, at);
                rest = part(out, at, out.xs.length);
            } else {
                trunk = part(trunk, 0, corner + 1);
            }
            // (a river that meets a lake on the way, or that the turned one would cross, stays as it was)
            round(trunk, corner, 3.0F * wide + 20.0F, lakes);
            turned = new HydrologyGraph.RiverReach[in.size()];
            good = true;
            for (int i = 0; i < turned.length && good; i++) {
                if (in.get(i) != main) {
                    turned[i] = beside(reaches[in.get(i)], trunk, rest, lakes, Math.toRadians(how[1]), how[2]);
                    good = turned[i] != null;
                }
            }
            if (good) {
                turned[in.indexOf(main)] = trunk;
                after = rest;
                break;
            }
            }
            if (!good) {
                // no room to turn the other: the greater one still goes through the place in a bend, and the others run on to it
                after = corner(reaches, in, main, out, 5.0F * wide + 30.0F, lakes);
                if (after != null) {
                    reaches[next] = after;
                }
                continue;
            }
            for (int i = 0; i < turned.length; i++) {
                reaches[in.get(i)] = turned[i];
            }
            reaches[next] = after;
        }
    }

    /** Takes the corner out of two courses, one the other's end: the second is returned, the first and those that join there are put back. */
    private static HydrologyGraph.RiverReach corner(HydrologyGraph.RiverReach[] reaches, List<Integer> in, int main, HydrologyGraph.RiverReach out, float wide, List<HydrologyGraph.LakeBasin> lakes) {
        HydrologyGraph.RiverReach one = reaches[main];
        int n = one.xs.length, to = 0;
        for (float way = 0.0F; to < out.xs.length - 2 && way < wide; ) {
            way += length(out, ++to);
        }
        if (to < 2 || n < 4) {
            return null;
        }
        HydrologyGraph.RiverReach all = joined(one, out, to);
        float back = 0.0F;
        for (int i = n - 1; i >= 0 && back < wide + 12.0F; i--) {
            if (lakeAt(lakes, all.xs[i], all.zs[i], 12.0F) >= 0) {
                return null;
            }
            back += i > 0 ? length(all, i) : 0.0F;
        }
        for (int i = n; i < all.xs.length; i++) {
            if (lakeAt(lakes, all.xs[i], all.zs[i], 12.0F) >= 0) {
                return null;
            }
        }
        for (int k : in) {
            HydrologyGraph.RiverReach r = reaches[k];
            for (int i = Math.max(0, r.xs.length - 9); k != main && i < r.xs.length; i++) {
                if (lakeAt(lakes, r.xs[i], r.zs[i], 12.0F) >= 0) {
                    return null;
                }
            }
        }
        for (int again = 0; again < 4; again++) {
            round(all, n - 1, wide, lakes);
        }
        float mx = all.xs[n - 1] - out.xs[0], mz = all.zs[n - 1] - out.zs[0];
        for (int k : in) {
            if (k == main) {
                continue;
            }
            HydrologyGraph.RiverReach r = part(reaches[k], 0, reaches[k].xs.length);
            int e = r.xs.length - 1;
            for (int i = Math.max(1, e - 8); i <= e; i++) {
                float t = Math.min(1.0F, 1.0F - (e - i) / 9.0F);
                r.xs[i] += mx * t;
                r.zs[i] += mz * t;
            }
            r.xs[e] = all.xs[n - 1];
            r.zs[e] = all.zs[n - 1];
            reaches[k] = part(r, 0, e + 1);
        }
        reaches[main] = part(all, 0, n);
        HydrologyGraph.RiverReach after = part(out, 0, out.xs.length);
        for (int i = 0; i <= to; i++) {
            after.xs[i] = all.xs[n - 1 + i];
            after.zs[i] = all.zs[n - 1 + i];
        }
        return part(after, 0, after.xs.length);
    }

    /** Lays the last of a river anew, so that it swings round and runs into the trunk's last point nearly along with it. */
    private static HydrologyGraph.RiverReach beside(HydrologyGraph.RiverReach r, HydrologyGraph.RiverReach trunk, HydrologyGraph.RiverReach rest, List<HydrologyGraph.LakeBasin> lakes, double beside, double room) {
        int e = trunk.xs.length - 1;
        float x = trunk.xs[e], z = trunk.zs[e], wide = trunk.bedRadius[e];
        double[] up = way(trunk, e, -1, 24.0F), on = way(rest, 0, 1, 24.0F);
        double dx = on[0] - up[0], dz = on[1] - up[1], dl = Math.hypot(dx, dz);
        if (dl < 0.3) {
            return null;
        }
        dx /= dl;
        dz /= dl;
        float all = 0.0F;
        for (int i = 1; i < r.xs.length; i++) {
            all += length(r, i);
        }
        for (float from : new float[] {Math.clamp(60.0F + 5.0F * wide, 70.0F, 150.0F), 50.0F, 110.0F, 200.0F, 30.0F, 20.0F}) {
            int a = r.xs.length - 1;
            float way = 0.0F;
            while (a > 1 && way < Math.min(from, 0.6F * all)) {
                way += length(r, a);
                a--;
            }
            if (lakeAt(lakes, r.xs[a], r.zs[a], 8.0F) >= 0) {
                continue;
            }
            float ax = r.xs[a], az = r.zs[a];
            double[] t = way(r, a, -1, 24.0F);
            double side = dx * (az - z) - dz * (ax - x) >= 0.0 ? 1.0 : -1.0, apart = Math.hypot(x - ax, z - az);
            if (apart < 12.0) {
                continue;
            }
            // it comes in from its own side, so many degrees across the other's way
            double ex = dx * Math.cos(beside) + dz * side * Math.sin(beside), ez = dz * Math.cos(beside) - dx * side * Math.sin(beside);
            double hand = 0.42 * apart, bx = ax - t[0] * hand, bz = az - t[1] * hand, cx = x - ex * hand, cz = z - ez * hand;
            int n = Math.max(4, (int) Math.ceil(1.15 * apart / STEP));
            float[] px = new float[n + 1], pz = new float[n + 1];
            boolean clear = true;
            for (int i = 0; i <= n; i++) {
                double s = i / (double) n, q = 1.0 - s;
                px[i] = (float) (q * q * q * ax + 3 * q * q * s * bx + 3 * q * s * s * cx + s * s * s * x);
                pz[i] = (float) (q * q * q * az + 3 * q * q * s * bz + 3 * q * s * s * cz + s * s * s * z);
                double left = Math.hypot(px[i] - x, pz[i] - z);
                if (left > 14.0 + 2.6 * wide) {
                    clear &= off(trunk, px[i], pz[i]) > room * (wide + r.bedRadius[r.xs.length - 1] + 1.0) && off(rest, px[i], pz[i]) > room * (wide + r.bedRadius[r.xs.length - 1] + 1.0);
                }
                clear &= i == 0 || i == n || (px[i] - px[i - 1]) * t[0] + (pz[i] - pz[i - 1]) * t[1] < 8.0 + (room < 0.5 ? 60.0 : 4.0 * (1.0 - room));
            }
            if (!clear) {
                continue;
            }
            px[n] = x;
            pz[n] = z;
            int last = r.xs.length - 1;
            float[][] old = {r.waterY, r.terrainY, r.discharge, r.bedRadius, r.bedDepth, r.bankWidth, r.vertexInfluence}, now = new float[old.length][];
            for (int f = 0; f < old.length; f++) {
                if (old[f] == null) {
                    continue;
                }
                now[f] = Arrays.copyOf(old[f], a + n + 1);
                for (int i = 1; i <= n; i++) {
                    float at = a + (last - a) * i / (float) n;
                    int k = Math.min(last - 1, (int) at);
                    now[f][a + i] = old[f][k] + (old[f][k + 1] - old[f][k]) * (at - k);
                }
            }
            float[] xs = Arrays.copyOf(r.xs, a + n + 1), zs = Arrays.copyOf(r.zs, a + n + 1);
            System.arraycopy(px, 1, xs, a + 1, n);
            System.arraycopy(pz, 1, zs, a + 1, n);
            return made(r, xs, zs, now);
        }
        return null;
    }

    /** Takes the corner out of a course: so far to both sides of a point, its ends stay. */
    private static void round(HydrologyGraph.RiverReach r, int corner, float wide, List<HydrologyGraph.LakeBasin> lakes) {
        int a = corner, b = corner, end = r.xs.length - 1;
        for (float way = 0.0F; a > 1 && way < wide; a--) {
            way += length(r, a);
        }
        for (float way = 0.0F; b < end && way < wide; ) {
            way += length(r, ++b);
        }
        for (int pass = 0; pass < 10; pass++) {
            float[] x = r.xs.clone(), z = r.zs.clone();
            for (int i = a + 1; i < b; i++) {
                r.xs[i] = 0.25F * x[i - 1] + 0.5F * x[i] + 0.25F * x[i + 1];
                r.zs[i] = 0.25F * z[i - 1] + 0.5F * z[i] + 0.25F * z[i + 1];
            }
        }
    }

    private static double off(HydrologyGraph.RiverReach r, float x, float z) {
        double best = 1.0e9;
        for (int i = 0; i < r.xs.length - 1; i++) {
            double dx = r.xs[i + 1] - r.xs[i], dz = r.zs[i + 1] - r.zs[i];
            double t = Math.clamp(((x - r.xs[i]) * dx + (z - r.zs[i]) * dz) / Math.max(1.0e-3, dx * dx + dz * dz), 0.0, 1.0);
            best = Math.min(best, Math.hypot(x - r.xs[i] - t * dx, z - r.zs[i] - t * dz));
        }
        return best;
    }

    /** The direction from a point of a course to where it is so many blocks on, or (step -1) back. */
    private static double[] way(HydrologyGraph.RiverReach r, int from, int step, float far) {
        int i = from;
        float gone = 0.0F;
        while (i + step >= 0 && i + step < r.xs.length && gone < far) {
            gone += length(r, step > 0 ? i + 1 : i);
            i += step;
        }
        double dx = r.xs[i] - r.xs[from], dz = r.zs[i] - r.zs[from], len = Math.max(1.0e-3, Math.hypot(dx, dz));
        return new double[] {dx / len, dz / len};
    }

    private static float length(HydrologyGraph.RiverReach r, int i) {
        return (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
    }

    /** A stretch of a few points gets more of them: one between two meetings had but its ends, and could not bend. */
    private static HydrologyGraph.RiverReach dense(HydrologyGraph.RiverReach r) {
        int n = r.xs.length;
        float all = 0.0F;
        for (int i = 1; i < n; i++) {
            all += length(r, i);
        }
        int more = n < 2 || n >= 8 || r.isSecondaryChannel() ? 1 : (int) Math.ceil(all / (n - 1) / 6.0F);
        if (more < 2) {
            return r;
        }
        float[][] f = fields(r);
        for (int k = 0; k < f.length; k++) {
            float[] old = f[k];
            if (old != null) {
                f[k] = new float[(n - 1) * more + 1];
                for (int i = 0; i < f[k].length; i++) {
                    int a = Math.min(n - 2, i / more);
                    f[k][i] = i % more == 0 ? old[i / more] : old[a] + (old[a + 1] - old[a]) * (i - a * more) / more;
                }
            }
        }
        return made(r, f[7], f[8], f);
    }

    /** The last points of two courses in a lake they both run through, or null. */
    static int[] through(HydrologyGraph.RiverReach a, HydrologyGraph.RiverReach b, List<HydrologyGraph.LakeBasin> lakes) {
        int i = a.xs.length - 2, j = b.xs.length - 2, lake = -1;
        while (i > 0 && (lake = lakeAt(lakes, a.xs[i], a.zs[i], 0.0F)) < 0) {
            i--;
        }
        while (j > 0 && lakeAt(lakes, b.xs[j], b.zs[j], 0.0F) != lake) {
            j--;
        }
        return i > 0 && j > 0 && lake >= 0 ? new int[] {i, j} : null;
    }

    /** One course, and the next down to a point of it. */
    private static HydrologyGraph.RiverReach joined(HydrologyGraph.RiverReach a, HydrologyGraph.RiverReach b, int to) {
        int n = a.xs.length;
        float[][] one = fields(a), two = fields(b), all = new float[one.length][];
        for (int f = 0; f < one.length; f++) {
            if (one[f] != null && two[f] != null) {
                all[f] = Arrays.copyOf(one[f], n + to);
                System.arraycopy(two[f], 1, all[f], n, to);
            }
        }
        return made(a, all[7], all[8], all);
    }

    static HydrologyGraph.RiverReach spliced(HydrologyGraph.RiverReach a, int i, HydrologyGraph.RiverReach b, int j) {
        float[][] one = fields(a), two = fields(b);
        for (int f = 0; f < one.length; f++) {
            one[f] = spliced(one[f], i, two[f], j);
        }
        return made(a, one[7], one[8], one);
    }

    static HydrologyGraph.RiverReach part(HydrologyGraph.RiverReach r, int from, int to) {
        float[][] all = fields(r);
        for (int f = 0; f < all.length; f++) {
            all[f] = all[f] == null ? null : Arrays.copyOfRange(all[f], from, to);
        }
        return made(r, all[7], all[8], all);
    }

    private static float[][] fields(HydrologyGraph.RiverReach r) {
        return new float[][] {r.waterY, r.terrainY, r.discharge, r.bedRadius, r.bedDepth, r.bankWidth, r.vertexInfluence, r.xs, r.zs};
    }

    private static HydrologyGraph.RiverReach made(HydrologyGraph.RiverReach r, float[] xs, float[] zs, float[][] f) {
        float most = r.maxInfluenceRadius;
        for (int i = 0; f[6] != null && i < f[6].length; i++) {
            most = Math.max(most, f[6][i]);
        }
        return new HydrologyGraph.RiverReach(r.id, r.strahlerOrder, r.endorheic, r.distributary, r.floodplainBraid, xs, zs, f[0], f[1], f[2], f[3], f[4], f[5], f[6], most);
    }

    static long at(HydrologyGraph.RiverReach r, int i) {
        return (long) Float.floatToIntBits(r.xs[i]) << 32 ^ Float.floatToIntBits(r.zs[i]) & 0xFFFFFFFFL;
    }

    private static int lakeAt(List<HydrologyGraph.LakeBasin> lakes, float x, float z, float round) {
        for (int k = 0; k < lakes.size(); k++) {
            if (Ground.covers(lakes.get(k), x, z, round)) {
                return k;
            }
        }
        return -1;
    }

    private static float[] spliced(float[] a, int i, float[] b, int j) {
        if (a == null || b == null) {
            return null;
        }
        float[] all = Arrays.copyOf(a, i + 1 + b.length - j);
        System.arraycopy(b, j, all, i + 1, b.length - j);
        return all;
    }
}
