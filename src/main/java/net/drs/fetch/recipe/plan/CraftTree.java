package net.drs.fetch.recipe.plan;

import net.drs.fetch.recipe.plan.CraftPlanner.Ingredient;
import net.drs.fetch.recipe.plan.CraftPlanner.Plan;
import net.drs.fetch.recipe.plan.CraftPlanner.PlanRecipe;
import net.drs.fetch.recipe.plan.CraftPlanner.Step;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Turns a {@link Plan} into what the Selected tab shows and what Fetch selects in the world.
 *
 * <p>The planner commits to one recipe (and one item per ingredient slot). That is the best route for the player,
 * but it hides other ways to get the same item, such as sugar from sugar cane when the plan chose honey bottles.
 * This class keeps the planner's choice as the primary route and adds every other way:</p>
 * <ul>
 *   <li>every other recipe of an item the player is short of is selected, best routes first
 *       (routes whose materials the player already owns come before routes that need more crafting),</li>
 *   <li>every item an ingredient slot accepts is selected, owned ones first, and</li>
 *   <li>anything short that can itself be crafted is expanded again, recursively.</li>
 * </ul>
 * Only the picked item and its direct materials are listed as rows; everything deeper is selected but not listed.
 * Pure Java (no Minecraft types) so it can be unit tested.
 */
public final class CraftTree<K> {
	/** How deep materials are expanded into their own materials. */
	static final int MAX_DEPTH = 8;
	/** Depth of the rows listed in the tree: the materials of the picked item. Anything deeper is only selected. */
	static final int LISTED_DEPTH = 1;
	/** Items accepted by one slot that are selected (best first). */
	static final int MAX_OPTIONS = 8;
	/** Hard cap on the number of selected items so tags with many members cannot flood the selection. */
	static final int MAX_SELECTED = 160;

	public enum Kind { GOAL, MATERIAL, ALTERNATIVE }

	/** OK: enough in stock. CRAFTED: short but craftable (materials listed below). MISSING: short and not craftable. */
	public enum State { OK, MISSING, CRAFTED }

	/**
	 * One row of the tree.
	 *
	 * @param station     ALTERNATIVE rows only: the recipe type (crafting table, furnace, ...) of that other route
	 * @param alsoAccepts MATERIAL rows only: other items the same ingredient slot accepts (not listed as rows)
	 * @param last        no later row with the same indent follows (draws the tree connector)
	 */
	public record Node<K>(Kind kind, K item, int need, int depth, State state, boolean last, Object station, List<K> alsoAccepts) {
	}

	/** {@code selection} is every item to highlight with the quantity wanted, primary route and alternatives. */
	public record Result<K>(List<Node<K>> nodes, Map<K, Integer> selection) {
	}

	private record Route<K>(PlanRecipe<K> recipe, int crafts) {
	}

	public static <K> Result<K> build(CraftPlanner<K> planner, Plan<K> plan, Map<K, Integer> goals, ToIntFunction<K> stock) {
		return build(planner, plan, goals, stock, k -> Set.of());
	}

	/**
	 * @param pinnedRecipes recipe ids the player picked per goal; a pinned goal only selects the materials of those
	 *                      recipes (an empty set means every recipe is considered). Ids that no longer exist are ignored.
	 */
	public static <K> Result<K> build(CraftPlanner<K> planner, Plan<K> plan, Map<K, Integer> goals, ToIntFunction<K> stock,
									  Function<K, Set<String>> pinnedRecipes) {
		return new CraftTree<>(planner, plan, stock, pinnedRecipes).run(goals);
	}

	private final CraftPlanner<K> planner;
	private final Plan<K> plan;
	private final ToIntFunction<K> stock;
	private final Function<K, Set<String>> pinnedRecipes;
	private final Map<K, Step<K>> stepByResult = new HashMap<>();
	private final Map<K, Integer> selection = new LinkedHashMap<>();
	private final Set<K> selectExpanded = new HashSet<>();
	private final List<Node<K>> nodes = new ArrayList<>();

