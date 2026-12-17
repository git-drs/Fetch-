package net.drs.fetch.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Answers whether a player is legally permitted to view a container's contents.
 */
@FunctionalInterface
public interface ContainerAccessProvider {
	boolean canAccess(ServerPlayer player, ServerLevel level, BlockPos pos, BlockEntity blockEntity);
}
