package net.drs.fetch.client.render;

import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.data.SubContainerRef;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Renders the tree-like "Fetched" tooltip using vanilla tooltip styling.
 */
public final class FetchTooltipRenderer {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int SUB_COLOR = 0xFFAAAAAA;
	private static final int VANILLA_BG = 0xF0100010;
	private static final int VANILLA_BORDER_TOP = 0x505000FF;
	private static final int VANILLA_BORDER_BOTTOM = 0x5028007F;

	private FetchTooltipRenderer() {
	}

	public static void renderTreeTooltip(
			Font font,
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			boolean placeLeftOfX,
			List<NestedEntry> entries,
			Set<Identifier> selectedItems
	) {
		if (entries.isEmpty() || selectedItems.isEmpty()) {
			return;
		}

		Map<List<SubContainerRef>, Map<Identifier, Integer>> grouped = new LinkedHashMap<>();
		for (NestedEntry entry : entries) {
			if (!selectedItems.contains(entry.itemId()) || entry.count() <= 0) {
				continue;
			}
			grouped.computeIfAbsent(entry.path(), k -> new LinkedHashMap<>())
					.merge(entry.itemId(), entry.count(), Integer::sum);
		}
		if (grouped.isEmpty()) {
			return;
		}

		int maxWidth = font.width("Fetched");
		int totalRows = 1;

		for (Map.Entry<List<SubContainerRef>, Map<Identifier, Integer>> group : grouped.entrySet()) {
			List<SubContainerRef> path = group.getKey();
			int indent = path.isEmpty() ? 0 : 14;
			if (path.size() == 1) {
				totalRows++;
				String name = path.get(0).displayName();
				maxWidth = Math.max(maxWidth, 24 + font.width(name));
			} else if (path.size() > 1) {
				totalRows++;
				int stackedWidth = 6 + path.size() * 14;
				maxWidth = Math.max(maxWidth, stackedWidth);
			}
			for (Map.Entry<Identifier, Integer> itemEntry : group.getValue().entrySet()) {
				totalRows++;
				Item item = BuiltInRegistries.ITEM.getValue(itemEntry.getKey());
				String line = new ItemStack(item).getHoverName().getString() + " x" + itemEntry.getValue();
				maxWidth = Math.max(maxWidth, indent + 22 + font.width(line));
			}
		}

		int boxWidth = maxWidth + 14;
		int boxHeight = 6 + totalRows * 18 + 4;

		int guiW = graphics.guiWidth();
		int guiH = graphics.guiHeight();
		if (placeLeftOfX) {
			int leftX = x - boxWidth - 14;
			if (leftX >= 4) {
				x = leftX;
			} else {
				x = Math.min(guiW - boxWidth - 4, x + 14);
			}
		}
		if (x + boxWidth > guiW - 4) {
			x = Math.max(4, guiW - boxWidth - 4);
		}
		if (y + boxHeight > guiH - 4) {
			y = Math.max(4, guiH - boxHeight - 4);
		}

		drawVanillaTooltipBox(graphics, x, y, boxWidth, boxHeight);

		int rowY = y + 6;
		graphics.text(font, "Fetched", x + 6, rowY + 3, WHITE, true);
		rowY += 18;

		for (Map.Entry<List<SubContainerRef>, Map<Identifier, Integer>> group : grouped.entrySet()) {
			List<SubContainerRef> path = group.getKey();
			int indent = path.isEmpty() ? 0 : 14;

			if (path.size() == 1) {
				SubContainerRef ref = path.get(0);
				Item subItem = BuiltInRegistries.ITEM.getValue(ref.itemId());
				graphics.item(new ItemStack(subItem), x + 5, rowY);
				graphics.text(font, ref.displayName(), x + 24, rowY + 4, SUB_COLOR, true);
				rowY += 18;
			} else if (path.size() > 1) {
				int iconX = x + 5;
				for (SubContainerRef ref : path) {
					Item subItem = BuiltInRegistries.ITEM.getValue(ref.itemId());
					graphics.item(new ItemStack(subItem), iconX, rowY);
					iconX += 13;
				}
				rowY += 18;
			}

			for (Map.Entry<Identifier, Integer> itemEntry : group.getValue().entrySet()) {
				Item item = BuiltInRegistries.ITEM.getValue(itemEntry.getKey());
				ItemStack stack = new ItemStack(item);
				graphics.item(stack, x + 5 + indent, rowY);
				String line = stack.getHoverName().getString() + " x" + itemEntry.getValue();
				graphics.text(font, line, x + 24 + indent, rowY + 4, WHITE, true);
				rowY += 18;
			}
		}
	}

	public static void drawVanillaTooltipBox(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
		// Outer 1px dark background + main body
		graphics.fill(x - 1, y, x + width + 1, y + height, VANILLA_BG);
		graphics.fill(x, y - 1, x + width, y + height + 1, VANILLA_BG);
		// Vanilla purple gradient inner border
		graphics.fillGradient(x, y, x + 1, y + height, VANILLA_BORDER_TOP, VANILLA_BORDER_BOTTOM);
		graphics.fillGradient(x + width - 1, y, x + width, y + height, VANILLA_BORDER_TOP, VANILLA_BORDER_BOTTOM);
		graphics.fill(x, y, x + width, y + 1, VANILLA_BORDER_TOP);
		graphics.fill(x, y + height - 1, x + width, y + height, VANILLA_BORDER_BOTTOM);
	}

	public static List<NestedEntry> fallbackDirectEntries(Map<Identifier, Integer> counts) {
		List<NestedEntry> list = new ArrayList<>(counts.size());
		for (Map.Entry<Identifier, Integer> entry : counts.entrySet()) {
			list.add(new NestedEntry(List.of(), entry.getKey(), entry.getValue()));
		}
		return list;
	}
}
