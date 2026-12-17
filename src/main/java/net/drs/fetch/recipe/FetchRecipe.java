package net.drs.fetch.recipe;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Flattened, client-friendly view of one recipe display (vanilla or from any mod).
 *
 * @param id             recipe id (for example {@code minecraft:iron_pickaxe})
 * @param station        item that crafts it (crafting table, furnace, ...) or, when a recipe has no station item,
 *                       the recipe type id
 * @param stationIsItem  true when {@code station} is an item id
 * @param type           recipe type id (for example {@code minecraft:smelting})
 * @param result         first result item
 * @param resultCount    result stack size
 * @param gridWidth      shaped recipes: grid width, otherwise 0
 * @param gridHeight     shaped recipes: grid height, otherwise 0
 * @param slots          ingredient slots (row-major for shaped recipes)
 */
public record FetchRecipe(
		Identifier id,
		Identifier station,
		boolean stationIsItem,
		Identifier type,
		Identifier result,
		int resultCount,
		int gridWidth,
		int gridHeight,
		List<RecipeSlot> slots
) {
}
