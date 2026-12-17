package net.drs.fetch.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/**
 * Registers Fetch's network payload types on both client and server.
 */
public final class FetchNetwork {
	private FetchNetwork() {
	}

	public static void registerPayloads() {
		PayloadTypeRegistry.serverboundPlay().register(FetchHandshakePayload.TYPE, FetchHandshakePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FetchHandshakePayload.TYPE, FetchHandshakePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FetchContainerUpdatePayload.TYPE, FetchContainerUpdatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(FetchRecipeSyncPayload.TYPE, FetchRecipeSyncPayload.CODEC);
	}
}
