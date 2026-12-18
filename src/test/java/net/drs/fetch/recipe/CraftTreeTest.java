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
	void everyWayToMakeAMissingItemIsSelectedButNotListed() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);
		Result<String> result = build(goals, Map.of("egg", 1, "honey_bottle", 1));

		// Both ways to make sugar are selected, so containers holding either are highlighted...
		assertTrue(result.selection().containsKey("honey_bottle"));
		assertTrue(result.selection().containsKey("sugar_cane"));
		// ...but the tree lists no "or" routes and no recipe of the missing sugar.
		assertTrue(result.nodes().stream().noneMatch(n -> n.kind() == Kind.ALTERNATIVE));
		assertEquals(List.of("sugar", "egg"), materials(result));
	}

	@Test
	void onlyTheDirectMaterialsOfThePickedItemAreListed() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);
		Result<String> result = build(goals, Map.of());

		assertEquals(List.of("sugar", "egg"), materials(result));
		assertTrue(result.nodes().stream().allMatch(n -> n.depth() <= 1));
		// Sugar is short but craftable, so it is marked as crafted rather than expanded.
		assertEquals(CraftTree.State.CRAFTED, result.nodes().stream().filter(n -> "sugar".equals(n.item())).findFirst().orElseThrow().state());
		// Its raw materials are still selected in the world.
		assertTrue(result.selection().containsKey("sugar_cane"));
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

	@Test
	void pinnedRecipeOnlySelectsItsOwnMaterials() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("sugar", 3);
		CraftPlanner<String> planner = planner();
		Plan<String> plan = planner.plan(goals, s -> 0, s -> null, k -> java.util.Set.of("sugar_cane"));
		Result<String> result = CraftTree.build(planner, plan, goals, s -> 0, k -> java.util.Set.of("sugar_cane"));

		assertTrue(result.selection().containsKey("sugar_cane"));
		assertTrue(!result.selection().containsKey("honey_bottle"));
		assertEquals(List.of("sugar_cane"), materials(result));
	}

	@Test
	void severalPinnedRecipesSelectEachOnesMaterials() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("sugar", 3);
		CraftPlanner<String> planner = planner();
		java.util.Set<String> both = java.util.Set.of("sugar_cane", "sugar_honey");
		Plan<String> plan = planner.plan(goals, s -> 0, s -> null, k -> both);
		Result<String> result = CraftTree.build(planner, plan, goals, s -> 0, k -> both);

		assertTrue(result.selection().containsKey("sugar_cane"));
		assertTrue(result.selection().containsKey("honey_bottle"));
	}

	@Test
	void unknownPinnedRecipeFallsBackToEveryRecipe() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("sugar", 1);
		CraftPlanner<String> planner = planner();
		Plan<String> plan = planner.plan(goals, s -> 0, s -> null, k -> java.util.Set.of("gone"));
		Result<String> result = CraftTree.build(planner, plan, goals, s -> 0, k -> java.util.Set.of("gone"));

		assertTrue(result.selection().containsKey("sugar_cane"));
		assertTrue(result.selection().containsKey("honey_bottle"));
	}

	@Test
	void pinnedItemSelectsOnlyItsDirectIngredientsNotWhatMissingOnesNeed() {
		Map<String, Integer> goals = new LinkedHashMap<>();
		goals.put("cake", 1);
		CraftPlanner<String> planner = planner();
		java.util.Set<String> pin = java.util.Set.of("cake");
		Plan<String> plan = planner.plan(Map.of(), s -> 0, s -> null);
		Result<String> result = CraftTree.build(planner, plan, goals, s -> 0, k -> pin);

		assertEquals(java.util.Set.of("cake", "sugar", "egg"), result.selection().keySet());
	}
}
