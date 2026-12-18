package net.drs.fetch.client.compat.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;
import net.drs.fetch.Fetch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Loaded by JEI only (see the {@code jei_mod_plugin} entrypoint in fabric.mod.json). Gives Fetch a handle on JEI's
 * runtime so clicking an item in the Selected tab can open JEI's own recipe screen.
 */
public final class FetchJeiPlugin implements IModPlugin {
	@Override
	public Identifier getPluginUid() {
		return Fetch.id("jei");
	}

	@Override
	public void onRuntimeAvailable(IJeiRuntime runtime) {
		FetchJei.setViewer(new Viewer(runtime));
	}

	@Override
	public void onRuntimeUnavailable() {
		FetchJei.setViewer(null);
	}

	private record Viewer(IJeiRuntime runtime) implements FetchJei.RecipeViewer {
		@Override
		public void showRecipes(Identifier item) {
			show(item, RecipeIngredientRole.OUTPUT);
		}

		@Override
		public void showUses(Identifier item) {
			show(item, RecipeIngredientRole.INPUT);
		}

		private void show(Identifier item, RecipeIngredientRole role) {
			ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.getValue(item));
			if (stack.isEmpty()) {
				return;
			}
			IFocusFactory focusFactory = runtime.getJeiHelpers().getFocusFactory();
			runtime.getRecipesGui().show(focusFactory.createFocus(role, VanillaTypes.ITEM_STACK, stack));
		}
	}
}
