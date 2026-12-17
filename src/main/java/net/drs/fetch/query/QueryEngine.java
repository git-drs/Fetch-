package net.drs.fetch.query;

import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stateless query operations over a ContainerIndex.
 */
public final class QueryEngine {
	private QueryEngine() {
	}

	public static List<ContainerMatch> findMatches(
			ContainerIndex index,
			Set<Identifier> selectedItems,
			Identifier dimension,
			BlockPos origin,
			MarkerMode mode,
			int maxDistance,
			int maxResults
	) {
		return findMatches(index, selectedItems, Map.of(), dimension, origin, mode, maxDistance, maxResults);
	}

	public static List<ContainerMatch> findMatches(
			ContainerIndex index,
			Set<Identifier> selectedItems,
			Map<Identifier, Integer> targets,
			Identifier dimension,
			BlockPos origin,
			MarkerMode mode,
			int maxDistance,
			int maxResults
	) {
		if (selectedItems.isEmpty() || maxResults <= 0) {
			return List.of();
		}

		double maxDistSq = (double) maxDistance * maxDistance;
		Map<ContainerKey, ContainerRecord> candidates = new HashMap<>();
		for (Identifier itemId : selectedItems) {
			for (ContainerRecord record : index.findByItem(itemId)) {
				if (!record.key().dimension().equals(dimension)) {
					continue;
				}
				double distSq = record.key().pos().distSqr(origin);
				if (maxDistance > 0 && distSq > maxDistSq) {
					continue;
				}
				candidates.put(record.key(), record);
			}
		}

		List<ContainerMatch> matches = new ArrayList<>(candidates.size());
		for (ContainerRecord record : candidates.values()) {
			Map<Identifier, Integer> counts = record.matchingCounts(selectedItems);
			if (counts.isEmpty()) {
				continue;
			}
			int total = 0;
			for (int count : counts.values()) {
				total += count;
			}
			double distSq = record.key().pos().distSqr(origin);
			matches.add(new ContainerMatch(record, counts, total, distSq));
		}

		Comparator<ContainerMatch> comparator = switch (mode) {
			case QUANTITY -> Comparator.comparingInt(ContainerMatch::totalMatchedCount).reversed()
					.thenComparingDouble(ContainerMatch::distanceSq);
			case NEAREST, REQUIREMENT_FIT -> Comparator.comparingDouble(ContainerMatch::distanceSq)
					.thenComparing(Comparator.comparingInt(ContainerMatch::totalMatchedCount).reversed());
		};
		matches.sort(comparator);

		if (mode == MarkerMode.REQUIREMENT_FIT && !targets.isEmpty()) {
			matches = new ArrayList<>(QuantityPlanner.selectRequirementFit(matches, targets));
		}

		if (matches.size() > maxResults) {
			return List.copyOf(matches.subList(0, maxResults));
		}
		return List.copyOf(matches);
	}
}
