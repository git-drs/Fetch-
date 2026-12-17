package net.drs.fetch.client.recipe;

import net.drs.fetch.network.FetchRecipeSyncPayload;
import net.drs.fetch.recipe.FetchRecipe;
import net.drs.fetch.recipe.RecipeSlot;
import net.drs.fetch.recipe.plan.CraftPlanner;
import net.drs.fetch.recipe.plan.CraftPlanner.Ingredient;
import net.drs.fetch.recipe.plan.CraftPlanner.PlanRecipe;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Client-side copy of every recipe the server sent, indexed by recipe type tab and by result item.
 */
public final class ClientRecipeStore {
	/** Order of the well known stations. Anything else (other mods) follows alphabetically. */
	private static final List<String> STATION_ORDER = List.of(
			"minecraft:crafting_table",
			"minecraft:furnace",
			"minecraft:blast_furnace",
			"minecraft:smoker",
			"minecraft:campfire",
			"minecraft:soul_campfire",
			"minecraft:stonecutter",
			"minecraft:smithing_table"
	);

	/** A recipe type tab. {@code key} is the station item id (or recipe type id when there is no station item). */
	public record RecipeTab(Identifier key, boolean isItem, Set<Identifier> results) {
	}

	private static final Object LOCK = new Object();
	private static List<FetchRecipe> recipes = new ArrayList<>();
	private static List<FetchRecipe> staging = new ArrayList<>();
	private static List<RecipeTab> tabs = List.of();
	private static Map<Identifier, List<FetchRecipe>> byResult = Map.of();
	private static CraftPlanner<Identifier> planner = null;
	private static int version = 0;

	private ClientRecipeStore() {
	}

	public static void accept(FetchRecipeSyncPayload payload) {
		synchronized (LOCK) {
			if (payload.reset()) {
				staging = new ArrayList<>();
			}
			staging.addAll(payload.recipes());
			recipes = new ArrayList<>(staging);
			rebuild();
		}
	}

	public static void clear() {
		synchronized (LOCK) {
			recipes = new ArrayList<>();
			staging = new ArrayList<>();
			rebuild();
		}
	}

	public static boolean isEmpty() {
		synchronized (LOCK) {
			return recipes.isEmpty();
		}
	}

	public static int version() {
		synchronized (LOCK) {
			return version;
		}
	}

	public static List<RecipeTab> tabs() {
		synchronized (LOCK) {
			return tabs;
		}
	}

	public static List<FetchRecipe> recipesFor(Identifier result) {
		synchronized (LOCK) {
			return byResult.getOrDefault(result, List.of());
		}
	}

	public static CraftPlanner<Identifier> planner() {
		synchronized (LOCK) {
			return planner;
		}
	}

	/** Station that should be preferred when the player picked {@code item} from the given tab. */
	public static Comparator<Object> stationComparator() {
		return Comparator.comparingInt((Object o) -> stationRank(o)).thenComparing(Object::toString);
	}

	private static int stationRank(Object station) {
		int idx = STATION_ORDER.indexOf(String.valueOf(station));
		return idx >= 0 ? idx : 1000;
	}

	/** True when at least one recipe for {@code item} has every ingredient slot covered by stock. */
	public static boolean canCraftNow(Identifier item, ToIntFunction<Identifier> stock) {
		for (FetchRecipe recipe : recipesFor(item)) {
			if (satisfied(recipe, stock)) {
				return true;
			}
		}
		return false;
	}

	private static boolean satisfied(FetchRecipe recipe, ToIntFunction<Identifier> stock) {
		Map<List<Identifier>, Integer> groups = groupSlots(recipe);
		for (Map.Entry<List<Identifier>, Integer> group : groups.entrySet()) {
			int best = 0;
			for (Identifier option : group.getKey()) {
				best = Math.max(best, stock.applyAsInt(option));
			}
			if (best < group.getValue()) {
				return false;
			}
		}
		return true;
	}

	private static Map<List<Identifier>, Integer> groupSlots(FetchRecipe recipe) {
		Map<List<Identifier>, Integer> groups = new LinkedHashMap<>();
		for (RecipeSlot slot : recipe.slots()) {
			if (slot.isEmpty() || slot.optional()) {
				continue;
			}
			groups.merge(slot.options(), 1, Integer::sum);
		}
		return groups;
	}

	private static void rebuild() {
		version++;

		Map<Identifier, List<FetchRecipe>> results = new LinkedHashMap<>();
		Map<Identifier, Set<Identifier>> perStation = new LinkedHashMap<>();
		Map<Identifier, Boolean> stationIsItem = new LinkedHashMap<>();
		Set<Identifier> everything = new LinkedHashSet<>();
		List<PlanRecipe<Identifier>> planRecipes = new ArrayList<>();

		for (FetchRecipe recipe : recipes) {
			results.computeIfAbsent(recipe.result(), k -> new ArrayList<>()).add(recipe);
			perStation.computeIfAbsent(recipe.station(), k -> new LinkedHashSet<>()).add(recipe.result());
			stationIsItem.putIfAbsent(recipe.station(), recipe.stationIsItem());
			everything.add(recipe.result());

			List<Ingredient<Identifier>> ingredients = new ArrayList<>();
			for (Map.Entry<List<Identifier>, Integer> group : groupSlots(recipe).entrySet()) {
				ingredients.add(new Ingredient<>(group.getKey(), group.getValue()));
			}
			planRecipes.add(new PlanRecipe<>(
					recipe.id().toString(), recipe.station(), recipe.result(), recipe.resultCount(), List.copyOf(ingredients)
			));
		}

		List<Identifier> stationKeys = new ArrayList<>(perStation.keySet());
		stationKeys.sort(Comparator
				.comparingInt((Identifier id) -> stationRank(id))
				.thenComparing((Identifier id) -> id.getNamespace().equals("minecraft") ? 0 : 1)
				.thenComparing(id -> id.toString().toLowerCase(Locale.ROOT)));

		List<RecipeTab> built = new ArrayList<>();
		for (Identifier key : stationKeys) {
			built.add(new RecipeTab(key, stationIsItem.getOrDefault(key, true), Set.copyOf(perStation.get(key))));
		}

		tabs = List.copyOf(built);
		byResult = results;
		allResults = Set.copyOf(everything);
		planner = new CraftPlanner<>(planRecipes, stationComparator());
	}

	private static Set<Identifier> allResults = Set.of();

	public static Set<Identifier> allResultItems() {
		synchronized (LOCK) {
			return allResults;
		}
	}
}
