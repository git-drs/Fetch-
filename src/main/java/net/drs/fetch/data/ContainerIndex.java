package net.drs.fetch.data;

import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * In-memory container store with an inverted item -> containers index for fast queries.
 */
public final class ContainerIndex {
	private final Map<ContainerKey, ContainerRecord> containers = new HashMap<>();
	private final Map<Identifier, Set<ContainerKey>> invertedIndex = new HashMap<>();

	public synchronized void upsert(ContainerRecord record) {
		ContainerRecord previous = containers.put(record.key(), record);
		if (previous != null) {
			removeFromInvertedIndex(previous);
		}
		for (ItemKey itemKey : record.aggregatedCounts().keySet()) {
			invertedIndex.computeIfAbsent(itemKey.itemId(), k -> new HashSet<>()).add(record.key());
		}
	}

	public synchronized ContainerRecord remove(ContainerKey key) {
		ContainerRecord removed = containers.remove(key);
		if (removed != null) {
			removeFromInvertedIndex(removed);
		}
		return removed;
	}

	public synchronized ContainerRecord get(ContainerKey key) {
		return containers.get(key);
	}

	public synchronized Collection<ContainerRecord> allContainers() {
		return Set.copyOf(containers.values());
	}

	public synchronized Set<ContainerRecord> findByItem(Identifier itemId) {
		Set<ContainerKey> keys = invertedIndex.get(itemId);
		if (keys == null || keys.isEmpty()) {
			return Set.of();
		}
		Set<ContainerRecord> result = new HashSet<>(keys.size());
		for (ContainerKey key : keys) {
			ContainerRecord record = containers.get(key);
			if (record != null && !record.ignored()) {
				result.add(record);
			}
		}
		return result;
	}

	public synchronized int totalCountForItem(Identifier itemId) {
		int total = 0;
		for (ContainerRecord record : findByItem(itemId)) {
			total += record.countOf(itemId);
		}
		return total;
	}

	public synchronized int size() {
		return containers.size();
	}

	public synchronized void clear() {
		containers.clear();
		invertedIndex.clear();
	}

	public synchronized void setGroup(ContainerKey key, String groupId) {
		ContainerRecord existing = containers.get(key);
		if (existing == null) {
			return;
		}
		upsert(new ContainerRecord(
				existing.key(), existing.containerType(), existing.aggregatedCounts(), existing.slots(),
				existing.lastSeenMillis(), existing.source(), groupId, existing.customLabel(), existing.ignored()
		));
	}

	public synchronized void setIgnored(ContainerKey key, boolean ignored) {
		ContainerRecord existing = containers.get(key);
		if (existing == null) {
			return;
		}
		upsert(new ContainerRecord(
				existing.key(), existing.containerType(), existing.aggregatedCounts(), existing.slots(),
				existing.lastSeenMillis(), existing.source(), existing.groupId(), existing.customLabel(), ignored
		));
	}

	public synchronized Set<String> groups() {
		Set<String> result = new HashSet<>();
		for (ContainerRecord record : containers.values()) {
			if (record.groupId() != null && !record.groupId().isBlank()) {
				result.add(record.groupId());
			}
		}
		return Set.copyOf(result);
	}

	private void removeFromInvertedIndex(ContainerRecord record) {
		for (ItemKey itemKey : record.aggregatedCounts().keySet()) {
			Set<ContainerKey> keys = invertedIndex.get(itemKey.itemId());
			if (keys != null) {
				keys.remove(record.key());
				if (keys.isEmpty()) {
					invertedIndex.remove(itemKey.itemId());
				}
			}
		}
	}
}
