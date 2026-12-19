package etcodehome.freeterraforged.world.worldgen.cell.terrain.region;

import etcodehome.freeterraforged.data.worldgen.preset.settings.TerrainSettings;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.CellPopulator;
import etcodehome.freeterraforged.world.worldgen.noise.NoiseUtil;

/**
 * Land in zones, as in adventure game worlds: each zone has one kind of land and an open middle, and mountains stand along
 * its borders as walls. Every wall has a height of its own and a pass through it; some borders are open. Takes the place
 * of RegionModule where a preset has zones: the cell's region is its zone, and its region edge is 1 in the open and goes
 * down to 0 on the crest of the highest walls.
 */
public final class ZoneMap implements CellPopulator {
    private static final float JITTER = 0.96F;
    private final int seed;
    private final TerrainSettings.Zones zones;

    public ZoneMap(int seed, TerrainSettings.Zones zones) {
        this.seed = seed;
        this.zones = zones;
    }

    public TerrainSettings.Zones zones() {
        return this.zones;
    }

    private static float hash(int x, int z, int seed) {
        int h = x * 374761393 + z * 668265263 + seed * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    private static float noise(float x, float z, int seed) {
        int ix = NoiseUtil.floor(x), iz = NoiseUtil.floor(z);
        float fx = x - ix, fz = z - iz;
        fx = fx * fx * (3.0F - 2.0F * fx);
        fz = fz * fz * (3.0F - 2.0F * fz);
        float a = hash(ix, iz, seed) * (1.0F - fx) + hash(ix + 1, iz, seed) * fx;
        float b = hash(ix, iz + 1, seed) * (1.0F - fx) + hash(ix + 1, iz + 1, seed) * fx;
        return 2.0F * (a * (1.0F - fz) + b * fz) - 1.0F;
    }

    /** 0 to 1: sharp crests with spurs running off them, and peaks with saddles between. */
    static float crest(float x, float z) {
        float wx = 60.0F * noise(x / 190.0F, z / 190.0F, 71) + 26.0F * noise(x / 71.0F, z / 71.0F, 81) + 9.0F * noise(x / 27.0F, z / 27.0F, 83);
        float wz = 60.0F * noise(x / 190.0F, z / 190.0F, 72) + 26.0F * noise(x / 71.0F, z / 71.0F, 82) + 9.0F * noise(x / 27.0F, z / 27.0F, 84);
        x += wx;
        z += wz;
        float sum = 0.0F, part = 0.5F, hold = 1.0F, wide = 430.0F;
        for (int o = 0; o < 5; o++) {
            // turned from octave to octave: no grid shows
            float tx = 0.8F * x - 0.6F * z, tz = 0.6F * x + 0.8F * z;
            x = tx;
            z = tz;
            // (rounded at the very top: an edge without width ran on for hundreds of blocks)
            float n = noise(x / wide, z / wide, 73 + o), r = 1.07F - (float) Math.sqrt(n * n + 0.005F);
            r *= r;
            sum += part * r * hold;
            hold = Math.min(1.0F, 1.3F * r);
            part *= 0.5F;
            wide *= 0.47F;
        }
        return sum;
    }

    private static float smooth(float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        return t * t * (3.0F - 2.0F * t);
    }

    private float bent(float x, float z, int which) {
        float s = this.zones.size();
        return s * 0.13F * noise(x / (0.42F * s), z / (0.42F * s), this.seed + which)
                + s * 0.045F * noise(x / (0.15F * s), z / (0.15F * s), this.seed + which + 1)
                + s * 0.014F * noise(x / (0.05F * s), z / (0.05F * s), this.seed + which + 2);
    }

    private float centre(int i, int j, boolean north) {
        return ((north ? j : i) + 0.5F + JITTER * (hash(i, j, this.seed + (north ? 11 : 10)) - 0.5F)) * this.zones.size();
    }

    /** The zone a place is in: its column and row, as one number. */
    public long zoneAt(float x, float z) {
        float px = x + this.bent(x, z, 20), pz = z + this.bent(x, z, 30), s = this.zones.size();
        int ci = NoiseUtil.floor(px / s), cj = NoiseUtil.floor(pz / s);
        float best = Float.MAX_VALUE;
        long zone = 0L;
        for (int j = cj - 2; j <= cj + 2; j++) {
            for (int i = ci - 2; i <= ci + 2; i++) {
                float dx = px - this.centre(i, j, false), dz = pz - this.centre(i, j, true), d = dx * dx + dz * dz;
                if (d < best) {
                    best = d;
                    zone = (long) i << 32 ^ (long) j & 0xFFFFFFFFL;
                }
            }
        }
        return zone;
    }

    /** How far (blocks, about) it is from a zone's middle to its nearest border. */
    public float room(float centreX, float centreZ) {
        int ci = NoiseUtil.floor(centreX / this.zones.size()), cj = NoiseUtil.floor(centreZ / this.zones.size());
        float best = Float.MAX_VALUE;
        for (int j = cj - 2; j <= cj + 2; j++) {
            for (int i = ci - 2; i <= ci + 2; i++) {
                if (i != ci || j != cj) {
                    best = Math.min(best, (float) Math.hypot(this.centre(i, j, false) - centreX, this.centre(i, j, true) - centreZ));
                }
            }
        }
        return 0.5F * best;
    }

    /** Where in the world the middle of a zone lies: its borders are bent, and its centre with them. */
    public float[] middle(float centreX, float centreZ) {
        float x = centreX, z = centreZ;
        for (int k = 0; k < 8; k++) {
            float bx = this.bent(x, z, 20), bz = this.bent(x, z, 30);
            x = 0.5F * x + 0.5F * (centreX - bx);
            z = 0.5F * z + 0.5F * (centreZ - bz);
        }
        return new float[] {x, z};
    }

    public float centreX(long zone) {
        return this.centre((int) (zone >> 32), (int) zone, false);
    }

    public float centreZ(long zone) {
        return this.centre((int) (zone >> 32), (int) zone, true);
    }

    @Override
    public void apply(Cell cell, float x, float z) {
        float px = x + this.bent(x, z, 20), pz = z + this.bent(x, z, 30), s = this.zones.size();
        int ci = NoiseUtil.floor(px / s), cj = NoiseUtil.floor(pz / s);
        // the four nearest zones, nearest first
        int[] ni = new int[4], nj = new int[4];
        float[] nd = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        for (int j = cj - 2; j <= cj + 2; j++) {
            for (int i = ci - 2; i <= ci + 2; i++) {
                float dx = px - this.centre(i, j, false), dz = pz - this.centre(i, j, true), d = (float) Math.sqrt(dx * dx + dz * dz);
                for (int k = 0; k < 4; k++) {
                    if (d < nd[k]) {
                        for (int m = 3; m > k; m--) {
                            nd[m] = nd[m - 1];
                            ni[m] = ni[m - 1];
                            nj[m] = nj[m - 1];
                        }
                        nd[k] = d;
                        ni[k] = i;
                        nj[k] = j;
                        break;
                    }
                }
            }
        }
        cell.terrainRegionId = hash(ni[0], nj[0], this.seed + 40);
        cell.terrainRegionCenterX = this.centre(ni[0], nj[0], false);
        cell.terrainRegionCenterZ = this.centre(ni[0], nj[0], true);
        float wide = this.zones.wallWidth(), off = 0.5F * (nd[1] - nd[0]);
        cell.zoneInner = smooth(off / (0.6F * wide));
        float wall = 0.0F;
        if (off < wide) {
            // what the borders near here are like, each the more the nearer it is: no step where two walls meet
            float sum = 0.0F, all = 0.0F;
            for (int a = 0; a < 3; a++) {
                for (int b = a + 1; b < 4; b++) {
                    float w = (float) Math.exp(-(nd[a] - nd[0] + nd[b] - nd[1]) / (0.3F * wide));
                    all += w;
                    sum += w * this.wall(ni[a], nj[a], ni[b], nj[b], px, pz);
                }
            }
            // steep towards the crest, running out softly into the zone
            float t = 1.0F - off / wide;
            float up = smooth(t);
            // (rising over all its width: it stood steepest at the top)
            wall = sum / all * (0.55F * t + 0.45F * up);
        }
        cell.terrainRegionEdge = 1.0F - Math.max(0.0F, Math.min(1.0F, wall));
    }

    /** How high the wall between two zones stands here, 0 to 1: the same from either side. */
    private float wall(int ai, int aj, int bi, int bj, float px, float pz) {
        if (bj < aj || bj == aj && bi < ai) {
            int i = ai, j = aj;
            ai = bi;
            aj = bj;
            bi = i;
            bj = j;
        }
        int pair = this.seed + 50 + 7 * (bi - ai) + 41 * (bj - aj);
        float kind = hash(ai, aj, pair);
        // an open border: hills at most
        float high = kind < this.zones.open() ? 0.14F : 0.6F + 0.4F * hash(ai, aj, pair + 1000);
        float ax = this.centre(ai, aj, false), az = this.centre(ai, aj, true), dx = this.centre(bi, bj, false) - ax, dz = this.centre(bi, bj, true) - az;
        float len = (float) Math.sqrt(dx * dx + dz * dz) + 1.0E-3F;
        float along = ((px - ax - 0.5F * dx) * -dz + (pz - az - 0.5F * dz) * dx) / len;
        float pass = (hash(ai, aj, pair + 2000) - 0.5F) * 0.34F * this.zones.size();
        float from = Math.abs(along - pass) / this.zones.passWidth();
        return high * (0.1F + 0.9F * smooth((from - 0.5F) / 1.3F));
    }
}
