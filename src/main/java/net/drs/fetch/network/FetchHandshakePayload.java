package net.drs.fetch.network;

import net.drs.fetch.Fetch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Capability negotiation payload between Fetch client and server.
 */
public record FetchHandshakePayload(int protocolVersion, String mode) implements CustomPacketPayload {
	public static final int PROTOCOL_VERSION = 1;
	public static final Type<FetchHandshakePayload> TYPE = new Type<>(Fetch.id("handshake"));

	public static final StreamCodec<RegistryFriendlyByteBuf, FetchHandshakePayload> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeVarInt(payload.protocolVersion());
				buf.writeUtf(payload.mode(), 64);
			},
			buf -> new FetchHandshakePayload(buf.readVarInt(), buf.readUtf(64))
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
