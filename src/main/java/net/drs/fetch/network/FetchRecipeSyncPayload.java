package net.drs.fetch.network;

import net.drs.fetch.Fetch;
import net.drs.fetch.recipe.FetchRecipe;
import net.drs.fetch.recipe.RecipeSlot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: one chunk of the full recipe list. {@code reset} is true on the first chunk of a sync.
 * Items are sent as registry ids to keep the payload small.
 */
public record FetchRecipeSyncPayload(boolean reset, List<FetchRecipe> recipes) implements CustomPacketPayload {
	public static final Type<FetchRecipeSyncPayload> TYPE = new Type<>(Fetch.id("recipe_sync"));
	public static final int CHUNK_SIZE = 150;
	private static final int MAX_RECIPES = 2048;
	private static final int MAX_SLOTS = 64;
	private static final int MAX_OPTIONS = 64;

	public static final StreamCodec<RegistryFriendlyByteBuf, FetchRecipeSyncPayload> CODEC = StreamCodec.of(
			FetchRecipeSyncPayload::write,
			FetchRecipeSyncPayload::read
	);

	private static void writeItem(RegistryFriendlyByteBuf buf, Identifier id) {
		Item item = BuiltInRegistries.ITEM.getValue(id);
		buf.writeVarInt(BuiltInRegistries.ITEM.getId(item));
	}

	private static Identifier readItem(RegistryFriendlyByteBuf buf) {
		Item item = BuiltInRegistries.ITEM.byId(buf.readVarInt());
		return BuiltInRegistries.ITEM.getKey(item);
	}

	private static void write(RegistryFriendlyByteBuf buf, FetchRecipeSyncPayload payload) {
		buf.writeBoolean(payload.reset());
		buf.writeVarInt(payload.recipes().size());
		for (FetchRecipe recipe : payload.recipes()) {
			buf.writeIdentifier(recipe.id());
			buf.writeBoolean(recipe.stationIsItem());
			if (recipe.stationIsItem()) {
				writeItem(buf, recipe.station());
			} else {
				buf.writeIdentifier(recipe.station());
			}
			buf.writeIdentifier(recipe.type());
			writeItem(buf, recipe.result());
			buf.writeVarInt(recipe.resultCount());
			buf.writeVarInt(recipe.gridWidth());
			buf.writeVarInt(recipe.gridHeight());
			buf.writeVarInt(recipe.slots().size());
			for (RecipeSlot slot : recipe.slots()) {
				buf.writeBoolean(slot.optional());
				buf.writeVarInt(slot.options().size());
				for (Identifier option : slot.options()) {
					writeItem(buf, option);
				}
			}
		}
	}

	private static FetchRecipeSyncPayload read(RegistryFriendlyByteBuf buf) {
		boolean reset = buf.readBoolean();
		int count = Math.min(buf.readVarInt(), MAX_RECIPES);
		List<FetchRecipe> recipes = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			Identifier id = buf.readIdentifier();
			boolean stationIsItem = buf.readBoolean();
			Identifier station = stationIsItem ? readItem(buf) : buf.readIdentifier();
			Identifier type = buf.readIdentifier();
			Identifier result = readItem(buf);
			int resultCount = buf.readVarInt();
			int width = buf.readVarInt();
			int height = buf.readVarInt();
			int slotCount = Math.min(buf.readVarInt(), MAX_SLOTS);
			List<RecipeSlot> slots = new ArrayList<>(slotCount);
			for (int s = 0; s < slotCount; s++) {
				boolean optional = buf.readBoolean();
				int optionCount = Math.min(buf.readVarInt(), MAX_OPTIONS);
				List<Identifier> options = new ArrayList<>(optionCount);
				for (int o = 0; o < optionCount; o++) {
					options.add(readItem(buf));
				}
				slots.add(new RecipeSlot(List.copyOf(options), optional));
			}
			recipes.add(new FetchRecipe(id, station, stationIsItem, type, result, resultCount, width, height, List.copyOf(slots)));
		}
		return new FetchRecipeSyncPayload(reset, List.copyOf(recipes));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
