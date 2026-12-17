package net.drs.fetch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndexTransferTest {
	private static final Identifier OVERWORLD = Identifier.fromNamespaceAndPath("minecraft", "overworld");
	private static final Identifier EMERALD = Identifier.fromNamespaceAndPath("minecraft", "emerald");

	@Test
	void exportAndImportPreservesGroupsAndMarksImportedTrust() {
		ContainerIndex source = new ContainerIndex();
		ContainerKey key = new ContainerKey(OVERWORLD, new BlockPos(12, 70, -4));
		source.upsert(new ContainerRecord(
				key, "minecraft:chest", Map.of(ItemKey.of(EMERALD), 27),
				List.of(), 1000L, ContainerSourceType.OBSERVED, "Vault", "Gems", false
		));

		String json = IndexTransfer.exportJson(source, "Vault");
		ContainerIndex target = new ContainerIndex();
		int count = IndexTransfer.importJson(json, target);

		assertEquals(1, count);
		ContainerRecord imported = target.get(key);
		assertNotNull(imported);
		assertEquals(ContainerSourceType.IMPORTED, imported.source());
		assertEquals("Vault", imported.groupId());
		assertEquals("Gems", imported.customLabel());
		assertEquals(27, target.totalCountForItem(EMERALD));
		assertTrue(target.groups().contains("Vault"));
	}
}
