package net.drs.fetch.server;

import net.drs.fetch.Fetch;
import net.drs.fetch.network.FetchRecipeSyncPayload;
import net.drs.fetch.recipe.FetchRecipe;
import net.drs.fetch.recipe.RecipeExtractor;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Sends the complete recipe list (vanilla and every mod) to clients that have Fetch installed.
 * Vanilla only syncs recipes a player has already unlocked, so Fetch sends its own copy.
 */
public final class FetchRecipeSync {
	private FetchRecipeSync() {
	}

	public static void register() {
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
			if (success) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					sendTo(server, player);
				}
			}
		});
	}

	public static void sendTo(MinecraftServer server, ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, FetchRecipeSyncPayload.TYPE)) {
			return;
		}
		List<FetchRecipe> all = RecipeExtractor.extract(server, (ServerLevel) player.level());
		int chunk = FetchRecipeSyncPayload.CHUNK_SIZE;
		if (all.isEmpty()) {
			ServerPlayNetworking.send(player, new FetchRecipeSyncPayload(true, List.of()));
			return;
		}
		for (int start = 0; start < all.size(); start += chunk) {
			List<FetchRecipe> part = all.subList(start, Math.min(all.size(), start + chunk));
			ServerPlayNetworking.send(player, new FetchRecipeSyncPayload(start == 0, List.copyOf(part)));
		}
		Fetch.LOGGER.debug("Sent {} recipes to {}", all.size(), player.getName().getString());
	}
}
