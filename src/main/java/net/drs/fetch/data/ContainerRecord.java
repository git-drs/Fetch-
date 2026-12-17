package net.drs.fetch.data;

import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Snapshot of a container's known contents and metadata.
 */
public record ContainerRecord(
		ContainerKey key,
		String containerType,
		Map<ItemKey, Integer> aggregatedCounts,
		List<SlotEntry> slots,
		List<NestedEntry> nestedEntries,
		long lastSeenMillis,
		ContainerSourceType source,
		String groupId,
		String customLabel,
		boolean ignored
) {
	public ContainerRecord(
			ContainerKey key,
			String containerType,
			Map<ItemKey, Integer> aggregatedCounts,
			List<SlotEntry> slots,
			long lastSeenMillis,
			ContainerSourceType source,
			String groupId,
			String customLabel,
			boolean ignored
	) {
		this(key, containerType, aggregatedCounts, slots, List.of(), lastSeenMillis, source, groupId, customLabel, ignored);
	}

	public ContainerRecord {
		Objects.requireNonNull(key, "key");
		containerType = containerType == null ? "unknown" : containerType;
		aggregatedCounts = aggregatedCounts == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(aggregatedCounts));
		slots = slots == null ? List.of() : List.copyOf(slots);
		nestedEntries = nestedEntries == null ? List.of() : List.copyOf(nestedEntries);
		source = source == null ? ContainerSourceType.OBSERVED : source;
	}

	public int countOf(Identifier itemId) {
		int total = 0;
		for (Map.Entry<ItemKey, Integer> entry : aggregatedCounts.entrySet()) {
			if (entry.getKey().itemId().equals(itemId)) {
				total += entry.getValue();
			}
		}
		return total;
	}

	public Map<Identifier, Integer> matchingCounts(Set<Identifier> itemIds) {
		Map<Identifier, Integer> matches = new LinkedHashMap<>();
		for (Map.Entry<ItemKey, Integer> entry : aggregatedCounts.entrySet()) {
			Identifier id = entry.getKey().itemId();
			if (itemIds.contains(id)) {
				matches.merge(id, entry.getValue(), Integer::sum);
			}
		}
		return matches;
	}
}