	private CraftTree(CraftPlanner<K> planner, Plan<K> plan, ToIntFunction<K> stock, Function<K, Set<String>> pinnedRecipes) {
		this.planner = planner;
		this.plan = plan;
		this.stock = stock;
		this.pinnedRecipes = pinnedRecipes != null ? pinnedRecipes : k -> Set.of();
		for (Step<K> step : plan.steps()) {
			stepByResult.putIfAbsent(step.recipe().result(), step);
		}
	}

	private Result<K> run(Map<K, Integer> goals) {
		// The plan's own selection always stays complete, whatever the cap does to alternatives.
		selection.putAll(plan.allItemQuantities());
		for (Map.Entry<K, Integer> goal : goals.entrySet()) {
			select(goal.getKey(), goal.getValue());
			nodes.add(new Node<>(Kind.GOAL, goal.getKey(), goal.getValue(), 0, stateOf(goal.getKey(), goal.getValue()), false, null, List.of()));
			List<PlanRecipe<K>> pinned = goalsPinned(goal.getKey(), planner.recipesFor(goal.getKey()));
			if (pinned != null) {
				expandPinned(goal.getKey(), goal.getValue(), pinned);
			} else {
				expand(goal.getKey(), goal.getValue(), 1, new LinkedHashSet<>());
			}
		}
		return new Result<>(markLast(nodes), Map.copyOf(selection));
	}

	private void select(K item, int need) {
		if (need <= 0) {
			return;
		}
		Integer existing = selection.get(item);
		if (existing != null) {
			if (need > existing) {
				selection.put(item, need);
			}
		} else if (selection.size() < MAX_SELECTED) {
			selection.put(item, need);
		}
	}

	private boolean isShort(K item, int need) {
		return stepByResult.containsKey(item) || stock.applyAsInt(item) < need;
	}

	private State stateOf(K item, int need) {
		if (!isShort(item, need)) {
			return State.OK;
		}
		return planner.recipesFor(item).isEmpty() ? State.MISSING : State.CRAFTED;
	}

	// ---------------------------------------------------------------- expansion

	/** Lists the direct materials of {@code item} when the player is short of it; deeper levels are only selected. */
	private void expand(K item, int need, int depth, Set<K> path) {
		if (depth > MAX_DEPTH || !isShort(item, need) || selection.size() >= MAX_SELECTED && !selection.containsKey(item)) {
			return;
		}
		List<PlanRecipe<K>> recipes = planner.recipesFor(item);
		// Depth 1 is only ever a picked item (goal); deeper levels go through selectExpand.
		List<PlanRecipe<K>> pinned = depth == 1 ? goalsPinned(item, recipes) : null;
		if (pinned != null) {
			recipes = pinned;
		}
		if (recipes.isEmpty() || !path.add(item)) {
			return;
		}
		Step<K> step = stepByResult.get(item);
		List<Route<K>> routes = routes(item, need, recipes, step, path);

		for (int r = 0; r < routes.size(); r++) {
			Route<K> route = routes.get(r);
			// Only the picked item's own route is listed, as its direct materials. Other routes and the
			// materials of missing materials are still selected in the world, just not shown as rows.
			boolean listed = depth == LISTED_DEPTH && r == 0;
			boolean primary = r == 0 && step != null && route.recipe().id().equals(step.recipe().id());
			List<Ingredient<K>> slots = route.recipe().ingredients();
			for (int i = 0; i < slots.size(); i++) {
				Ingredient<K> slot = slots.get(i);
				int childNeed = route.crafts() * slot.count();
				List<K> options = orderedOptions(slot, childNeed, path);
				if (options.isEmpty()) {
					continue;
				}
				K shown = options.get(0);
				if (primary && i < step.chosenInputs().size()) {
					// Keep the planner's pick unless another accepted item is clearly easier to get right now.
					K pick = step.chosenInputs().get(i);
					if (pick != null && options.contains(pick) && rankOf(pick, childNeed) <= rankOf(shown, childNeed)) {
						shown = pick;
					}
				}
				for (K option : options) {
					select(option, childNeed);
				}
				if (listed) {
					List<K> also = new ArrayList<>(options);
					also.remove(shown);
					nodes.add(new Node<>(Kind.MATERIAL, shown, childNeed, depth, stateOf(shown, childNeed), false, null, List.copyOf(also)));
				}
				selectExpand(shown, childNeed, depth + 1, path);
				// Other accepted items that are short are not rows, but their own materials are still selected.
				for (K option : options) {
					if (!option.equals(shown)) {
						selectExpand(option, childNeed, depth + 1, path);
					}
				}
			}
		}
		path.remove(item);
	}

