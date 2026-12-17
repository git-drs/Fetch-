package net.drs.fetch.server;

import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.data.NestedItemExtractor;
import net.drs.fetch.network.FetchContainerUpdatePayload;
import net.drs.fetch.network.FetchHandshakePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side live container sync with permission checks and delta-encoded updates.
 */
public final class FetchServerSync {
	private final List<ContainerAccessProvider> accessProviders = new ArrayList<>();
	private final Map<UUID, Map<ContainerKey, Integer>> sentHashes = new HashMap<>();
	private FetchServerConfig config = new FetchServerConfig();
	private int tickCounter = 0;

	public FetchServerSync() {
		accessProviders.add(new VanillaContainerAccessProvider());
	}

	public void registerAccessProvider(ContainerAccessProvider provider) {
		accessProviders.add(provider);
	}

	public void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			this.config = FetchServerConfig.loadOrCreate(server.getServerDirectory());
		});

		ServerPlayNetworking.registerGlobalReceiver(FetchHandshakePayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				sentHashes.put(player.getUUID(), new HashMap<>());
				ServerPlayNetworking.send(player, new FetchHandshakePayload(
						FetchHandshakePayload.PROTOCOL_VERSION,
						config.mode.name()
				));
				FetchRecipeSync.sendTo(context.server(), player);
			});
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				sentHashes.remove(handler.getPlayer().getUUID())
		);

		ServerTickEvents.END_SERVER_TICK.register(this::onServerTick);
	}

	private void onServerTick(MinecraftServer server) {
		if (config.mode != FetchServerConfig.Mode.RADIUS_SCAN) {
			return;
		}
		tickCounter++;
		if (tickCounter < Math.max(1, config.updateIntervalTicks)) {
			return;
		}
		tickCounter = 0;

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Map<ContainerKey, Integer> playerHashes = sentHashes.get(player.getUUID());
			if (playerHashes == null || !ServerPlayNetworking.canSend(player, FetchContainerUpdatePayload.TYPE)) {
				continue;
			}
			syncAroundPlayer(player, playerHashes);
		}
	}

	private void syncAroundPlayer(ServerPlayer player, Map<ContainerKey, Integer> playerHashes) {
		ServerLevel level = (ServerLevel) player.level();
		Identifier dim = level.dimension().identifier();
		BlockPos center = player.blockPosition();
		int radius = Math.max(4, Math.min(64, config.scanRadius));
		int minChunkX = (center.getX() - radius) >> 4;
		int maxChunkX = (center.getX() + radius) >> 4;
		int minChunkZ = (center.getZ() - radius) >> 4;
		int maxChunkZ = (center.getZ() + radius) >> 4;
		double maxDistSq = (double) radius * radius;
		int sentThisTick = 0;
		Set<ContainerKey> visitedKeys = new HashSet<>();

		for (int cx = minChunkX; cx <= maxChunkX; cx++) {
			for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
				if (!level.hasChunk(cx, cz)) {
					continue;
				}
				var chunk = level.getChunk(cx, cz);
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (sentThisTick >= config.maxUpdatesPerTick) {
						return;
					}
					if (!(be instanceof Container container)) {
						continue;
					}
					BlockState state = be.getBlockState();
					BlockPos pos = canonicalizePos(level, be.getBlockPos());
					ContainerKey key = new ContainerKey(dim, pos);
					if (!visitedKeys.add(key)) {
						continue;
					}
					if (pos.distSqr(center) > maxDistSq) {
						continue;
					}
					if (!canAccess(player, level, pos, be)) {
						continue;
					}
					Container targetContainer = container;
					if (state.getBlock() instanceof ChestBlock chestBlock) {
						Container combined = ChestBlock.getContainer(chestBlock, state, level, be.getBlockPos(), true);
						if (combined != null) {
							targetContainer = combined;
						}
					}
					Map<Identifier, Integer> counts = new LinkedHashMap<>();
					List<NestedEntry> nestedEntries = new ArrayList<>();
					extractContents(targetContainer, counts, nestedEntries);
					int hash = counts.hashCode() * 31 + nestedEntries.hashCode();
					Integer prevHash = playerHashes.get(key);
					if (prevHash != null && prevHash == hash) {
						continue;
					}
					playerHashes.put(key, hash);
					String type = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
					ServerPlayNetworking.send(player, new FetchContainerUpdatePayload(dim, pos, type, counts, nestedEntries, false));
					sentThisTick++;
				}
			}
		}
	}

	private boolean canAccess(ServerPlayer player, ServerLevel level, BlockPos pos, BlockEntity be) {
		for (ContainerAccessProvider provider : accessProviders) {
			if (!provider.canAccess(player, level, pos, be)) {
				return false;
			}
		}
		return true;
	}

	private static void extractContents(
			Container container,
			Map<Identifier, Integer> counts,
			List<NestedEntry> nestedEntries
	) {
		int size = container.getContainerSize();
		for (int i = 0; i < size; i++) {
			ItemStack stack = container.getItem(i);
			if (!stack.isEmpty()) {
				Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
				counts.merge(id, stack.getCount(), Integer::sum);
				nestedEntries.add(new NestedEntry(List.of(), id, stack.getCount()));
				for (NestedEntry nested : NestedItemExtractor.extract(stack)) {
					counts.merge(nested.itemId(), nested.count(), Integer::sum);
					nestedEntries.add(nested);
				}
			}
		}
	}

	private static BlockPos canonicalizePos(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type != ChestType.SINGLE) {
				BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
				if (other.compareTo(pos) < 0) {
					return other.immutable();
				}
			}
		}
		return pos.immutable();
	}
}
