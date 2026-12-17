package net.drs.fetch.network;

import net.drs.fetch.Fetch;
import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.data.SubContainerRef;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Delta update for a single container pushed from server to client.
 */
public record FetchContainerUpdatePayload(
		Identifier dimension,
		BlockPos pos,
		String containerType,
		Map<Identifier, Integer> counts,
		List<NestedEntry> nestedEntries,
		boolean removed
) implements CustomPacketPayload {
	public static final Type<FetchContainerUpdatePayload> TYPE = new Type<>(Fetch.id("container_update"));

	public static final StreamCodec<RegistryFriendlyByteBuf, FetchContainerUpdatePayload> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeIdentifier(payload.dimension());
				buf.writeBlockPos(payload.pos());
				buf.writeUtf(payload.containerType(), 128);
				buf.writeBoolean(payload.removed());
				buf.writeVarInt(payload.counts().size());
				for (Map.Entry<Identifier, Integer> entry : payload.counts().entrySet()) {
					buf.writeIdentifier(entry.getKey());
					buf.writeVarInt(entry.getValue());
				}
				buf.writeVarInt(payload.nestedEntries().size());
				for (NestedEntry nested : payload.nestedEntries()) {
					buf.writeVarInt(nested.path().size());
					for (SubContainerRef ref : nested.path()) {
						buf.writeIdentifier(ref.itemId());
						buf.writeUtf(ref.displayName(), 128);
					}
					buf.writeIdentifier(nested.itemId());
					buf.writeVarInt(nested.count());
				}
			},
			buf -> {
				Identifier dim = buf.readIdentifier();
				BlockPos pos = buf.readBlockPos();
				String type = buf.readUtf(128);
				boolean removed = buf.readBoolean();
				int size = buf.readVarInt();
				Map<Identifier, Integer> counts = new LinkedHashMap<>(size);
				for (int i = 0; i < size; i++) {
					counts.put(buf.readIdentifier(), buf.readVarInt());
				}
				int nestedSize = buf.readVarInt();
				List<NestedEntry> nestedList = new ArrayList<>(nestedSize);
				for (int i = 0; i < nestedSize; i++) {
					int pathLen = buf.readVarInt();
					List<SubContainerRef> path = new ArrayList<>(pathLen);
					for (int p = 0; p < pathLen; p++) {
						path.add(new SubContainerRef(buf.readIdentifier(), buf.readUtf(128)));
					}
					nestedList.add(new NestedEntry(List.copyOf(path), buf.readIdentifier(), buf.readVarInt()));
				}
				return new FetchContainerUpdatePayload(dim, pos, type, Map.copyOf(counts), List.copyOf(nestedList), removed);
			}
	);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
