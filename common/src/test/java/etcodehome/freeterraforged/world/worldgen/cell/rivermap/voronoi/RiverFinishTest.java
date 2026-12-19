package etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import etcodehome.freeterraforged.data.worldgen.preset.settings.FilterSettings;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Preset;
import etcodehome.freeterraforged.data.worldgen.preset.settings.Presets;
import etcodehome.freeterraforged.registries.FTFRegistries;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Levels;
import etcodehome.freeterraforged.world.worldgen.util.PosUtil;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The last steps on a river network (RiverFinish), with the preset's extras switched on: the other river tests run without them. */
class RiverFinishTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static GeneratorContext world(long seed, FilterSettings.Extras extras) {
        Preset preset = Presets.makeFTFDefault();
        preset.filters().extras = extras;
        preset.filters().enabled = extras.gullies;
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY).freeze();
        return new GeneratorContext(preset, preset.buildPreviewLookups(registries).lookupOrThrow(FTFRegistries.NOISE), seed);
    }

    private static HydrologyGraph rivers(GeneratorContext ctx) {
        long middle = ctx.heightmap.continent().getNearestCenter(0, 0);
        return ctx.heightmap.continent().getRivermap(PosUtil.unpackLeft(middle), PosUtil.unpackRight(middle)).getHydrologyGraph();
    }

    @Test
    @DisplayName("Finished rivers never flow uphill, join facing downstream and hold their water at every waterfall")
    void finishedRivers() {
        try (GeneratorContext ctx = world(42L, new FilterSettings.Extras(false, true, false, false, false))) {
            HydrologyGraph graph = rivers(ctx);
            Levels levels = ctx.levels;
            int falls = 0;
            Map<Long, HydrologyGraph.RiverReach> starts = new HashMap<>();
            for (HydrologyGraph.RiverReach reach : graph.reaches) {
                if (reach.isSecondaryChannel()) {
                    continue;
                }
                starts.put(Junctions.at(reach, 0), reach);
                falls += reach.valleyY != null ? 1 : 0;
                for (int i = 1; i < reach.waterY.length; i++) {
                    assertTrue(reach.waterY[i] <= reach.waterY[i - 1] + 1.0E-5F, "uphill at " + reach.xs[i] + " " + reach.zs[i]);
                }
            }
            assertTrue(falls > 10, "steep runs have waterfalls: " + falls);

            int joins = 0, square = 0;
            for (HydrologyGraph.RiverReach reach : graph.reaches) {
                int e = reach.xs.length - 1;
                HydrologyGraph.RiverReach on = reach.isSecondaryChannel() || e < 1 ? null : starts.get(Junctions.at(reach, e));
                if (on == null || on == reach || on.xs.length < 2) {
                    continue;
                }
                double[] in = along(reach, e, -1), out = along(on, 0, 1);
                joins++;
                // both pointing downstream; more than 80 degrees apart they meet like the bars of a T
                square += -in[0] * out[0] - in[1] * out[1] < Math.cos(Math.toRadians(80.0)) ? 1 : 0;
            }
            assertTrue(joins > 100 && square <= joins * 0.05, square + " of " + joins + " rivers meet squarely");

            int places = 0, open = 0, worst = 0;
            Cell water = new Cell(), bank = new Cell();
            int step = Math.max(1, graph.reaches.length / 350);
            for (int r = 0; r < graph.reaches.length; r += step) {
                HydrologyGraph.RiverReach reach = graph.reaches[r];
                for (int i = 1; !reach.isSecondaryChannel() && i < reach.xs.length - 1; i += Math.max(1, reach.xs.length / 12)) {
                    int x = Math.round(reach.xs[i]), z = Math.round(reach.zs[i]);
                    ctx.lookup.applyCell(water.reset(), x, z, false, false);
                    int level = levels.scale(water.riverWaterLevel);
                    if (!water.terrain.isRiver() || level < levels.scale(levels.water) + 3) {
                        continue;
                    }
                    double[] way = along(reach, i, 1);
                    places++;
                    int low = 0;
                    for (int side = -1; side <= 1; side += 2) {
                        for (int d = 1; d <= 40; d++) {
                            ctx.lookup.applyCell(bank.reset(), (int) Math.round(x - way[1] * side * d), (int) Math.round(z + way[0] * side * d), false, false);
                            if (bank.terrain.isRiver() || bank.terrain.isLake() || bank.terrain.isWetland() || bank.riverWaterLevel > 0.0F) {
                                if (levels.scale(bank.riverWaterLevel) < level - 1) {
                                    // the pool under a fall: the bank beyond it is that pool's
                                    break;
                                }
                                continue;
                            }
                            low = bank.height <= levels.water ? low : Math.max(low, level - levels.scale(bank.height));
                            break;
                        }
                    }
                    open += low > 2 ? 1 : 0;
                    worst = Math.max(worst, low);
                }
            }
            assertTrue(places > 1000 && open <= places * 0.0015 && worst <= 3, open + " of " + places + " banks lie too low, the worst by " + worst);
        }
    }

    @Test
    @DisplayName("A closed world with every extra is let go of")
    void closedWorldIsCollected() throws InterruptedException {
        GeneratorContext ctx = world(7L, new FilterSettings.Extras(true));
        Cell[] before = ctx.filteredChunkCache.getFilteredChunk(40, 40);
        float height = before[0].height;
        ctx.filteredChunkCache.clear();
        ctx.rawChunkCache.clear();
        assertEquals(height, ctx.filteredChunkCache.getFilteredChunk(40, 40)[0].height, "the same land when it is made again");
        ctx.close();
        WeakReference<GeneratorContext> left = new WeakReference<>(ctx);
        ctx = null;
        for (int i = 0; i < 60 && left.get() != null; i++) {
            System.gc();
            Thread.sleep(50L);
        }
        assertNull(left.get(), "something still holds the closed world");
    }

    /** The direction of a river over some 16 blocks from one of its points. */
    private static double[] along(HydrologyGraph.RiverReach reach, int from, int step) {
        int to = from;
        double far = 0.0;
        while (to + step >= 0 && to + step < reach.xs.length && far < 16.0) {
            far += Math.hypot(reach.xs[to + step] - reach.xs[to], reach.zs[to + step] - reach.zs[to]);
            to += step;
        }
        double dx = reach.xs[to] - reach.xs[from], dz = reach.zs[to] - reach.zs[from], length = Math.max(1.0E-6, Math.hypot(dx, dz));
        return new double[] {dx / length, dz / length};
    }
}
