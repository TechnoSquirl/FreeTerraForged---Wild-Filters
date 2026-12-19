package etcodehome.freeterraforged.world.worldgen.feature;

import java.util.List;

import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap.Types;

import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.heightmap.Glaciers;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.Rivermap;
import etcodehome.freeterraforged.world.worldgen.cell.rivermap.voronoi.VoronoiRiverCarver;

/**
 * What a river drops where it runs slowest: bars of gravel, sand or mud on the inside of its bends, and now and then one in its
 * middle. Patches with ragged edges, not a border: the outside of a bend and straight banks are the ground that is there.
 */
public final class RiverBars {
    private RiverBars() {
    }

    public static void place(ChunkAccess chunk, GeneratorContext ctx) {
        int cx = chunk.getPos().x, cz = chunk.getPos().z, x0 = cx << 4, z0 = cz << 4;
        Cell[] cells = ctx.filteredChunkCache.getFilteredChunk(cx, cz);
        boolean any = false;
        for (int i = 0; i < 256 && !any; i++) {
            any = cells[i].riverMask < 0.5F || cells[i].terrain.isRiver();
        }
        if (!any) {
            return;
        }
        Rivermap map = ctx.heightmap.continent().getRivermap(cells[136]);
        VoronoiRiverCarver carver = map == null ? null : map.carver();
        if (carver == null) {
            return;
        }
        Glaciers glaciers = ctx.filters.stackTiles() == null ? null : ctx.filters.stackTiles().glaciers();
        List<Glaciers.Glacier> near = glaciers == null ? List.of() : glaciers.near(x0, z0, x0 + 15, z0 + 15);
        VoronoiRiverCarver.Covered gone = Glaciers.gone(near);
        MutableBlockPos at = new MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            Cell c = cells[i];
            if (c.ice > 0.0F || c.terrain.isLake() || !(c.riverMask < 0.6F)) {
                continue;
            }
            int x = x0 + (i & 15), z = z0 + (i >> 4);
            Block put = bar(ctx, carver, near, gone, c, x, z);
            if (put == null) {
                continue;
            }
            int top = chunk.getHeight(Types.OCEAN_FLOOR_WG, x & 15, z & 15);
            for (int y = top; y > top - 2; y--) {
                if (!loose(chunk.getBlockState(at.set(x, y, z)))) {
                    break;
                }
                // (sand and gravel fall)
                if (!chunk.getBlockState(at.set(x, y - 1, z)).blocksMotion()) {
                    break;
                }
                chunk.setBlockState(at.set(x, y, z), put.defaultBlockState(), false);
            }
        }
    }

    /** What a bar is made of at a place, or null where there is none. */
    public static Block bar(GeneratorContext ctx, VoronoiRiverCarver carver, List<Glaciers.Glacier> near, VoronoiRiverCarver.Covered gone, Cell c, int x, int z) {
        float[] bar = null;
        for (Glaciers.Glacier g : near) {
            float[] own = Glaciers.bar(g, carver, x, z);
            bar = own != null && (bar == null || own[0] > bar[0]) ? own : bar;
        }
        if (bar == null || bar[0] + 0.5F * (noise(x, z, 7.0F, 11) - 0.5F) < 0.36F) {
            return null;
        }
        float up = (c.height - bar[1]) / ctx.levels.unit;
        if (up > 1.6F || up < -2.6F) {
            return null;
        }
        // gravel where it runs fast or comes off cold mountains, mud where it is slow and the land wet, sand between; they lie in one another in patches
        // (both go from -1 to 1)
        if (bar[2] < 0.0F) {
            // an old bend, silted up
            float silt = 0.6F * noise(x, z, 9.0F, 31) + 0.4F * noise(x, z, 3.0F, 37);
            return silt < 0.28F ? Blocks.CLAY : silt < 0.72F ? Blocks.MUD : up > 0.1F ? null : Blocks.GRAVEL;
        }
        // by the water's edge and under it fine mud and clay, the more the slower it runs
        float edge = 1.0F - Math.abs(up + 0.35F) / 1.15F, fine = 0.6F * noise(x, z, 8.0F, 41) + 0.4F * noise(x, z, 3.5F, 43);
        if (edge > 0.0F && fine < (0.2F + 0.42F * edge) * Math.clamp(1.25F - 45.0F * bar[2], 0.25F, 1.0F)) {
            return noise(x, z, 6.0F, 47) < (up < -0.4F ? 0.62F : 0.36F) ? Blocks.CLAY : Blocks.MUD;
        }
        float warm = 0.5F + 0.5F * c.temperature, wet = 0.5F + 0.5F * c.moisture, pick = 0.55F * noise(x, z, 13.0F, 23) + 0.45F * noise(x, z, 4.0F, 29);
        float coarse = Math.clamp(0.35F + 9.0F * bar[2] + (warm < 0.4F ? 0.25F : 0.0F) - (up > 0.2F ? 0.12F : 0.0F), 0.1F, 0.85F);
        float mud = bar[2] < 0.012F && warm > 0.35F ? 0.4F * Math.clamp(wet * 2.0F - 0.6F, 0.0F, 1.0F) : 0.0F;
        return pick < coarse ? Blocks.GRAVEL : pick > 1.0F - mud ? Blocks.MUD : Blocks.SAND;
    }

    private static boolean loose(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.MUD) || s.is(Blocks.PACKED_MUD);
    }

    /** Smooth noise, 0 to 1. */
    static float noise(int x, int z, float size, int salt) {
        float fx = x / size, fz = z / size;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        fx -= ix;
        fz -= iz;
        fx = fx * fx * (3.0F - 2.0F * fx);
        fz = fz * fz * (3.0F - 2.0F * fz);
        float a = hash(ix, iz, salt), b = hash(ix + 1, iz, salt), c = hash(ix, iz + 1, salt), d = hash(ix + 1, iz + 1, salt);
        return a + (b - a) * fx + (c - a) * fz + (a - b - c + d) * fx * fz;
    }

    private static float hash(int x, int z, int salt) {
        int h = x * 0x2C1B3C6D ^ z * 0x297A2D39 ^ salt * 0x9E3779B9;
        h = (h ^ h >>> 15) * 0x2C1B3C6D;
        h = (h ^ h >>> 12) * 0x297A2D39;
        return (h >>> 8 & 0xFFFF) / 65535.0F;
    }
}
