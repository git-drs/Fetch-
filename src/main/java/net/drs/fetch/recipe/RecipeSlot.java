package net.drs.fetch.recipe;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * One ingredient position of a recipe. Any item in {@code options} satisfies it; an empty list is an empty grid cell.
 * {@code optional} marks things that are shown but not consumed as a crafted material (furnace fuel).
 */
public record RecipeSlot(List<Identifier> options, boolean optional) {
	public boolean isEmpty() {
		return options.isEmpty();
	}
}
