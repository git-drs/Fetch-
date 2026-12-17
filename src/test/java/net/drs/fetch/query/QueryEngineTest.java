package net.drs.fetch.query;

import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.data.ContainerSourceType;
import net.drs.fetch.data.ItemKey;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QueryEngineTest {
	private static final Identifier OVERWORLD = Identifier.fromNamespaceAndPath("minecraft", "overworld");
	private static final Identifier NETHER = Identifier.fromNamespaceAndPath("minecraft", "the_nether");
	private static final Identifier DIAMOND = Identifier.fromNamespaceAndPath("minecraft", "diamond");

	@Test
	void sortsByNearestAndQuantityModesRespectingDimensionAndDistance() {
		ContainerIndex index = new ContainerIndex();
		ContainerKey nearKey = new ContainerKey(OVERWORLD, new BlockPos(5, 64, 0));
		ContainerKey farRichKey = new ContainerKey(OVERWORLD, new BlockPos(20, 64, 0));
		ContainerKey tooFarKey = new ContainerKey(OVERWORLD, new BlockPos(100, 64, 0));
		ContainerKey netherKey = new ContainerKey(NETHER, new BlockPos(1, 64, 0));

		index.upsert(new ContainerRecord(nearKey, "chest", Map.of(ItemKey.of(DIAMOND), 2), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));
		index.upsert(new ContainerRecord(farRichKey, "chest", Map.of(ItemKey.of(DIAMOND), 64), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));
		index.upsert(new ContainerRecord(tooFarKey, "chest", Map.of(ItemKey.of(DIAMOND), 128), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));
		index.upsert(new ContainerRecord(netherKey, "chest", Map.of(ItemKey.of(DIAMOND), 99), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));

		BlockPos origin = new BlockPos(0, 64, 0);
		List<ContainerMatch> nearest = QueryEngine.findMatches(index, Set.of(DIAMOND), OVERWORLD, origin, MarkerMode.NEAREST, 64, 10);
		assertEquals(2, nearest.size());
		assertEquals(nearKey, nearest.get(0).record().key());
		assertEquals(farRichKey, nearest.get(1).record().key());

		List<ContainerMatch> quantity = QueryEngine.findMatches(index, Set.of(DIAMOND), OVERWORLD, origin, MarkerMode.QUANTITY, 64, 10);
		assertEquals(2, quantity.size());
		assertEquals(farRichKey, quantity.get(0).record().key());
		assertEquals(nearKey, quantity.get(1).record().key());
	}
}
