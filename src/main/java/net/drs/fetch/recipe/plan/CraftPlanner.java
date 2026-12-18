package net.drs.fetch.recipe.plan;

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
 * Pure-Java recursive crafting planner. It has no Minecraft dependencies so it can be unit tested on its own.
 *
 * <p>Given goal items, the stock the player has, and every known recipe, it works out which recipes to run
 * (grouped later by station), which base materials still have to be gathered, and the quantity of every item
 * involved so the caller can select all of them.</p>
 *
 * @param <K> item key type (Identifier in game, String in tests)
 */
public final class CraftPlanner<K> {
	private static final int MAX_DEPTH = 24;

	/** One ingredient slot: any of {@code options} satisfies it, {@code count} are consumed per craft. */
	public record Ingredient<K>(List<K> options, int count) {
	}

	/** A recipe the planner may use. {@code station} is the group key (crafting table, furnace, ...). */
	public record PlanRecipe<K>(String id, Object station, K result, int resultCount, List<Ingredient<K>> ingredients) {
	}

	/** A recipe that must be run {@code crafts} times. */
	public record Step<K>(PlanRecipe<K> recipe, int crafts, List<K> chosenInputs) {
		public int produced() {
			return crafts * recipe.resultCount();
		}
	}

	/** Need versus stock for one item. */
	public record Requirement<K>(K item, int need, int have, int missing) {
	}

	public record Plan<K>(
			Map<K, Integer> goals,
			List<Step<K>> steps,
			List<Requirement<K>> rawMaterials,
			Map<K, Integer> allItemQuantities
	) {
		public boolean complete() {
			for (Requirement<K> r : rawMaterials) {
				if (r.missing() > 0) {
					return false;
				}
			}
			return true;
		}
	}

	private final Map<K, List<PlanRecipe<K>>> byResult = new HashMap<>();
	private final Map<K, Integer> tier = new HashMap<>();
	private final Comparator<Object> stationOrder;

	public CraftPlanner(List<PlanRecipe<K>> recipes, Comparator<Object> stationOrder) {
		this.stationOrder = stationOrder;
		for (PlanRecipe<K> recipe : recipes) {
			byResult.computeIfAbsent(recipe.result(), k -> new ArrayList<>()).add(recipe);
		}
		computeTiers();
	}

	public boolean isCraftable(K item) {
		return byResult.containsKey(item);
	}

	public List<PlanRecipe<K>> recipesFor(K item) {
		return byResult.getOrDefault(item, List.of());
	}

	/**
	 * Tier = how many crafting hops an item is away from things that cannot be crafted. Compression recipes
	 * (ingots from a block) never lower the tier, which is how the planner avoids unpacking blocks to make
	 * ingots and avoids loops.
	 */
	private void computeTiers() {
		Map<K, Integer> t = new HashMap<>();
		boolean changed = true;
		int guard = 0;
		while (changed && guard++ < 64) {
			changed = false;
			for (Map.Entry<K, List<PlanRecipe<K>>> entry : byResult.entrySet()) {
				int best = Integer.MAX_VALUE;
				for (PlanRecipe<K> recipe : entry.getValue()) {
					int worst = 0;
					boolean known = true;
					for (Ingredient<K> ing : recipe.ingredients()) {
						int cheapest = Integer.MAX_VALUE;
						for (K option : ing.options()) {
							int ot = byResult.containsKey(option) ? t.getOrDefault(option, Integer.MAX_VALUE) : 0;
							cheapest = Math.min(cheapest, ot);
						}
						if (cheapest == Integer.MAX_VALUE) {
							known = false;
							break;
						}
						worst = Math.max(worst, cheapest);
					}
					if (known) {
						best = Math.min(best, worst + 1);
					}
				}
				Integer old = t.get(entry.getKey());
				if (best != Integer.MAX_VALUE && (old == null || best < old)) {
					t.put(entry.getKey(), best);
					changed = true;
				}
			}
		}
		tier.putAll(t);
	}

	private int tierOf(K item) {
		return byResult.containsKey(item) ? tier.getOrDefault(item, 0) : 0;
	}

	/**
	 * @param goals            wanted items and quantities
	 * @param stock            how many of an item the player owns (containers + inventory)
	 * @param preferredStation optional station to prefer for the top level goals (the tab the player clicked in)
	 */
	public Plan<K> plan(Map<K, Integer> goals, ToIntFunction<K> stock, Function<K, Object> preferredStation) {
		return plan(goals, stock, preferredStation, k -> Set.of());
	}

	/**
	 * Same as {@link #plan(Map, ToIntFunction, Function)} but a goal can be pinned to specific recipes.
	 *
	 * @param pinnedRecipes recipe ids the player picked for a goal; an empty set means "choose automatically".
	 *                      Pinned ids that no longer exist are ignored.
	 */
	public Plan<K> plan(Map<K, Integer> goals, ToIntFunction<K> stock, Function<K, Object> preferredStation,
						Function<K, Set<String>> pinnedRecipes) {
		Run run = new Run(stock, preferredStation, pinnedRecipes);
		for (Map.Entry<K, Integer> goal : goals.entrySet()) {
			if (goal.getValue() > 0) {
				run.require(goal.getKey(), goal.getValue(), new LinkedHashSet<>(), 0, true);
			}
		}
		return run.finish(goals);
	}

