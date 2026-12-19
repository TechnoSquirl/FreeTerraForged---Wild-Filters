package etcodehome.freeterraforged.world.worldgen.structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import net.minecraft.Util;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;

/**
 * The search for the strongholds, which lie in rings round the middle of the world. Every time a world loads the game looks at the
 * biomes round each of the 128, and no chunk gets its structures before all are found. Here a biome needs the land with its rivers,
 * and so the rivers of every continent for 24 000 blocks round 0, 0 were planned first, wherever the players were.
 *
 * <p>Where each is to be looked for is known at once, and it is never found further than seven chunks from there. So a chunk that is
 * not that near to one has none and need not wait, and one that is waits for that one alone. They are found in the background, each
 * exactly where it was before.
 */
public final class RingSearch {
   /** How far (chunks) from where it is looked for one may be found: 112 blocks, from the middle of a chunk. */
   private static final int NEAR = 8;
   private static final Set<RingSearch> LIVE = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
   private static final ExecutorService QUIET = Executors.newFixedThreadPool(2, run -> {
      Thread thread = new Thread(run, "ftf-strongholds");
      thread.setDaemon(true);
      thread.setPriority(Thread.MIN_PRIORITY);
      return thread;
   });

   private static final class One implements Runnable {
      final CompletableFuture<ChunkPos> found = new CompletableFuture<>();
      final AtomicBoolean begun = new AtomicBoolean();
      final Supplier<ChunkPos> search;
      final RingSearch of;

      One(RingSearch of, Supplier<ChunkPos> search) {
         this.of = of;
         this.search = search;
      }

      @Override
      public void run() {
         if (!this.begun.compareAndSet(false, true)) {
            return;
         }
         try {
            this.found.complete(this.search.get());
         } catch (Throwable t) {
            this.found.completeExceptionally(t);
         }
      }
   }

   private final List<One> all = new ArrayList<>();
   private final int[] xs, zs;
   private volatile boolean stopped;

   public RingSearch(long seed, int distance, int spread, int count) {
      this.xs = new int[count];
      this.zs = new int[count];
      // (ChunkGeneratorStructureState.generateRingPositions, number for number)
      RandomSource random = RandomSource.create();
      random.setSeed(seed);
      double turn = random.nextDouble() * Math.PI * 2.0;
      for (int i = 0, inRing = 0, ring = 0; i < count; i++) {
         double out = (double)(4 * distance + distance * ring * 6) + (random.nextDouble() - 0.5) * ((double)distance * 2.5);
         this.xs[i] = (int)Math.round(Math.cos(turn) * out);
         this.zs[i] = (int)Math.round(Math.sin(turn) * out);
         random.fork();
         turn += Math.PI * 2.0 / (double)spread;
         if (++inRing == spread) {
            ring++;
            inRing = 0;
            spread += 2 * spread / (ring + 1);
            spread = Math.min(spread, count - i);
            turn += random.nextDouble() * Math.PI * 2.0;
         }
      }
      LIVE.add(this);
   }

   /** The next one's search, in the order the game asks for them. */
   public synchronized CompletableFuture<ChunkPos> add(Supplier<ChunkPos> search) {
      One one = new One(this, search);
      this.all.add(one);
      QUIET.execute(() -> {
         if (!this.stopped) {
            one.run();
         }
      });
      return one.found;
   }

   /** Whether a chunk has one, waiting only for those it may be. */
   public boolean at(int x, int z) {
      for (int i = 0; i < this.xs.length; i++) {
         if (Math.abs(x - this.xs[i]) <= NEAR && Math.abs(z - this.zs[i]) <= NEAR) {
            One one = this.get(i);
            // looked for right here if nobody has begun
            one.run();
            ChunkPos at = one.found.join();
            if (at.x == x && at.z == z) {
               return true;
            }
         }
      }
      return false;
   }

   private synchronized One get(int i) {
      return this.all.get(i);
   }

   /** Whether all are being looked for: before that the list is not whole. */
   public synchronized boolean whole() {
      return this.all.size() == this.xs.length;
   }

   /** Somebody needs all of them now (an eye of ender, /locate): found with all cores, as the game does. */
   public synchronized void hurry() {
      for (One one : this.all) {
         if (!one.begun.get()) {
            Util.backgroundExecutor().execute(one);
         }
      }
   }

   /** The world is closed: what has not been begun is left. */
   public static void stop() {
      synchronized (LIVE) {
         LIVE.forEach(search -> search.stopped = true);
      }
   }
}
