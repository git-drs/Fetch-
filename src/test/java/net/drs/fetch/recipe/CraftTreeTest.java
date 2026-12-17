package net.drs.fetch.recipe;

import net.drs.fetch.recipe.plan.CraftPlanner;
import net.drs.fetch.recipe.plan.CraftPlanner.Ingredient;
import net.drs.fetch.recipe.plan.CraftPlanner.Plan;
import net.drs.fetch.recipe.plan.CraftPlanner.PlanRecipe;
import net.drs.fetch.recipe.plan.CraftTree;
import net.drs.fetch.recipe.plan.CraftTree.Kind;
import net.drs.fetch.recipe.plan.CraftTree.Node;
import net.drs.fetch.recipe.plan.CraftTree.Result;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftTreeTest {
	private static Ingredient<String> ing(int n, String... options) {
		return new Ingredient<>(List.of(options), n);
	}

	private static CraftPlanner<String> planner() {
		List<PlanRecipe<String>> r = new ArrayList<>();
		r.add(new PlanRecipe<>("cake", "table", "cake", 1, List.of(ing(2, "sugar"), ing(1, "egg"))));
		r.add(new PlanRecipe<>("sugar_honey", "table", "sugar", 3, List.of(ing(1, "honey_bottle"))));
		r.add(new PlanRecipe<>("sugar_cane", "table", "sugar", 1, List.of(ing(1, "sugar_cane"))));
		r.add(new PlanRecipe<>("stick", "table", "stick", 4, List.of(ing(2, "oak_planks", "spruce_planks"))));
		r.add(new PlanRecipe<>("oak_planks", "table", "oak_planks", 4, List.of(ing(1, "oak_log"))));
		r.add(new PlanRecipe<>("spruce_planks", "table", "spruce_planks", 4, List.of(ing(1, "spruce_log"))));
		return new CraftPlanner<>(r, Comparator.comparing(Object::toString));
	}

	private static Result<String> build(Map<String, Integer> goals, Map<String, Integer> stock) {
		CraftPlanner<String> planner = planner();
		Plan<String> plan = planner.plan(goals, s -> stock.getOrDefault(s, 0), s -> null);
		return CraftTree.build(planner, plan, goals, s -> stock.getOrDefault(s, 0));
	}

	private static List<String> materials(Result<String> result) {
		List<String> out = new ArrayList<>();
		for (Node<String> node : result.nodes()) {
			if (node.kind() == Kind.MATERIAL) {
				out.add(node.item());
			}
		}
		return out;
	}

	@Test
	void everyWayToMakeAMissingItemIsSelected() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);
		Result<String> result = build(goals, Map.of("egg", 1, "honey_bottle", 1));

		// The planner uses the honey bottle the player owns, but sugar cane is selected and listed too.
		assertTrue(result.selection().containsKey("honey_bottle"));
		assertTrue(result.selection().containsKey("sugar_cane"));
		assertTrue(result.nodes().stream().anyMatch(n -> n.kind() == Kind.ALTERNATIVE));
	}

	@Test
	void routeMadeOfOwnedMaterialsComesFirst() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);

		List<String> withCane = materials(build(goals, Map.of("egg", 1, "sugar_cane", 2)));
		assertEquals("sugar_cane", withCane.get(withCane.indexOf("sugar") + 1));

		List<String> withHoney = materials(build(goals, Map.of("egg", 1, "honey_bottle", 1)));
		assertEquals("honey_bottle", withHoney.get(withHoney.indexOf("sugar") + 1));
	}

	@Test
	void allItemsAnIngredientSlotAcceptsAreSelected() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("stick", 4);
		Result<String> result = build(goals, Map.of("spruce_log", 1));

		assertTrue(result.selection().containsKey("oak_planks"));
		assertTrue(result.selection().containsKey("spruce_planks"));
		assertTrue(result.selection().containsKey("oak_log"));
		assertTrue(result.selection().containsKey("spruce_log"));
		// The planks that can be crafted from the logs the player owns are the ones shown as the material.
		assertEquals("spruce_planks", materials(result).get(0));
	}

	@Test
	void nothingIsExpandedWhenEverythingIsOwned() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);
		Result<String> result = build(goals, Map.of("egg", 1, "sugar", 5));
		assertTrue(result.nodes().stream().noneMatch(n -> n.kind() == Kind.ALTERNATIVE));
		assertTrue(!result.selection().containsKey("sugar_cane"));
	}
}
