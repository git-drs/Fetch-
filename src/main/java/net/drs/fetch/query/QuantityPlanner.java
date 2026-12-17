package net.drs.fetch.query;

import net.drs.fetch.data.ContainerIndex;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes have/need/missing quantity reports and minimal requirement-fit container subsets.
 */
public final class QuantityPlanner {
	public record QuantityReport(Identifier itemId, int have, int need, int missing) {
		public boolean satisfied() {
			return missing <= 0;
		}
	}

	private QuantityPlanner() {
	}

	public static List<QuantityReport> computeReport(ContainerIndex index, Map<Identifier, Integer> targets) {
		List<QuantityReport> reports = new ArrayList<>(targets.size());
		for (Map.Entry<Identifier, Integer> entry : targets.entrySet()) {
			Identifier itemId = entry.getKey();
			int need = Math.max(0, entry.getValue());
			int have = index.totalCountForItem(itemId);
			int missing = Math.max(0, need - have);
			reports.add(new QuantityReport(itemId, have, need, missing));
		}
		return List.copyOf(reports);
	}

	/**
	 * Greedily selects a minimal set of containers that satisfies the requested target quantities,
	 * breaking ties by closest distance.
	 */
	public static List<ContainerMatch> selectRequirementFit(
			List<ContainerMatch> candidates,
			Map<Identifier, Integer> targets
	) {
		if (candidates.isEmpty() || targets.isEmpty()) {
			return List.of();
		}

		Map<Identifier, Integer> remaining = new LinkedHashMap<>();
		for (Map.Entry<Identifier, Integer> entry : targets.entrySet()) {
			if (entry.getValue() > 0) {
				remaining.put(entry.getKey(), entry.getValue());
			}
		}
		if (remaining.isEmpty()) {
			return candidates;
		}

		List<ContainerMatch> pool = new ArrayList<>(candidates);
		List<ContainerMatch> chosen = new ArrayList<>();

		while (!remaining.isEmpty() && !pool.isEmpty()) {
			ContainerMatch best = null;
			int bestGain = 0;

			for (ContainerMatch candidate : pool) {
				int gain = 0;
				for (Map.Entry<Identifier, Integer> need : remaining.entrySet()) {
					int avail = candidate.matchedCounts().getOrDefault(need.getKey(), 0);
					gain += Math.min(need.getValue(), avail);
				}
				if (gain > bestGain || (gain == bestGain && gain > 0 && best != null && candidate.distanceSq() < best.distanceSq())) {
					best = candidate;
					bestGain = gain;
				}
			}

			if (best == null || bestGain <= 0) {
				break;
			}
			chosen.add(best);
			pool.remove(best);

			for (Map.Entry<Identifier, Integer> countEntry : best.matchedCounts().entrySet()) {
				Identifier id = countEntry.getKey();
				Integer need = remaining.get(id);
				if (need != null) {
					int left = need - countEntry.getValue();
					if (left <= 0) {
						remaining.remove(id);
					} else {
						remaining.put(id, left);
					}
				}
			}
		}
		return List.copyOf(chosen);
	}
}
