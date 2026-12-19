package etcodehome.freeterraforged.world.worldgen.feature;

import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Single layers of snow on bare ground. Where thin snow is taken off a slope of gravel or rock, what had almost filled a block stays:
 * one white cube at the foot of every step, in rows across the whole slope. Those with hardly any snow beside them go too.
 */
final class LoneSnow {
   private static final byte OTHER = 0, BARE = 1, THIN = 2;

   private LoneSnow() {
   }

   static void clear(ChunkAccess chunk) {
      int bx = chunk.getPos().getMinBlockX(), bz = chunk.getPos().getMinBlockZ();
      byte[] kind = new byte[256];
      int[] at = new int[256];
      boolean any = false;
      MutableBlockPos pos = new MutableBlockPos();
      for (int i = 0; i < 256; i++) {
         int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i & 15, i >> 4);
         pos.set(bx + (i & 15), y, bz + (i >> 4));
         // (whether thick snow counts as the surface or lies on it)
         if (chunk.getBlockState(pos).is(Blocks.SNOW)) {
            y--;
         }
         boolean snow = chunk.getBlockState(pos.setY(y + 1)).is(Blocks.SNOW);
         BlockState ground = chunk.getBlockState(pos.setY(y));
         if (ground.is(Blocks.SNOW_BLOCK) || ground.is(Blocks.POWDER_SNOW) || ground.is(BlockTags.ICE) || ground.is(BlockTags.LOGS) || ground.is(BlockTags.LEAVES) || !ground.getFluidState().isEmpty()) {
            continue;
         }
         kind[i] = snow ? THIN : BARE;
         at[i] = y + 1;
         any |= snow;
      }
      if (!any) {
         return;
      }
      for (int i = 0; i < 256; i++) {
         if (kind[i] != THIN) {
            continue;
         }
         int x = i & 15, z = i >> 4, beside = 0, bare = 0;
         for (int d = 0; d < 9; d++) {
            int ox = x + d % 3 - 1, oz = z + d / 3 - 1;
            if (d != 4 && ox >= 0 && oz >= 0 && ox < 16 && oz < 16) {
               beside++;
               bare += kind[oz * 16 + ox] == BARE ? 1 : 0;
            }
         }
         if (bare * 8 < beside * 5) {
            continue;
         }
         chunk.setBlockState(pos.set(bx + x, at[i], bz + z), Blocks.AIR.defaultBlockState(), false);
         BlockState ground = chunk.getBlockState(pos.setY(at[i] - 1));
         if (ground.hasProperty(SnowyDirtBlock.SNOWY)) {
            chunk.setBlockState(pos, ground.setValue(SnowyDirtBlock.SNOWY, false), false);
         }
      }
   }
}
