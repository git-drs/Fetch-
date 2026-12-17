package net.drs.fetch.query;

import net.drs.fetch.data.ContainerRecord;
import net.minecraft.resources.Identifier;

import java.util.Map;

/**
 * A container that holds one or more selected items, along with distance and match counts.
 */
public record ContainerMatch(
		ContainerRecord record,
		Map<Identifier, Integer> matchedCounts,
		int totalMatchedCount,
		double distanceSq
) {
}
