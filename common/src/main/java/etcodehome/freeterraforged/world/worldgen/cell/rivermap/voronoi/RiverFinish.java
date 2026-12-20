package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Heightmap;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.OpenSea;

import java.util.Arrays;

/**
 * The last steps on a planned and grounded river network, before it is carved. They change the course of single rivers and lower
 * their water; none of them raises water or land.
 */
final class RiverFinish {
    private RiverFinish() {
    }

    static HydrologyGraph.RiverReach[] apply(Heightmap heightmap, HydrologyGraph.RiverReach[] planned, HydrologyGraph.LakeBasin[] lakes,
                                              HydrologyGraph.FloodplainZone[] floodplains, Levels levels) {
        // rivers that stop a little short reach the river, lake or sea in front of them
        HydrologyGraph.RiverReach[] reaches = Mouths.extend(heightmap, new OpenSea(heightmap, levels.water, true), planned, lakes, levels);
        // side rivers join facing downstream
        Junctions.settle(heightmap, reaches, Arrays.asList(lakes), levels.unit);
        // water that still stands over a bank goes down to it (seldom, and mostly on the steep land of real places)
        Flush.level(heightmap, reaches, lakes, floodplains, levels);
        // a lake's outlet starts in the lake's water
        Mouths.startOutletsInLakes(heightmap, reaches, lakes, levels);
        // long steep runs become small falls with level water between them
        for (int i = 0; i < reaches.length; i++) {
            reaches[i] = Falls.step(reaches[i], levels.unit, lakes, levels.water / levels.unit);
        }
        for (HydrologyGraph.RiverReach r : reaches) {
            for (int i = 0; !r.isSecondaryChannel() && i < r.bedDepth.length; i++) {
                // (one of fifty blocks was no deeper than one of fifteen)
                r.bedDepth[i] = Math.max(r.bedDepth[i], Math.min(6.4F, 0.5F + 0.23F * r.bedRadius[i]) * levels.unit);
            }
        }
        return reaches;
    }
}
