package etcodehome.freeterraforged.world.worldgen.cell.rivermap;

public interface RiverGenerator {
	Rivermap generateRivers(int x, int z, long id);

    /** Whether rivers were made before all was known that they rest on, and it is known now: those are made again. */
    default boolean stale() {
        return false;
    }

    /** A quick look: false as long as stale() cannot be true. */
    default boolean mayBeStale() {
        return false;
    }
}