	/**
	 * A pinned item selects only the direct ingredients of the recipes the player picked: nothing is expanded into
	 * the materials of missing ingredients (no logs for planks, no blocks for ingots).
	 */
	private void expandPinned(K item, int need, List<PlanRecipe<K>> recipes) {
		if (stock.applyAsInt(item) >= need) {
			return;
		}
		for (int r = 0; r < recipes.size(); r++) {
			PlanRecipe<K> recipe = recipes.get(r);
			int perCraft = Math.max(1, recipe.resultCount());
			int crafts = (need + perCraft - 1) / perCraft;
			for (Ingredient<K> slot : recipe.ingredients()) {
				int childNeed = crafts * slot.count();
				List<K> options = orderedOptions(slot, childNeed, Set.of(item));
				if (options.isEmpty()) {
					continue;
				}
				for (K option : options) {
					select(option, childNeed);
				}
				if (r == 0) {
					K shown = options.get(0);
					List<K> also = new ArrayList<>(options);
					also.remove(shown);
					nodes.add(new Node<>(Kind.MATERIAL, shown, childNeed, 1, stateOf(shown, childNeed), false, null, List.copyOf(also)));
				}
			}
		}
	}

	/** The recipes the player pinned for a picked item, or null when it is not pinned (or the pins no longer exist). */
	private List<PlanRecipe<K>> goalsPinned(K item, List<PlanRecipe<K>> recipes) {
		Set<String> pinned = pinnedRecipes.apply(item);
		if (pinned == null || pinned.isEmpty()) {
			return null;
		}
		List<PlanRecipe<K>> only = new ArrayList<>();
		for (PlanRecipe<K> recipe : recipes) {
			if (pinned.contains(recipe.id())) {
				only.add(recipe);
			}
		}
		return only.isEmpty() ? null : only;
	}

	/** Selection only: selects the materials of every recipe of a short item (no tree rows). */
	private void selectExpand(K item, int need, int depth, Set<K> path) {
		if (depth > MAX_DEPTH || selection.size() >= MAX_SELECTED || stock.applyAsInt(item) >= need
				|| path.contains(item) || !selectExpanded.add(item)) {
			return;
		}
		List<PlanRecipe<K>> recipes = planner.recipesFor(item);
		if (recipes.isEmpty()) {
			return;
		}
		path.add(item);
		for (Route<K> route : routes(item, need, recipes, null, path)) {
			for (Ingredient<K> slot : route.recipe().ingredients()) {
				int childNeed = route.crafts() * slot.count();
				List<K> options = orderedOptions(slot, childNeed, path);
				for (K option : options) {
					select(option, childNeed);
				}
				for (K option : options) {
					selectExpand(option, childNeed, depth + 1, path);
				}
			}
		}
		path.remove(item);
	}

