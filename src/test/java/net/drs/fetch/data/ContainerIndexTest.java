package net.drs.fetch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainerIndexTest {
	private static final Identifier OVERWORLD = Identifier.fromNamespaceAndPath("minecraft", "overworld");
	private static final Identifier IRON = Identifier.fromNamespaceAndPath("minecraft", "iron_ingot");
	private static final Identifier GOLD = Identifier.fromNamespaceAndPath("minecraft", "gold_ingot");

	@Test
	void upsertUpdatesInvertedIndexAndReplacesOldEntries() {
		ContainerIndex index = new ContainerIndex();
		ContainerKey key = new ContainerKey(OVERWORLD, new BlockPos(10, 64, 10));

		index.upsert(new ContainerRecord(
				key, "minecraft:chest",
				Map.of(ItemKey.of(IRON), 16),
				List.of(), 1000L, ContainerSourceType.OBSERVED, null, null, false
		));
		assertEquals(1, index.findByItem(IRON).size());
		assertEquals(16, index.totalCountForItem(IRON));

		// Replace chest contents with gold only
		index.upsert(new ContainerRecord(
				key, "minecraft:chest",
				Map.of(ItemKey.of(GOLD), 8),
				List.of(), 2000L, ContainerSourceType.OBSERVED, null, null, false
		));
		assertTrue(index.findByItem(IRON).isEmpty());
		assertEquals(0, index.totalCountForItem(IRON));
		assertEquals(1, index.findByItem(GOLD).size());
		assertEquals(8, index.totalCountForItem(GOLD));
	}

	@Test
	void ignoredContainersAreExcludedFromQueries() {
		ContainerIndex index = new ContainerIndex();
		ContainerKey key = new ContainerKey(OVERWORLD, new BlockPos(0, 64, 0));

		index.upsert(new ContainerRecord(
				key, "minecraft:barrel",
				Map.of(ItemKey.of(IRON), 32),
				List.of(), 1000L, ContainerSourceType.OBSERVED, null, null, true
		));
		assertTrue(index.findByItem(IRON).isEmpty());
		assertEquals(0, index.totalCountForItem(IRON));

		index.remove(key);
		assertNull(index.get(key));
	}
}
