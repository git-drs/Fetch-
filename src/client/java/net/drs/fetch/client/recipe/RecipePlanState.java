package net.drs.fetch.client.recipe;

import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.drs.fetch.recipe.plan.CraftPlanner;
import net.drs.fetch.recipe.plan.CraftTree;
import net.drs.fetch.recipe.plan.CraftPlanner.Plan;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * What the player wants to craft, the resulting recursive plan, and the bridge that selects every needed item
 * (ingredients and missing intermediates) in Fetch's {@link SearchState} so containers get highlighted.
 */
public final class RecipePlanState {
	private static final long REFRESH_MS = 500L;

	private final Map<Identifier, Integer> goals = new LinkedHashMap<>();
	private final Map<Identifier, Identifier> goalStation = new HashMap<>();
	/** Recipe ids the player pinned per goal. A goal without an entry lets the planner choose. */
	private final Map<Identifier, Set<String>> goalRecipes = new HashMap<>();
	/** Items this plan added to the search selection, with the quantity it asked for. */
	private final Map<Identifier, Integer> added = new LinkedHashMap<>();
	/** Quantities the player had selected by hand before the plan overwrote them. */
	private final Map<Identifier, Integer> priorDirect = new HashMap<>();

	private Plan<Identifier> plan = null;
	private CraftTree.Result<Identifier> tree = null;
	private long lastRefresh = 0L;
	private int planVersion = -1;
	private Map<Identifier, Integer> lastApplied = Map.of();

	public synchronized Map<Identifier, Integer> goals() {
		return Map.copyOf(goals);
	}

	public synchronized boolean hasGoals() {
		return !goals.isEmpty();
	}

	public synchronized boolean isGoal(Identifier item) {
		return goals.containsKey(item);
	}

	/** Recipe ids pinned for {@code item}; empty when the planner chooses. */
	public synchronized Set<String> pinnedRecipes(Identifier item) {
		Set<String> pinned = goalRecipes.get(item);
		return pinned == null ? Set.of() : Set.copyOf(pinned);
	}

	public synchronized Plan<Identifier> plan() {
		return plan;
	}

	/** The plan with every alternative route, as shown in the Selected tab (null when nothing is selected). */
	public synchronized CraftTree.Result<Identifier> tree() {
		return tree;
	}

	/** Click on a result: add it as a goal (using the recipe type of the tab it was clicked in) or remove it. */
	public synchronized void toggleGoal(Identifier item, Identifier station, ContainerIndex index, SearchState searchState) {
		if (goals.containsKey(item)) {
			goals.remove(item);
			goalStation.remove(item);
			goalRecipes.remove(item);
		} else {
			goals.put(item, 1);
			if (station != null) {
				goalStation.put(item, station);
			}
		}
		refresh(index, searchState, true);
	}

	/**
	 * Selects {@code item} (when it is not selected yet) and pins it to the given recipes: only their materials are
	 * selected and highlighted. An empty collection lets the planner choose again.
	 */
	public synchronized void setRecipes(Identifier item, Collection<String> recipeIds, ContainerIndex index, SearchState searchState) {
		goals.putIfAbsent(item, 1);
		if (recipeIds.isEmpty()) {
			goalRecipes.remove(item);
			goalStation.remove(item);
		} else {
			goalRecipes.put(item, new LinkedHashSet<>(recipeIds));
			for (var recipe : ClientRecipeStore.recipesFor(item)) {
				if (recipeIds.contains(recipe.id().toString())) {
					goalStation.put(item, recipe.station());
					break;
				}
			}
		}
		refresh(index, searchState, true);
	}

	public synchronized void setQuantity(Identifier item, int qty, ContainerIndex index, SearchState searchState) {
		if (!goals.containsKey(item)) {
			return;
		}
		if (qty <= 0) {
			goals.remove(item);
			goalStation.remove(item);
			goalRecipes.remove(item);
		} else {
			goals.put(item, Math.min(qty, 99_999));
		}
		refresh(index, searchState, true);
	}

	public synchronized void clear(ContainerIndex index, SearchState searchState) {
		goals.clear();
		goalStation.clear();
		goalRecipes.clear();
		refresh(index, searchState, true);
	}

	/** Called every frame; recomputes at most twice a second or when recipes/goals changed. */
	public synchronized void tick(ContainerIndex index, SearchState searchState) {
		long now = System.currentTimeMillis();
		if (now - lastRefresh >= REFRESH_MS || planVersion != ClientRecipeStore.version()) {
			refresh(index, searchState, false);
		}
	}

	private void refresh(ContainerIndex index, SearchState searchState, boolean force) {
		lastRefresh = System.currentTimeMillis();
		CraftPlanner<Identifier> planner = ClientRecipeStore.planner();
		planVersion = ClientRecipeStore.version();
		if (planner == null || goals.isEmpty()) {
			plan = null;
			tree = null;
			applyToSelection(searchState, Map.of(), force);
			return;
		}
		Map<Identifier, Integer> inventory = inventoryCounts();
		// Pinned items only select their picked recipe's direct ingredients (CraftTree), so the recursive plan,
		// which also selects what is needed to craft missing ingredients, covers the unpinned items only.
		Map<Identifier, Integer> planGoals = new LinkedHashMap<>();
		for (Map.Entry<Identifier, Integer> goal : goals.entrySet()) {
			if (!goalRecipes.containsKey(goal.getKey())) {
				planGoals.put(goal.getKey(), goal.getValue());
			}
		}
		plan = planner.plan(
				planGoals,
				item -> stock(index, inventory, item),
				goalStation::get,
				this::pinnedRecipes
		);
		// Select the planned route and every alternative way to get the missing items.
		tree = CraftTree.build(planner, plan, goals, item -> stock(index, inventory, item), this::pinnedRecipes);
		applyToSelection(searchState, tree.selection(), force);
	}

	public static int stock(ContainerIndex index, Map<Identifier, Integer> inventory, Identifier item) {
		return index.totalCountForItem(item) + inventory.getOrDefault(item, 0);
	}

	public static Map<Identifier, Integer> inventoryCounts() {
		Map<Identifier, Integer> counts = new HashMap<>();
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.player == null) {
			return counts;
		}
		Inventory inv = mc.player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (!stack.isEmpty()) {
				counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount(), Integer::sum);
			}
		}
		return counts;
	}

	private void applyToSelection(SearchState searchState, Map<Identifier, Integer> wanted, boolean force) {
		if (!force && wanted.equals(lastApplied)) {
			return;
		}
		lastApplied = Map.copyOf(wanted);

		// Undo what the previous plan selected.
		for (Identifier id : added.keySet()) {
			Integer prior = priorDirect.remove(id);
			searchState.setTarget(id, prior != null ? prior : 0);
		}
		added.clear();

		// Select every item the new plan touches: the goals, their ingredients, and the ingredients of
		// anything missing that can itself be crafted.
		Map<Identifier, Integer> direct = searchState.directSelectedItems();
		for (Map.Entry<Identifier, Integer> entry : wanted.entrySet()) {
			Identifier id = entry.getKey();
			Integer existing = direct.get(id);
			if (existing != null) {
				priorDirect.put(id, existing);
			}
			int qty = Math.max(entry.getValue(), existing != null ? existing : 0);
			searchState.setTarget(id, qty);
			added.put(id, qty);
		}
	}
}
