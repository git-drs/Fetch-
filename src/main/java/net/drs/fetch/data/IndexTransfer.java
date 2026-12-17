package net.drs.fetch.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exports and imports container records as JSON.
 * Imported records are always tagged as ContainerSourceType.IMPORTED (lower trust).
 */
public final class IndexTransfer {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private IndexTransfer() {
	}

	public static String exportJson(ContainerIndex index, String groupFilter) {
		List<ExportEntry> entries = new ArrayList<>();
		for (ContainerRecord record : index.allContainers()) {
			if (record.ignored()) {
				continue;
			}
			if (groupFilter != null && !groupFilter.isBlank() && !groupFilter.equals(record.groupId())) {
				continue;
			}
			ExportEntry entry = new ExportEntry();
			entry.dimension = record.key().dimension().toString();
			entry.x = record.key().pos().getX();
			entry.y = record.key().pos().getY();
			entry.z = record.key().pos().getZ();
			entry.containerType = record.containerType();
			entry.groupId = record.groupId();
			entry.customLabel = record.customLabel();
			entry.items = new LinkedHashMap<>();
			for (Map.Entry<ItemKey, Integer> item : record.aggregatedCounts().entrySet()) {
				entry.items.merge(item.getKey().itemId().toString(), item.getValue(), Integer::sum);
			}
			entries.add(entry);
		}
		return GSON.toJson(entries);
	}

	public static int importJson(String json, ContainerIndex index) {
		ExportEntry[] entries = GSON.fromJson(json, ExportEntry[].class);
		if (entries == null) {
			return 0;
		}
		int imported = 0;
		long now = System.currentTimeMillis();
		for (ExportEntry entry : entries) {
			if (entry == null || entry.dimension == null) {
				continue;
			}
			Identifier dim = Identifier.tryParse(entry.dimension);
			if (dim == null) {
				continue;
			}
			Map<ItemKey, Integer> counts = new LinkedHashMap<>();
			if (entry.items != null) {
				for (Map.Entry<String, Integer> item : entry.items.entrySet()) {
					Identifier itemId = Identifier.tryParse(item.getKey());
					if (itemId != null && item.getValue() != null && item.getValue() > 0) {
						counts.put(ItemKey.of(itemId), item.getValue());
					}
				}
			}
			ContainerKey key = new ContainerKey(dim, new BlockPos(entry.x, entry.y, entry.z));
			ContainerRecord record = new ContainerRecord(
					key,
					entry.containerType,
					counts,
					List.of(),
					now,
					ContainerSourceType.IMPORTED,
					entry.groupId,
					entry.customLabel,
					false
			);
			index.upsert(record);
			imported++;
		}
		return imported;
	}

	private static final class ExportEntry {
		String dimension;
		int x;
		int y;
		int z;
		String containerType;
		String groupId;
		String customLabel;
		Map<String, Integer> items;
	}
}