	/**
	 * Every usable recipe of {@code item}, best first. The planner's own recipe (when it crafts the item) leads;
	 * the rest are ordered by how many ingredient slots the player cannot cover right now, so routes made of things
	 * the player owns come first.
	 */
	private List<Route<K>> routes(K item, int need, List<PlanRecipe<K>> recipes, Step<K> step, Set<K> path) {
		List<Route<K>> out = new ArrayList<>();
		for (PlanRecipe<K> recipe : recipes) {
			if (blockedByPath(recipe, path)) {
				continue;
			}
			int perCraft = Math.max(1, recipe.resultCount());
			out.add(new Route<>(recipe, (need + perCraft - 1) / perCraft));
		}
		String primaryId = step == null ? null : step.recipe().id();
		out.sort(Comparator
				.comparingInt((Route<K> route) -> route.recipe().id().equals(primaryId) ? 0 : 1)
				.thenComparingInt(route -> uncoveredSlots(route))
				.thenComparingInt(route -> route.recipe().ingredients().size())
				.thenComparing(route -> route.recipe().id()));
		return out;
	}

	private boolean blockedByPath(PlanRecipe<K> recipe, Set<K> path) {
		for (Ingredient<K> slot : recipe.ingredients()) {
			if (!slot.options().isEmpty() && path.containsAll(slot.options())) {
				return true;
			}
		}
		return false;
	}

	private int uncoveredSlots(Route<K> route) {
		int uncovered = 0;
		for (Ingredient<K> slot : route.recipe().ingredients()) {
			int needed = route.crafts() * slot.count();
			boolean covered = false;
			for (K option : slot.options()) {
				if (stock.applyAsInt(option) >= needed) {
					covered = true;
					break;
				}
			}
			if (!covered) {
				uncovered++;
			}
		}
		return uncovered;
	}

	/**
	 * Lower is easier: 0 enough in stock, 1 some in stock, 2 craftable right now from owned materials,
	 * 3 not craftable (gather it), 4 craftable but its materials are missing too.
	 */
	private int rankOf(K option, int needed) {
		int have = stock.applyAsInt(option);
		if (have >= needed) {
			return 0;
		}
		if (have > 0) {
			return 1;
		}
		List<PlanRecipe<K>> recipes = planner.recipesFor(option);
		if (recipes.isEmpty()) {
			return 3;
		}
		for (PlanRecipe<K> recipe : recipes) {
			int perCraft = Math.max(1, recipe.resultCount());
			if (uncoveredSlots(new Route<>(recipe, (needed + perCraft - 1) / perCraft)) == 0) {
				return 2;
			}
		}
		return 4;
	}

	/** Items a slot accepts, easiest first (see {@link #rankOf}). */
	private List<K> orderedOptions(Ingredient<K> slot, int needed, Set<K> path) {
		List<K> options = new ArrayList<>();
		for (K option : slot.options()) {
			if (!path.contains(option)) {
				options.add(option);
			}
		}
		Map<K, Integer> rank = new HashMap<>();
		for (K option : options) {
			rank.put(option, rankOf(option, needed) * 1_000_000 - Math.min(stock.applyAsInt(option), 999_999));
		}
		options.sort(Comparator.comparingInt(rank::get));
		return options.size() > MAX_OPTIONS ? new ArrayList<>(options.subList(0, MAX_OPTIONS)) : options;
	}

	/** Sets {@code last} on every row that has no following sibling at its indent. */
	private static <K> List<Node<K>> markLast(List<Node<K>> list) {
		List<Node<K>> out = new ArrayList<>(list.size());
		for (int i = 0; i < list.size(); i++) {
			Node<K> n = list.get(i);
			boolean last = true;
			for (int j = i + 1; j < list.size(); j++) {
				int d = list.get(j).depth();
				if (d < n.depth() || n.depth() == 0 && d == 0) {
					break;
				}
				if (d == n.depth()) {
					last = false;
					break;
				}
			}
			out.add(new Node<>(n.kind(), n.item(), n.need(), n.depth(), n.state(), last, n.station(), n.alsoAccepts()));
		}
		return List.copyOf(out);
	}
}
