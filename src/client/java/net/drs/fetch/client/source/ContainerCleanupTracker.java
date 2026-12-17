package net.drs.fetch.client.source;

import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Periodically checks loaded remembered containers and removes entries whose block is no longer a container,
 * after a short grace period to avoid deleting data during chunk-load glitches.
 */
public final class ContainerCleanupTracker {
	private static final int CHECK_INTERVAL_TICKS = 20;
	private static final int GRACE_CHECKS = 3;

	private final ContainerIndex index;
	private final Runnable onRemoved;
	private final Map<ContainerKey, Integer> missingCounts = new HashMap<>();
	private int tickCounter = 0;

	public ContainerCleanupTracker(ContainerIndex index, Runnable onRemoved) {
		this.index = Objects.requireNonNull(index, "index");
		this.onRemoved = onRemoved;
	}

	public void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			tickCounter++;
			if (tickCounter < CHECK_INTERVAL_TICKS) {
				return;
			}
			tickCounter = 0;
			checkLoadedContainers(client);
		});
	}

	private void checkLoadedContainers(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null) {
			missingCounts.clear();
			return;
		}
		Identifier currentDim = level.dimension().identifier();
		boolean removedAny = false;

		for (ContainerRecord record : index.allContainers()) {
			ContainerKey key = record.key();
			if (!key.dimension().equals(currentDim)) {
				continue;
			}
			BlockPos pos = key.pos();
			if (!level.hasChunkAt(pos)) {
				continue;
			}
			if (isValidContainer(level, pos)) {
				missingCounts.remove(key);
				continue;
			}
			int misses = missingCounts.getOrDefault(key, 0) + 1;
			if (misses >= GRACE_CHECKS) {
				index.remove(key);
				missingCounts.remove(key);
				removedAny = true;
			} else {
				missingCounts.put(key, misses);
			}
		}

		if (removedAny && onRemoved != null) {
			onRemoved.run();
		}
	}

	private static boolean isValidContainer(ClientLevel level, BlockPos pos) {
		if (level.getBlockEntity(pos) != null) {
			return true;
		}
		BlockState state = level.getBlockState(pos);
		return state.getBlock() instanceof EnderChestBlock;
	}
}
