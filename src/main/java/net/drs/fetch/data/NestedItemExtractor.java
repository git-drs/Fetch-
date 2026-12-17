package net.drs.fetch.data;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.ArrayList;
import java.util.List;

/**
 * Recursively extracts items from nested containers (shulker boxes, bundles, modded backpacks).
 */
public final class NestedItemExtractor {
	private static final int MAX_DEPTH = 6;

	private NestedItemExtractor() {
	}

	public static List<NestedEntry> extract(ItemStack rootStack) {
		if (rootStack == null || rootStack.isEmpty()) {
			return List.of();
		}
		List<NestedEntry> results = new ArrayList<>();
		extractRecursive(rootStack, List.of(), 0, results);
		return results;
	}

	private static void extractRecursive(
			ItemStack stack,
			List<SubContainerRef> currentPath,
			int depth,
			List<NestedEntry> results
	) {
		if (stack.isEmpty()) {
			return;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		if (!currentPath.isEmpty()) {
			results.add(new NestedEntry(currentPath, id, stack.getCount()));
		}
		if (depth >= MAX_DEPTH) {
			return;
		}

		List<ItemStack> children = directChildren(stack);
		if (children.isEmpty()) {
			return;
		}

		SubContainerRef ref = new SubContainerRef(id, stack.getHoverName().getString());
		List<SubContainerRef> nextPath = new ArrayList<>(currentPath.size() + 1);
		nextPath.addAll(currentPath);
		nextPath.add(ref);
		List<SubContainerRef> immutableNext = List.copyOf(nextPath);

		for (ItemStack child : children) {
			extractRecursive(child, immutableNext, depth + 1, results);
		}
	}

	public static List<ItemStack> directChildren(ItemStack stack) {
		List<ItemStack> children = new ArrayList<>();

		ItemContainerContents container = stack.get(DataComponents.CONTAINER);
		if (container != null) {
			container.nonEmptyItemCopyStream().forEach(children::add);
		}

		BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (bundle != null && !bundle.isEmpty()) {
			for (ItemStackTemplate template : bundle.items()) {
				ItemStack child = template.create();
				if (!child.isEmpty()) {
					children.add(child);
				}
			}
		}

		if (children.isEmpty()) {
			CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
			if (customData != null) {
				extractFromCustomNbt(customData.copyTag(), children);
			}
		}
		return children;
	}

	private static void extractFromCustomNbt(CompoundTag tag, List<ItemStack> out) {
		for (String key : List.of("Items", "Inventory", "items", "inventory")) {
			if (!tag.contains(key)) {
				continue;
			}
			var listOpt = tag.getList(key);
			if (listOpt.isEmpty()) {
				continue;
			}
			ListTag list = listOpt.get();
			for (Tag entryTag : list) {
				if (!(entryTag instanceof CompoundTag itemTag)) {
					continue;
				}
				String idStr = itemTag.getString("id").orElse("");
				if (idStr.isEmpty()) {
					continue;
				}
				Identifier itemId = Identifier.tryParse(idStr);
				if (itemId == null) {
					continue;
				}
				Item item = BuiltInRegistries.ITEM.getValue(itemId);
				int count = itemTag.getInt("count").or(() -> itemTag.getInt("Count")).orElse(1);
				if (count > 0) {
					out.add(new ItemStack(item, count));
				}
			}
		}
	}
}
