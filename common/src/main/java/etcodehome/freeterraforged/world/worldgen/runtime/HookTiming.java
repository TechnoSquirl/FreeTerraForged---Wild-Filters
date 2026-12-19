package etcodehome.freeterraforged.world.worldgen.runtime;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import etcodehome.freeterraforged.FTFCommon;

/**
 * What our biome hooks (ragged edges, salt-lake guard, biomes of land add-ons: WorldgenBiomeSelection.finish) cost, written to
 * the log once a minute while biomes are being chosen: lookups, and microseconds a lookup for each hook.
 */
final class HookTiming {
	private static final LongAdder LOOKUPS = new LongAdder();
	private static final LongAdder DITHER = new LongAdder();
	private static final LongAdder SALT = new LongAdder();
	private static final LongAdder LAND = new LongAdder();
	private static final AtomicLong NEXT = new AtomicLong(System.nanoTime() + 60_000_000_000L);

	private HookTiming() {
	}

	static void add(long dither, long salt, long land) {
		LOOKUPS.increment();
		DITHER.add(dither);
		SALT.add(salt);
		LAND.add(land);
		long now = System.nanoTime();
		long next = NEXT.get();
		if (now >= next && NEXT.compareAndSet(next, now + 60_000_000_000L)) {
			long n = LOOKUPS.sumThenReset();
			if (n > 0) {
				FTFCommon.LOGGER.info(String.format(Locale.ROOT,
					"Biome hooks in the last minute: %,d lookups (about %,d chunks); per lookup: ragged edges %.2f us, salt lakes %.2f us, land add-ons, themes and tree line %.2f us",
					n, n / 4096, DITHER.sumThenReset() / 1000.0 / n, SALT.sumThenReset() / 1000.0 / n, LAND.sumThenReset() / 1000.0 / n));
			}
		}
	}
}
