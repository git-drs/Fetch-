package net.drs.fetch.client;

import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.client.render.ContainerHighlightHandler;
import net.drs.fetch.client.render.FetchHudOverlay;
import net.drs.fetch.client.render.MarkerRenderer;
import net.drs.fetch.client.source.ContainerCleanupTracker;
import net.drs.fetch.client.source.ObservedContainerTracker;
import net.drs.fetch.client.storage.ProfileStorage;
import net.drs.fetch.client.ui.FetchConfigScreen;
import net.drs.fetch.client.ui.FetchSearchScreen;
import net.drs.fetch.client.ui.InventorySearchButton;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.data.ContainerSourceType;
import net.drs.fetch.data.ItemKey;
import net.drs.fetch.network.FetchContainerUpdatePayload;
import net.drs.fetch.network.FetchHandshakePayload;
import net.drs.fetch.network.FetchRecipeSyncPayload;
import net.drs.fetch.query.SearchState;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client entrypoint for Fetch.
 */
public class FetchClient implements ClientModInitializer {
	public static final ContainerIndex CONTAINER_INDEX = new ContainerIndex();
	public static final SearchState SEARCH_STATE = new SearchState();
	public static final RecipePlanState RECIPE_PLAN = new RecipePlanState();

	private ProfileStorage profileStorage;
	private static FetchClientConfig clientConfig;

	public static FetchClientConfig getConfig() {
		if (clientConfig == null) {
			Path gameDir = Minecraft.getInstance().gameDirectory.toPath();
			clientConfig = FetchClientConfig.loadOrCreate(gameDir);
		}
		return clientConfig;
	}

	@Override
	public void onInitializeClient() {
		FetchKeyMappings.init();

		Path gameDir = Minecraft.getInstance().gameDirectory.toPath();
		this.profileStorage = new ProfileStorage(gameDir);
		clientConfig = FetchClientConfig.loadOrCreate(gameDir);
		SEARCH_STATE.setMarkerMode(clientConfig.markerMode);
		SEARCH_STATE.setMarkerStyle(clientConfig.markerStyle);

		Runnable saveCallback = () -> profileStorage.saveActiveProfileAsync(CONTAINER_INDEX);

		new ObservedContainerTracker(CONTAINER_INDEX, saveCallback).register();
		new ContainerCleanupTracker(CONTAINER_INDEX, saveCallback).register();
		MarkerRenderer markerRenderer = new MarkerRenderer(CONTAINER_INDEX, SEARCH_STATE, clientConfig);
		markerRenderer.register();
		new FetchHudOverlay(CONTAINER_INDEX, SEARCH_STATE, markerRenderer).register();
		new ContainerHighlightHandler(SEARCH_STATE).register();
		new InventorySearchButton(CONTAINER_INDEX, SEARCH_STATE, clientConfig).register();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			String profileId = ProfileStorage.resolveCurrentProfileId(client);
			profileStorage.loadProfile(profileId, CONTAINER_INDEX);
			if (ClientPlayNetworking.canSend(FetchHandshakePayload.TYPE)) {
				ClientPlayNetworking.send(new FetchHandshakePayload(FetchHandshakePayload.PROTOCOL_VERSION, "CLIENT_READY"));
			}
		});

		ClientPlayNetworking.registerGlobalReceiver(FetchHandshakePayload.TYPE, (payload, context) -> {
			// Server enhanced mode acknowledged.
		});

		ClientPlayNetworking.registerGlobalReceiver(FetchContainerUpdatePayload.TYPE, (payload, context) -> {
			context.client().execute(() -> {
				ContainerKey key = new ContainerKey(payload.dimension(), payload.pos());
				if (payload.removed()) {
					CONTAINER_INDEX.remove(key);
					return;
				}
				Map<ItemKey, Integer> counts = new LinkedHashMap<>();
				for (Map.Entry<Identifier, Integer> entry : payload.counts().entrySet()) {
					counts.put(ItemKey.of(entry.getKey()), entry.getValue());
				}
				ContainerRecord existing = CONTAINER_INDEX.get(key);
				CONTAINER_INDEX.upsert(new ContainerRecord(
						key,
						payload.containerType(),
						counts,
						existing != null ? existing.slots() : List.of(),
						payload.nestedEntries(),
						System.currentTimeMillis(),
						ContainerSourceType.LIVE,
						existing != null ? existing.groupId() : null,
						existing != null ? existing.customLabel() : null,
						existing != null && existing.ignored()
				));
			});
		});

		ClientPlayNetworking.registerGlobalReceiver(FetchRecipeSyncPayload.TYPE, (payload, context) ->
				context.client().execute(() -> ClientRecipeStore.accept(payload)));

		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientRecipeStore.clear();
			RECIPE_PLAN.clear(CONTAINER_INDEX, SEARCH_STATE);
			profileStorage.saveActiveProfileAsync(CONTAINER_INDEX);
			profileStorage.clearActiveProfile();
			CONTAINER_INDEX.clear();
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (FetchKeyMappings.OPEN_SEARCH.consumeClick()) {
				if (client.player != null) {
					client.setScreenAndShow(new FetchSearchScreen(CONTAINER_INDEX, SEARCH_STATE, clientConfig));
				}
			}
			while (FetchKeyMappings.OPEN_CONFIG.consumeClick()) {
				if (client.player != null) {
					client.setScreenAndShow(new FetchConfigScreen(clientConfig, SEARCH_STATE));
				}
			}
			while (FetchKeyMappings.CYCLE_MARKER_MODE.consumeClick()) {
				clientConfig.markerMode = clientConfig.markerMode.next();
				SEARCH_STATE.setMarkerMode(clientConfig.markerMode);
				clientConfig.save();
				if (client.player != null) {
					client.player.sendOverlayMessage(
							Component.literal("Fetch mode: " + clientConfig.markerMode.displayName())
					);
				}
			}
		});
	}
}
