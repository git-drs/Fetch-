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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanningToolsTest {
	private static final Identifier OVERWORLD = Identifier.fromNamespaceAndPath("minecraft", "overworld");
	private static final Identifier OAK_LOG = Identifier.fromNamespaceAndPath("minecraft", "oak_log");
	private static final Identifier CREATE_COG = Identifier.fromNamespaceAndPath("create", "cogwheel");

	@Test
	void queryParserHandlesModTagAndTextTokens() {
		QueryParser parser = QueryParser.parse("@create #logs cog");
		assertTrue(parser.matches(CREATE_COG, "cogwheel", Set.of("minecraft:logs")));
		assertFalse(parser.matches(OAK_LOG, "oak log", Set.of("minecraft:logs")));
		assertFalse(parser.matches(CREATE_COG, "cogwheel", Set.of("minecraft:planks")));
	}

	@Test
	void quantityPlannerComputesShortfallAndRequirementFit() {
		ContainerIndex index = new ContainerIndex();
		ContainerKey c1 = new ContainerKey(OVERWORLD, new BlockPos(2, 64, 0));
		ContainerKey c2 = new ContainerKey(OVERWORLD, new BlockPos(10, 64, 0));
		ContainerKey c3 = new ContainerKey(OVERWORLD, new BlockPos(15, 64, 0));

		index.upsert(new ContainerRecord(c1, "chest", Map.of(ItemKey.of(OAK_LOG), 4), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));
		index.upsert(new ContainerRecord(c2, "chest", Map.of(ItemKey.of(OAK_LOG), 32), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));
		index.upsert(new ContainerRecord(c3, "chest", Map.of(ItemKey.of(OAK_LOG), 8), List.of(), 1L, ContainerSourceType.OBSERVED, null, null, false));

		List<QuantityPlanner.QuantityReport> reports = QuantityPlanner.computeReport(index, Map.of(OAK_LOG, 50));
		assertEquals(1, reports.size());
		assertEquals(44, reports.get(0).have());
		assertEquals(50, reports.get(0).need());
		assertEquals(6, reports.get(0).missing());

		// Requirement-fit for 30 logs should pick c2 (32 logs) alone!
		List<ContainerMatch> fit = QueryEngine.findMatches(
				index, Set.of(OAK_LOG), Map.of(OAK_LOG, 30),
				OVERWORLD, new BlockPos(0, 64, 0), MarkerMode.REQUIREMENT_FIT, 64, 10
		);
		assertEquals(1, fit.size());
		assertEquals(c2, fit.get(0).record().key());
	}

	@Test
	void searchStateTracksSelectedItemsAndTargets() {
		SearchState state = new SearchState();
		Identifier ironIngot = Identifier.fromNamespaceAndPath("minecraft", "iron_ingot");

		state.toggleItem(ironIngot);
		assertTrue(state.isSelected(ironIngot));
		assertEquals(Map.of(ironIngot, 1), state.selectedTargets());

		state.setTarget(ironIngot, 16);
		assertEquals(Map.of(ironIngot, 16), state.selectedTargets());

		state.toggleItem(ironIngot);
		assertFalse(state.isSelected(ironIngot));
		assertTrue(state.selectedTargets().isEmpty());
	}
}