	private final class Run {
		private final ToIntFunction<K> stock;
		private final Function<K, Object> preferredStation;
		private final Function<K, Set<String>> pinnedRecipes;
		private final Map<K, Integer> reserved = new HashMap<>();
		private final Map<K, Integer> surplus = new HashMap<>();
		private final Map<K, Integer> totalNeed = new LinkedHashMap<>();
		private final Map<K, Integer> rawNeed = new LinkedHashMap<>();
		private final Map<String, Integer> crafts = new LinkedHashMap<>();
		private final Map<String, PlanRecipe<K>> usedRecipes = new LinkedHashMap<>();
		private final Map<String, List<K>> chosen = new HashMap<>();
		private final Map<String, Set<String>> dependsOn = new HashMap<>();
		private final Map<K, Set<String>> producedBy = new HashMap<>();

		Run(ToIntFunction<K> stock, Function<K, Object> preferredStation, Function<K, Set<String>> pinnedRecipes) {
			this.stock = stock;
			this.preferredStation = preferredStation;
			this.pinnedRecipes = pinnedRecipes != null ? pinnedRecipes : k -> Set.of();
		}

		private int free(K item) {
			return Math.max(0, stock.applyAsInt(item) - reserved.getOrDefault(item, 0));
		}

		/** Returns the id of the recipe used to craft (if any) via {@link #lastCraftedBy}. */
		void require(K item, int qty, Set<K> path, int depth, boolean topLevel) {
			if (qty <= 0) {
				return;
			}
			totalNeed.merge(item, qty, Integer::sum);

			int fromSurplus = Math.min(qty, surplus.getOrDefault(item, 0));
			if (fromSurplus > 0) {
				surplus.merge(item, -fromSurplus, Integer::sum);
				qty -= fromSurplus;
			}
			int fromStock = Math.min(qty, free(item));
			if (fromStock > 0) {
				reserved.merge(item, fromStock, Integer::sum);
				qty -= fromStock;
			}
			if (qty <= 0) {
				return;
			}

			PlanRecipe<K> recipe = depth >= MAX_DEPTH || path.contains(item) ? null : pickRecipe(item, path, topLevel);
			if (recipe == null) {
				rawNeed.merge(item, qty, Integer::sum);
				return;
			}

			int perCraft = Math.max(1, recipe.resultCount());
			int times = (qty + perCraft - 1) / perCraft;
			int extra = times * perCraft - qty;
			if (extra > 0) {
				surplus.merge(item, extra, Integer::sum);
			}

			boolean firstUse = !usedRecipes.containsKey(recipe.id());
			crafts.merge(recipe.id(), times, Integer::sum);
			usedRecipes.putIfAbsent(recipe.id(), recipe);
			producedBy.computeIfAbsent(item, k -> new LinkedHashSet<>()).add(recipe.id());

			Set<K> nextPath = new LinkedHashSet<>(path);
			nextPath.add(item);
			List<K> picks = chosen.computeIfAbsent(recipe.id(), k -> new ArrayList<>());
			for (int i = 0; i < recipe.ingredients().size(); i++) {
				Ingredient<K> ing = recipe.ingredients().get(i);
				K pick = chooseOption(ing, nextPath, times * ing.count());
				if (firstUse) {
					picks.add(pick);
				}
				if (pick == null) {
					continue;
				}
				require(pick, times * ing.count(), nextPath, depth + 1, false);
				// remember dependency edges (ingredient producers -> this recipe) for ordering
				Set<String> deps = dependsOn.computeIfAbsent(recipe.id(), k -> new LinkedHashSet<>());
				Set<String> makers = producedBy.get(pick);
				if (makers != null) {
					deps.addAll(makers);
				}
			}
		}

		/** Prefers an option already in stock, then one that is craftable to a lower tier, then the first listed. */
		private K chooseOption(Ingredient<K> ing, Set<K> path, int needed) {
			K best = null;
			int bestScore = Integer.MIN_VALUE;
			for (K option : ing.options()) {
				if (path.contains(option)) {
					continue;
				}
				int have = free(option) + surplus.getOrDefault(option, 0);
				int score;
				if (have >= needed) {
					score = 3_000_000 + Math.min(have, 2_000_000);
				} else if (have > 0) {
					score = 2_000_000 + have;
				} else if (!byResult.containsKey(option)) {
					score = 1_000_000;
				} else {
					score = 500_000 - tierOf(option);
				}
				if (score > bestScore) {
					bestScore = score;
					best = option;
				}
			}
			return best;
		}

