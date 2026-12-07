package com.solace.compat;

import dev.hexnowloading.dungeonnowloading.block.entity.PreserverBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Loaded only when Dungeon Now Loading is present.
 *
 * <p>A Stone Preserver only lets survival players break blocks it saw them place, and it only sees the block-place
 * game event. Blocks set without one (a door's or bed's second half, mod placements) stay untracked, so breaking
 * them later turns them into a regrowing Mending Aura. Forge's place events cover those, so mark them here.</p>
 */
public final class PreserverPlacedBlockSupport {
    // A preserver's region reaches about 50 blocks from it (the town centre's is 50 x 34 x 50).
    private static final int CHUNK_RADIUS = 4;

    private PreserverPlacedBlockSupport() {
    }

    public static void markPlaced(ServerLevel level, BlockPos pos) {
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        for (int x = cx - CHUNK_RADIUS; x <= cx + CHUNK_RADIUS; x++) {
            for (int z = cz - CHUNK_RADIUS; z <= cz + CHUNK_RADIUS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof PreserverBlockEntity preserver && preserver.getUser() != null
                            && preserver.getUser().isInsideRegion(level, pos, preserver.getBlockPos())) {
                        preserver.addPlayerPlacedBlock(pos.immutable());
                        preserver.setChanged();
                    }
                }
            }
        }
    }
}
