package net.drs.fetch.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Default vanilla access check: verifies lockable container ownership/locks.
 */
public final class VanillaContainerAccessProvider implements ContainerAccessProvider {
	@Override
	public boolean canAccess(ServerPlayer player, ServerLevel level, BlockPos pos, BlockEntity blockEntity) {
		if (player.isSpectator()) {
			return false;
		}
		if (blockEntity instanceof BaseContainerBlockEntity lockable) {
			return lockable.canOpen(player);
		}
		return true;
	}
}