		private PlanRecipe<K> pickRecipe(K item, Set<K> path, boolean topLevel) {
			List<PlanRecipe<K>> all = byResult.get(item);
			if (all == null || all.isEmpty()) {
				return null;
			}
			int itemTier = tierOf(item);
			Object wanted = topLevel && preferredStation != null ? preferredStation.apply(item) : null;

			List<PlanRecipe<K>> candidates = new ArrayList<>();
			for (PlanRecipe<K> recipe : all) {
				if (usesAny(recipe, path)) {
					continue;
				}
				if (!topLevel && recipeTier(recipe) >= itemTier) {
					continue; // does not make progress (e.g. unpacking a storage block)
				}
				candidates.add(recipe);
			}
			if (candidates.isEmpty() && topLevel) {
				for (PlanRecipe<K> recipe : all) {
					if (!usesAny(recipe, path)) {
						candidates.add(recipe);
					}
				}
			}
			if (topLevel) {
				// A goal pinned to specific recipes only uses those (when they still exist).
				Set<String> pinned = pinnedRecipes.apply(item);
				if (pinned != null && !pinned.isEmpty()) {
					List<PlanRecipe<K>> only = new ArrayList<>();
					for (PlanRecipe<K> recipe : candidates) {
						if (pinned.contains(recipe.id())) {
							only.add(recipe);
						}
					}
					if (!only.isEmpty()) {
						candidates = only;
					}
				}
			}
			if (candidates.isEmpty()) {
				return null;
			}
			PlanRecipe<K> best = null;
			long bestScore = Long.MAX_VALUE;
			for (PlanRecipe<K> recipe : candidates) {
				long score = 0;
				if (wanted != null && !wanted.equals(recipe.station())) {
					score += 10_000_000L;
				}
				score += missingEstimate(recipe) * 1_000L;
				score += recipeTier(recipe) * 10L;
				score += recipe.ingredients().size();
				if (best == null || score < bestScore
						|| (score == bestScore && stationOrder.compare(recipe.station(), best.station()) < 0)) {
					best = recipe;
					bestScore = score;
				}
			}
			return best;
		}

		private boolean usesAny(PlanRecipe<K> recipe, Set<K> path) {
			for (Ingredient<K> ing : recipe.ingredients()) {
				boolean allBlocked = !ing.options().isEmpty();
				for (K option : ing.options()) {
					if (!path.contains(option)) {
						allBlocked = false;
						break;
					}
				}
				if (allBlocked) {
					return true;
				}
			}
			return false;
		}

		private int recipeTier(PlanRecipe<K> recipe) {
			int worst = 0;
			for (Ingredient<K> ing : recipe.ingredients()) {
				int cheapest = Integer.MAX_VALUE;
				for (K option : ing.options()) {
					cheapest = Math.min(cheapest, tierOf(option));
				}
				if (cheapest != Integer.MAX_VALUE) {
					worst = Math.max(worst, cheapest);
				}
			}
			return worst;
		}

		private int missingEstimate(PlanRecipe<K> recipe) {
			int missing = 0;
			for (Ingredient<K> ing : recipe.ingredients()) {
				boolean ok = false;
				for (K option : ing.options()) {
					if (free(option) + surplus.getOrDefault(option, 0) >= ing.count()) {
						ok = true;
						break;
					}
				}
				if (!ok) {
					missing++;
				}
			}
			return missing;
		}

		Plan<K> finish(Map<K, Integer> goals) {
			List<Step<K>> ordered = orderSteps();
			List<Requirement<K>> raw = new ArrayList<>();
			for (Map.Entry<K, Integer> entry : rawNeed.entrySet()) {
				int need = totalNeed.getOrDefault(entry.getKey(), entry.getValue());
				int have = Math.min(need, stock.applyAsInt(entry.getKey()));
				raw.add(new Requirement<>(entry.getKey(), need, have, entry.getValue()));
			}
			// base items that were fully covered by stock are also listed so the player sees where they come from
			for (Map.Entry<K, Integer> entry : totalNeed.entrySet()) {
				K item = entry.getKey();
				if (rawNeed.containsKey(item) || producedBy.containsKey(item)) {
					continue;
				}
				raw.add(new Requirement<>(item, entry.getValue(), Math.min(entry.getValue(), stock.applyAsInt(item)), 0));
			}
			raw.sort(Comparator.comparingInt((Requirement<K> r) -> r.missing() > 0 ? 0 : 1));
			return new Plan<>(Map.copyOf(goals), List.copyOf(ordered), List.copyOf(raw), Map.copyOf(totalNeed));
		}

		private List<Step<K>> orderSteps() {
			List<Step<K>> result = new ArrayList<>();
			Set<String> done = new HashSet<>();
			Set<String> visiting = new HashSet<>();
			for (String id : usedRecipes.keySet()) {
				visit(id, done, visiting, result);
			}
			return result;
		}

		private void visit(String id, Set<String> done, Set<String> visiting, List<Step<K>> out) {
			if (done.contains(id) || !visiting.add(id)) {
				return;
			}
			for (String dep : dependsOn.getOrDefault(id, Set.of())) {
				if (!dep.equals(id)) {
					visit(dep, done, visiting, out);
				}
			}
			visiting.remove(id);
			if (done.add(id)) {
				PlanRecipe<K> recipe = usedRecipes.get(id);
				List<K> picks = new ArrayList<>(chosen.getOrDefault(id, List.of()));
				out.add(new Step<>(recipe, crafts.get(id), picks));
			}
		}
	}
}
