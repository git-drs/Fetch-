package net.drs.fetch.client.compat.jei;

import net.minecraft.resources.Identifier;

/**
 * JEI bridge that never touches JEI classes, so Fetch loads fine without JEI. {@link FetchJeiPlugin} (which is only
 * loaded by JEI itself) installs the {@link RecipeViewer} once JEI's runtime is available.
 */
public final class FetchJei {
	/** Opens JEI's recipe screen. */
	public interface RecipeViewer {
		void showRecipes(Identifier item);

		void showUses(Identifier item);
	}

	private static volatile RecipeViewer viewer;

	private FetchJei() {
	}

	static void setViewer(RecipeViewer value) {
		viewer = value;
	}

	public static boolean isAvailable() {
		return viewer != null;
	}

	/** Opens JEI's "recipes for this item" screen. Returns false when JEI is not installed or not ready. */
	public static boolean showRecipes(Identifier item) {
		RecipeViewer v = viewer;
		if (v == null) {
			return false;
		}
		v.showRecipes(item);
		return true;
	}

	/** Opens JEI's "uses of this item" screen. Returns false when JEI is not installed or not ready. */
	public static boolean showUses(Identifier item) {
		RecipeViewer v = viewer;
		if (v == null) {
			return false;
		}
		v.showUses(item);
		return true;
	}
}
