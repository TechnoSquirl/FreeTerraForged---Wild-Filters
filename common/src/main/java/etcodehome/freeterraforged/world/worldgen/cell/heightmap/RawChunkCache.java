package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import etcodehome.freeterraforged.world.worldgen.GeneratorContext;
import etcodehome.freeterraforged.world.worldgen.WorldgenThreadCaches;
import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.perf.WorldgenPerfTracker;
import etcodehome.freeterraforged.world.worldgen.util.PosUtil;

public class RawChunkCache {
    public static final int MAX_ENTRIES = 2048;

    public static void clearThreadCaches() {
        WorldgenThreadCaches.current().rawChunkMru.clear();
    }

    private final WorldgenThreadCaches.Generation generation = WorldgenThreadCaches.newGeneration();
    private final ConcurrentHashMap<Long, Cell[]> cache = new ConcurrentHashMap<>(MAX_ENTRIES);
    private final ConcurrentLinkedQueue<Long> evictionQueue = new ConcurrentLinkedQueue<>();
    private final GeneratorContext context;

    public RawChunkCache(GeneratorContext context) {
        this.context = context;
    }

    /** Whether chunks were made before the climate was known, with rivers planned without it: they go as soon as it is. */
    private volatile boolean early;
    private volatile boolean knew;

    private boolean climateUnknown() {
        if (this.knew) {
            return false;
        }
        boolean unknown = this.context.filters != null && this.context.filters.stackTiles() != null && this.context.filters.stackTiles().climateUnknown();
        // (filters are there only once the context is whole)
        this.knew = !unknown && this.context.filters != null;
        return unknown;
    }

    public Cell[] getRawChunk(int chunkX, int chunkZ) {
        boolean unknown = this.climateUnknown();
        if (unknown) {
            this.early = true;
        } else if (this.early) {
            synchronized (this) {
                if (this.early) {
                    this.clear();
                    this.early = false;
                }
            }
        }
        long key = PosUtil.pack(chunkX, chunkZ);
        long gen = this.generation.id();
        WorldgenThreadCaches.ChunkMru mru = WorldgenThreadCaches.current().rawChunkMru;
        if (mru.matchesPresent(gen, key)) {
            if (WorldgenPerfTracker.ACTIVE) {
                WorldgenPerfTracker.stats().rawChunkCacheHits++;
            }
            return mru.chunkCells;
        }

        Cell[] existing = this.cache.get(key);
        if (existing != null) {
            mru.set(gen, key, existing);
            if (WorldgenPerfTracker.ACTIVE) {
                WorldgenPerfTracker.stats().rawChunkCacheHits++;
            }
            return existing;
        }

        // Compute 256 cells OUTSIDE any lock to prevent ConcurrentHashMap deadlocks
        Cell[] cells = new Cell[256];
        int minX = chunkX << 4;
        int minZ = chunkZ << 4;
        Heightmap heightmap = this.context.heightmap;
        for (int lz = 0; lz < 16; lz++) {
            int worldZ = minZ + lz;
            int row = lz * 16;
            for (int lx = 0; lx < 16; lx++) {
                int worldX = minX + lx;
                Cell cell = new Cell();
                heightmap.applyRaw(cell, worldX, worldZ, true);
                cells[row + lx] = cell;
            }
        }

        if (unknown && !this.climateUnknown()) {
            // (begun without the climate, done with it: neither one nor the other)
            return this.getRawChunk(chunkX, chunkZ);
        }
        Cell[] raced = this.cache.putIfAbsent(key, cells);
        if (raced != null) {
            mru.set(gen, key, raced);
            if (WorldgenPerfTracker.ACTIVE) {
                WorldgenPerfTracker.stats().rawChunkCacheHits++;
            }
            return raced;
        }

        mru.set(gen, key, cells);

        if (WorldgenPerfTracker.ACTIVE) {
            WorldgenPerfTracker.stats().rawChunkCacheMisses++;
        }

        this.evictionQueue.offer(key);
        while (this.cache.size() > MAX_ENTRIES) {
            Long oldest = this.evictionQueue.poll();
            if (oldest == null) {
                break;
            }
            this.cache.remove(oldest);
        }
        return cells;
    }

    public int size() {
        return this.cache.size();
    }

    public void clear() {
        this.cache.clear();
        this.evictionQueue.clear();
        this.generation.invalidate();
        if (this.context != null && this.context.lookup != null) {
            this.context.lookup.invalidateCaches();
        }
        clearThreadCaches();
    }
}
