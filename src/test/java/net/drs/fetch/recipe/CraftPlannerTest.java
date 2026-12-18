package net.drs.fetch.recipe;

import net.drs.fetch.recipe.plan.CraftPlanner;
import net.drs.fetch.recipe.plan.CraftPlanner.Ingredient;
import net.drs.fetch.recipe.plan.CraftPlanner.Plan;
import net.drs.fetch.recipe.plan.CraftPlanner.PlanRecipe;
import net.drs.fetch.recipe.plan.CraftPlanner.Step;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftPlannerTest {
	private static Ingredient<String> ing(int n, String... options) {
		return new Ingredient<>(List.of(options), n);
	}

	private static CraftPlanner<String> planner() {
		List<PlanRecipe<String>> r = new ArrayList<>();
		r.add(new PlanRecipe<>("planks", "craft", "planks", 4, List.of(ing(1, "log"))));
		r.add(new PlanRecipe<>("sticks", "craft", "stick", 4, List.of(ing(2, "planks"))));
		r.add(new PlanRecipe<>("pick", "craft", "pickaxe", 1, List.of(ing(3, "iron_ingot"), ing(2, "stick"))));
		r.add(new PlanRecipe<>("smelt_ingot", "furnace", "iron_ingot", 1, List.of(ing(1, "raw_iron", "iron_ore"))));
		r.add(new PlanRecipe<>("ingot_from_block", "craft", "iron_ingot", 9, List.of(ing(1, "iron_block"))));
		r.add(new PlanRecipe<>("block", "craft", "iron_block", 1, List.of(ing(9, "iron_ingot"))));
		return new CraftPlanner<>(r, Comparator.comparing(Object::toString));
	}

	@Test
	void plansMissingIntermediatesAndAvoidsUnpackingBlocks() {
		Map<String, Integer> stock = new HashMap<>(Map.of("log", 1, "raw_iron", 1));
		Plan<String> plan = planner().plan(Map.of("pickaxe", 1), k -> stock.getOrDefault(k, 0), null);
		List<String> ids = plan.steps().stream().map(s -> s.recipe().id()).toList();
		assertTrue(ids.containsAll(List.of("planks", "sticks", "smelt_ingot", "pick")));
		assertFalse(ids.contains("ingot_from_block"));
		assertTrue(ids.indexOf("planks") < ids.indexOf("sticks"));
		assertTrue(ids.indexOf("sticks") < ids.indexOf("pick"));
		assertFalse(plan.complete());
		assertEquals(3, plan.allItemQuantities().get("iron_ingot"));
	}

	@Test
	void usesStockInsteadOfCrafting() {
		Map<String, Integer> stock = Map.of("iron_ingot", 3, "stick", 2);
		Plan<String> plan = planner().plan(Map.of("pickaxe", 1), k -> stock.getOrDefault(k, 0), null);
		assertEquals(1, plan.steps().size());
		Step<String> only = plan.steps().get(0);
		assertEquals("pick", only.recipe().id());
		assertTrue(plan.complete());
	}

	@Test
	void pinnedGoalUsesOnlyThePinnedRecipe() {
		Map<String, Integer> stock = new HashMap<>(Map.of("iron_block", 1, "raw_iron", 9));
		// Without a pin the planner would use whatever suits the stock; the pin forces the block unpacking recipe.
		Plan<String> plan = planner().plan(Map.of("iron_ingot", 9), k -> stock.getOrDefault(k, 0), null,
				k -> "iron_ingot".equals(k) ? java.util.Set.of("ingot_from_block") : java.util.Set.of());
		List<String> ids = plan.steps().stream().map(s -> s.recipe().id()).toList();
		assertEquals(List.of("ingot_from_block"), ids);
	}

	@Test
	void pinnedRecipeIsIgnoredWhenItDoesNotExist() {
		Map<String, Integer> stock = new HashMap<>(Map.of("raw_iron", 2));
		Plan<String> plan = planner().plan(Map.of("iron_ingot", 2), k -> stock.getOrDefault(k, 0), null,
				k -> java.util.Set.of("missing"));
		List<String> ids = plan.steps().stream().map(s -> s.recipe().id()).toList();
		assertEquals(List.of("smelt_ingot"), ids);
	}
}
