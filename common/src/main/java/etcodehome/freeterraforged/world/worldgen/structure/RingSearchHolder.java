package etcodehome.freeterraforged.world.worldgen.structure;

import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/** A world's structures, with the search for its strongholds (MixinRingPositions). */
public interface RingSearchHolder {
   /** The search for a placement's structures, or null where the game does it its own way. */
   RingSearch freeterraforged$ringSearch(ConcentricRingsStructurePlacement placement);
}
