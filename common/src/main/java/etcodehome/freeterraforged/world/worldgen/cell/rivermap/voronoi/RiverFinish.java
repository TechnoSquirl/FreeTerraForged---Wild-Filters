package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.OpenSea;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The last steps on a planned and grounded river network, before it is carved. They change the course of single rivers and lower
 * their water; none of them raises water or land.
 */
final class RiverFinish {
    private RiverFinish() {
    }

    /** Half as wide (blocks) as a river is at least, and up to what length a side arm that never gets there is left out. */
    private static final float LEAST = 2.2F, SHORT = 240.0F;

    /** The rivers without the short arms that are no more than a ditch, and none of the others narrower than five blocks but right at its spring. */
    private static HydrologyGraph.RiverReach[] broad(HydrologyGraph.RiverReach[] planned, HydrologyGraph.LakeBasin[] lakes) {
        List<HydrologyGraph.RiverReach> kept = new ArrayList<>(Arrays.asList(planned));
        for (boolean again = true; again; ) {
            again = kept.removeIf(r -> !r.isSecondaryChannel() && ditch(r) && !needed(r, kept, lakes));
        }
        kept.forEach(RiverFinish::widen);
        return kept.toArray(new HydrologyGraph.RiverReach[0]);
    }

    private static boolean ditch(HydrologyGraph.RiverReach r) {
        float length = 0.0F, most = 0.0F;
        for (int i = 0; i < r.xs.length; i++) {
            length += i == 0 ? 0.0F : (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
            most = Math.max(most, r.bedRadius[i]);
        }
        return length < SHORT && most < LEAST + 0.3F;
    }

    /** Whether other water runs into it, or it drains a lake. */
    private static boolean needed(HydrologyGraph.RiverReach r, List<HydrologyGraph.RiverReach> all, HydrologyGraph.LakeBasin[] lakes) {
        for (HydrologyGraph.LakeBasin lake : lakes) {
            if (Ground.covers(lake, r.xs[0], r.zs[0], 12.0F)) {
                return true;
            }
        }
        for (HydrologyGraph.RiverReach o : all) {
            int end = o.xs.length - 1;
            if (o == r || o.xs[end] < r.minX - 12.0F || o.xs[end] > r.maxX + 12.0F || o.zs[end] < r.minZ - 12.0F || o.zs[end] > r.maxZ + 12.0F) {
                continue;
            }
            // (not where both end in the same water)
            for (int i = 0; i < r.xs.length; i++) {
                if (Math.hypot(o.xs[end] - r.xs[i], o.zs[end] - r.zs[i]) < 10.0 && Math.hypot(o.xs[end] - r.xs[r.xs.length - 1], o.zs[end] - r.zs[r.xs.length - 1]) > 14.0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A stream has its least width from a few blocks below its spring on. */
    static void widen(HydrologyGraph.RiverReach r) {
        float way = 0.0F;
        for (int i = 0; i < r.xs.length; i++) {
            way += i == 0 ? 0.0F : (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
            r.bedRadius[i] = Math.max(r.bedRadius[i], Math.min(LEAST, 1.5F + 0.05F * way));
        }
    }

    /** How near (blocks) its spring a thin stream may not fall, to lie deeper than so many blocks in the land within so many more; how long what is left of it must be. */
    private static final float AT_ONCE = 16.0F, BURIED = 9.0F, HEAD = 48.0F, WORTH = 48.0F;

    /**
     * The rivers with falls in their steep runs. A thin stream that would fall right at its spring, and run on in a slot
     * through the hill it came out of, springs from the foot of that hill.
     */
    private static HydrologyGraph.RiverReach[] stepped(Heightmap heightmap, HydrologyGraph.RiverReach[] reaches, HydrologyGraph.LakeBasin[] lakes, Levels levels) {
        HydrologyGraph.RiverReach[] out = new HydrologyGraph.RiverReach[reaches.length];
        Ground.each(reaches.length, k -> {
            HydrologyGraph.RiverReach r = reaches[k], made = Falls.step(r, levels.unit, lakes, levels.water / levels.unit);
            for (int again = 0; again < 4 && made != null; again++) {
                float way = buried(heightmap, made, levels);
                if (way <= 0.0F || !again(reaches, lakes, r, way)) {
                    break;
                }
                int from = 0;
                float gone = 0.0F, left = 0.0F;
                while (from < r.xs.length - 1 && gone <= way) {
                    from++;
                    gone += (float) Math.hypot(r.xs[from] - r.xs[from - 1], r.zs[from] - r.zs[from - 1]);
                }
                for (int i = from + 1; i < r.xs.length; i++) {
                    left += (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
                }
                if (left < WORTH) {
                    made = null;
                } else {
                    r = Junctions.part(r, from, r.xs.length);
                    made = Falls.step(r, levels.unit, lakes, levels.water / levels.unit);
                }
            }
            out[k] = made;
        });
        return Arrays.stream(out).filter(r -> r != null).toArray(HydrologyGraph.RiverReach[]::new);
    }

    /** How many blocks below its spring a thin stream that falls at once last lies deep in the land; 0: it does not. */
    private static float buried(Heightmap heightmap, HydrologyGraph.RiverReach r, Levels levels) {
        if (r.isSecondaryChannel() || r.bowl != null) {
            return 0.0F;
        }
        float first = 0.0F;
        int falls = 1;
        while (falls < r.xs.length && r.waterY[falls - 1] - r.waterY[falls] < 2.5F * levels.unit) {
            first += (float) Math.hypot(r.xs[falls] - r.xs[falls - 1], r.zs[falls] - r.zs[falls - 1]);
            if (first > AT_ONCE || ++falls == r.xs.length) {
                return 0.0F;
            }
        }
        Cell probe = new Cell();
        float way = 0.0F, last = 0.0F;
        for (int i = 1; i < r.xs.length; i++) {
            float step = (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
            for (float d = 0.0F; d < step; d += 3.0F) {
                if (way + d > HEAD || r.bedRadius[i] >= LEAST + 0.8F) {
                    return last;
                }
                float f = d / step;
                probe.reset();
                Ground.sample(heightmap, probe, r.xs[i - 1] + f * (r.xs[i] - r.xs[i - 1]), r.zs[i - 1] + f * (r.zs[i] - r.zs[i - 1]), heightmap.controlPoints().shallowOcean);
                if (probe.height - r.waterY[i] > BURIED * levels.unit) {
                    last = way + d + 3.0F;
                }
            }
            way += step;
        }
        return last;
    }

    /** Whether a river can begin so many blocks further down: no lake feeds it, and no other water runs into the piece. */
    private static boolean again(HydrologyGraph.RiverReach[] all, HydrologyGraph.LakeBasin[] lakes, HydrologyGraph.RiverReach r, float way) {
        for (HydrologyGraph.LakeBasin lake : lakes) {
            if (Ground.covers(lake, r.xs[0], r.zs[0], 12.0F)) {
                return false;
            }
        }
        for (HydrologyGraph.RiverReach o : all) {
            int end = o.xs.length - 1;
            if (o.id == r.id && o.xs[end] == r.xs[r.xs.length - 1] && o.zs[end] == r.zs[r.zs.length - 1]) {
                continue;
            }
            float gone = 0.0F;
            for (int i = 0; i < r.xs.length && gone < way + 16.0F; i++) {
                gone += i == 0 ? 0.0F : (float) Math.hypot(r.xs[i] - r.xs[i - 1], r.zs[i] - r.zs[i - 1]);
                if (Math.hypot(o.xs[end] - r.xs[i], o.zs[end] - r.zs[i]) < 10.0) {
                    return false;
                }
            }
        }
        return true;
    }

    static HydrologyGraph.RiverReach[] apply(Heightmap heightmap, HydrologyGraph.RiverReach[] planned, HydrologyGraph.LakeBasin[] lakes,
                                              HydrologyGraph.FloodplainZone[] floodplains, Levels levels) {
        planned = broad(planned, lakes);
        // rivers that stop a little short reach the river, lake or sea in front of them
        HydrologyGraph.RiverReach[] reaches = Mouths.extend(heightmap, new OpenSea(heightmap, levels.water, true), planned, lakes, levels);
        // side rivers join facing downstream
        Junctions.settle(heightmap, reaches, Arrays.asList(lakes), levels.unit);
        // water that still stands over a bank goes down to it (seldom, and mostly on the steep land of real places)
        Flush.level(heightmap, reaches, lakes, floodplains, levels);
        // a lake's outlet starts in the lake's water
        Mouths.startOutletsInLakes(heightmap, reaches, lakes, levels);
        // long steep runs become small falls with level water between them
        reaches = stepped(heightmap, reaches, lakes, levels);
        for (HydrologyGraph.RiverReach r : reaches) {
            for (int i = 0; !r.isSecondaryChannel() && i < r.bedDepth.length; i++) {
                // (one of fifty blocks was no deeper than one of fifteen)
                r.bedDepth[i] = Math.max(r.bedDepth[i], Math.min(6.4F, 0.5F + 0.23F * r.bedRadius[i]) * levels.unit);
            }
        }
        return reaches;
    }
}
