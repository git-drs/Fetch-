package net.drs.fetch.recipe;

import net.drs.fetch.Fetch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Server-side: reads every recipe (vanilla and modded) through the standard recipe display API and flattens it.
 *
 * <p>Any mod whose recipes expose a {@link RecipeDisplay} is picked up automatically. The ingredient slots are read
 * generically from the display record's components, so custom display types do not need special support.</p>
 */
public final class RecipeExtractor {
	private static final int MAX_OPTIONS = 32;

	private RecipeExtractor() {
	}

	public static List<FetchRecipe> extract(MinecraftServer server, ServerLevel level) {
		List<FetchRecipe> out = new ArrayList<>();
		var context = SlotDisplayContext.fromLevel(level);
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			try {
				Recipe<?> recipe = holder.value();
				Identifier recipeId = holder.id().identifier();
				Identifier typeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
				if (typeId == null) {
					typeId = Fetch.id("unknown");
				}
				int index = 0;
				for (RecipeDisplay display : recipe.display()) {
					FetchRecipe flat = flatten(recipeId, index++, typeId, display, context);
					if (flat != null) {
						out.add(flat);
					}
				}
			} catch (Throwable t) {
				Fetch.LOGGER.debug("Skipping recipe {} for Fetch recipe sync: {}", holder.id(), t.toString());
			}
		}
		return out;
	}

	private static FetchRecipe flatten(Identifier recipeId, int index, Identifier typeId, RecipeDisplay display, ContextMap ctx)
			throws ReflectiveOperationException {
		ItemStack result = firstStack(display.result().resolveForStacks(ctx));
		if (result.isEmpty()) {
			return null;
		}
		ItemStack stationStack = firstStack(display.craftingStation().resolveForStacks(ctx));

		Identifier station;
		boolean stationIsItem;
		if (!stationStack.isEmpty()) {
			station = BuiltInRegistries.ITEM.getKey(stationStack.getItem());
			stationIsItem = true;
		} else {
			station = typeId;
			stationIsItem = false;
		}

		int width = 0;
		int height = 0;
		List<RecipeSlot> slots = new ArrayList<>();
		Class<?> displayClass = display.getClass();
		if (displayClass.isRecord()) {
			for (RecordComponent component : displayClass.getRecordComponents()) {
				String name = component.getName().toLowerCase(Locale.ROOT);
				if (name.startsWith("result") || name.contains("station")) {
					continue;
				}
				var accessor = component.getAccessor();
				accessor.setAccessible(true);
				Object value = accessor.invoke(display);
				if (value instanceof Integer number) {
					if (name.equals("width")) {
						width = number;
					} else if (name.equals("height")) {
						height = number;
					}
				} else if (value instanceof SlotDisplay single) {
					slots.add(toSlot(single, ctx, name.contains("fuel")));
				} else if (value instanceof List<?> list) {
					for (Object element : list) {
						if (element instanceof SlotDisplay slotDisplay) {
							slots.add(toSlot(slotDisplay, ctx, false));
						}
					}
				}
			}
		}

		Identifier id = index == 0 ? recipeId : Identifier.fromNamespaceAndPath(recipeId.getNamespace(), recipeId.getPath() + "/" + index);
		return new FetchRecipe(
				id,
				station,
				stationIsItem,
				typeId,
				BuiltInRegistries.ITEM.getKey(result.getItem()),
				Math.max(1, result.getCount()),
				width,
				height,
				List.copyOf(slots)
		);
	}

	private static RecipeSlot toSlot(SlotDisplay display, ContextMap ctx, boolean optional) {
		Set<Identifier> options = new LinkedHashSet<>();
		for (ItemStack stack : display.resolveForStacks(ctx)) {
			if (stack.isEmpty()) {
				continue;
			}
			Item item = stack.getItem();
			if (item == Items.AIR) {
				continue;
			}
			options.add(BuiltInRegistries.ITEM.getKey(item));
			if (options.size() >= MAX_OPTIONS) {
				break;
			}
		}
		return new RecipeSlot(List.copyOf(options), optional);
	}

	private static ItemStack firstStack(List<ItemStack> stacks) {
		for (ItemStack stack : stacks) {
			if (!stack.isEmpty()) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}
}
