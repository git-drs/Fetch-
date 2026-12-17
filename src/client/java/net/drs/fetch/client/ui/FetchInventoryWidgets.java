package net.drs.fetch.client.ui;

import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.query.QueryParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shared item catalog and vanilla Minecraft inventory-style UI drawing helpers.
 */
public final class FetchInventoryWidgets {
	public static final int PANEL_BG = 0xFFC6C6C6;
	public static final int PANEL_LIGHT = 0xFFFFFFFF;
	public static final int PANEL_DARK = 0xFF555555;
	public static final int PANEL_OUTLINE = 0xFF000000;
	public static final int SLOT_BG = 0xFF8B8B8B;
	public static final int SLOT_SHADOW = 0xFF373737;
	public static final int SLOT_LIGHT = 0xFFFFFFFF;
	public static final int RECIPE_INNER_BG = 0xFF373737;
	public static final int RECIPE_INNER_BORDER = 0xFF1F1F1F;
	public static final int TEXT_DARK = 0xFF404040;
	public static final int SELECTED_BORDER = 0xFF22AA22;
	public static final int SELECTED_FILL = 0x4455FF55;

	private static final Identifier MC_SLOT_SPRITE = Identifier.withDefaultNamespace("container/slot");
	private static final Identifier MC_SCROLLER_SPRITE = Identifier.withDefaultNamespace("container/creative_inventory/scroller");
	private static final Identifier MC_SCROLLER_DISABLED_SPRITE = Identifier.withDefaultNamespace("container/creative_inventory/scroller_disabled");
	private static final Identifier MC_TAB_TOP_SELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_top_selected_2");
	private static final Identifier MC_TAB_TOP_UNSELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_top_unselected_2");
	private static final Identifier MC_TAB_BOTTOM_SELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_bottom_selected_2");
	private static final Identifier MC_TAB_BOTTOM_UNSELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_bottom_unselected_2");

	public record ItemEntry(Identifier id, ItemStack stack, String lowerName, Set<String> lowerTags) {
	}

	public record CategoryEntry(Component label, ItemStack icon, Set<Identifier> itemIds) {
	}

	public record Catalog(List<ItemEntry> items, List<CategoryEntry> categories) {
	}

	public record NearbyAvailability(int count, int containerCount) {
	}

	private FetchInventoryWidgets() {
	}

	public static Catalog buildCatalog(Minecraft mc) {
		List<ItemEntry> items = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.AIR) {
				continue;
			}
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			ItemStack stack = new ItemStack(item);
			String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
			Set<String> tags = BuiltInRegistries.ITEM.wrapAsHolder(item).tags()
					.map(t -> t.location().toString().toLowerCase(Locale.ROOT))
					.collect(Collectors.toCollection(HashSet::new));
			items.add(new ItemEntry(id, stack, name, Set.copyOf(tags)));
		}

		if (mc != null && mc.level != null && mc.player != null) {
			CreativeModeTabs.tryRebuildTabContents(
					mc.player.connection.enabledFeatures(),
					false,
					mc.level.registryAccess()
			);
		}

		List<CategoryEntry> categories = new ArrayList<>();
		categories.add(new CategoryEntry(Component.literal("All"), new ItemStack(Items.COMPASS), Set.of()));
		for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
			if (tab.getType() != CreativeModeTab.Type.CATEGORY) {
				continue;
			}
			Set<Identifier> tabIds = new LinkedHashSet<>();
			for (ItemStack stack : tab.getDisplayItems()) {
				if (!stack.isEmpty()) {
					tabIds.add(BuiltInRegistries.ITEM.getKey(stack.getItem()));
				}
			}
			if (!tabIds.isEmpty()) {
				categories.add(new CategoryEntry(tab.getDisplayName(), tab.getIconItem(), Set.copyOf(tabIds)));
			}
		}
		return new Catalog(List.copyOf(items), List.copyOf(categories));
	}

	public static List<ItemEntry> filterItems(Catalog catalog, int categoryIndex, String rawQuery) {
		QueryParser parser = QueryParser.parse(rawQuery);
		Set<Identifier> categoryFilter = categoryIndex >= 0 && categoryIndex < catalog.categories().size()
				? catalog.categories().get(categoryIndex).itemIds()
				: Set.of();

		List<ItemEntry> filtered = new ArrayList<>();
		for (ItemEntry entry : catalog.items()) {
			if (!categoryFilter.isEmpty() && !categoryFilter.contains(entry.id())) {
				continue;
			}
			if (parser.matches(entry.id(), entry.lowerName(), entry.lowerTags())) {
				filtered.add(entry);
			}
		}
		return filtered;
	}

	public static void drawVanillaPanel(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, PANEL_BG);
		// Outer black border with 2px rounded corners matching vanilla GUI panels
		graphics.fill(x + 2, y, x + w - 2, y + 1, PANEL_OUTLINE);
		graphics.fill(x + 2, y + h - 1, x + w - 2, y + h, PANEL_OUTLINE);
		graphics.fill(x, y + 2, x + 1, y + h - 2, PANEL_OUTLINE);
		graphics.fill(x + w - 1, y + 2, x + w, y + h - 2, PANEL_OUTLINE);
		graphics.fill(x + 1, y + 1, x + 2, y + 2, PANEL_OUTLINE);
		graphics.fill(x + w - 2, y + 1, x + w - 1, y + 2, PANEL_OUTLINE);
		graphics.fill(x + 1, y + h - 2, x + 2, y + h - 1, PANEL_OUTLINE);
		graphics.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, PANEL_OUTLINE);
		// Top-left 2px white highlight bevel
		graphics.fill(x + 2, y + 1, x + w - 3, y + 3, PANEL_LIGHT);
		graphics.fill(x + 1, y + 2, x + 3, y + h - 3, PANEL_LIGHT);
		// Bottom-right 2px dark shadow bevel
		graphics.fill(x + 3, y + h - 3, x + w - 2, y + h - 1, PANEL_DARK);
		graphics.fill(x + w - 3, y + 3, x + w - 1, y + h - 2, PANEL_DARK);
		// Corner transition pixels
		graphics.fill(x + w - 3, y + 2, x + w - 2, y + 3, PANEL_BG);
		graphics.fill(x + 2, y + h - 3, x + 3, y + h - 2, PANEL_BG);
	}

	public static void drawVanillaSlot(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int size,
			boolean selected,
			boolean hovered
	) {
		if (size == 18) {
			graphics.blitSprite(GuiPipeline.TEXTURED, MC_SLOT_SPRITE, x, y, 18, 18);
		} else {
			graphics.fill(x, y, x + size - 1, y + 1, SLOT_SHADOW);
			graphics.fill(x, y, x + 1, y + size - 1, SLOT_SHADOW);
			graphics.fill(x + 1, y + size - 1, x + size, y + size, SLOT_LIGHT);
			graphics.fill(x + size - 1, y + 1, x + size, y + size, SLOT_LIGHT);
			graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, SLOT_BG);
		}

		if (selected) {
			graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, SELECTED_FILL);
			graphics.outline(x + 1, y + 1, size - 2, size - 2, SELECTED_BORDER);
		}
		if (hovered) {
			graphics.fill(x + 1, y + 1, x + size - 1, y + size - 1, 0x80FFFFFF);
		}
	}

	public static void drawCreativeTab(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int w,
			int h,
			ItemStack icon,
			boolean active,
			boolean hovered
	) {
		Identifier sprite = active ? MC_TAB_TOP_SELECTED : MC_TAB_TOP_UNSELECTED;
		graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);

		int ix = x + (w - 16) / 2;
		int iy = y + (active ? 8 : 10);
		graphics.item(icon, ix, iy);
	}

	public static void drawRecipeInnerBox(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		graphics.fill(x, y, x + w, y + h, RECIPE_INNER_BG);
		graphics.fill(x, y, x + w, y + 1, RECIPE_INNER_BORDER);
		graphics.fill(x, y, x + 1, y + h, RECIPE_INNER_BORDER);
		graphics.fill(x + 1, y + h - 1, x + w, y + h, PANEL_LIGHT);
		graphics.fill(x + w - 1, y + 1, x + w, y + h, PANEL_LIGHT);
	}

	public static void drawRightSideTab(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int w,
			int h,
			ItemStack icon,
			boolean active,
			boolean hovered
	) {
		int drawX = active ? x : x + 2;
		int drawW = active ? w : w - 2;
		graphics.fill(drawX, y + 1, drawX + drawW - 1, y + h - 1,
				active ? PANEL_BG : (hovered ? 0xFFB8B8B8 : 0xFFA2A2A2));
		// Top, bottom, and right black outline
		graphics.fill(drawX, y, drawX + drawW - 1, y + 1, PANEL_OUTLINE);
		graphics.fill(drawX, y + h - 1, drawX + drawW - 1, y + h, PANEL_OUTLINE);
		graphics.fill(drawX + drawW - 1, y + 1, drawX + drawW, y + h - 1, PANEL_OUTLINE);
		// Bevel
		graphics.fill(drawX, y + 1, drawX + drawW - 1, y + 2, PANEL_LIGHT);
		graphics.fill(drawX + 1, y + h - 2, drawX + drawW - 1, y + h - 1, PANEL_DARK);
		graphics.fill(drawX + drawW - 2, y + 2, drawX + drawW - 1, y + h - 1, PANEL_DARK);

		int ix = drawX + (drawW - 16) / 2;
		int iy = y + (h - 16) / 2;
		graphics.item(icon, ix, iy);
	}

	public static void drawBottomTab(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int w,
			int h,
			ItemStack icon,
			boolean active,
			boolean hovered
	) {
		Identifier sprite = active ? MC_TAB_BOTTOM_SELECTED : MC_TAB_BOTTOM_UNSELECTED;
		graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);

		int ix = x + (w - 16) / 2;
		int iy = y + (active ? 7 : 5);
		graphics.item(icon, ix, iy);
	}

	public static void drawRecipeBookStyleButton(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int w,
			int h,
			boolean active,
			boolean hovered
	) {
		int fill = hovered ? 0xFFD8D8D8 : (active ? 0xFFD0D0D0 : PANEL_BG);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
		graphics.fill(x + 1, y, x + w - 1, y + 1, hovered ? PANEL_LIGHT : PANEL_OUTLINE);
		graphics.fill(x + 1, y + h - 1, x + w - 1, y + h, hovered ? PANEL_LIGHT : PANEL_OUTLINE);
		graphics.fill(x, y + 1, x + 1, y + h - 1, hovered ? PANEL_LIGHT : PANEL_OUTLINE);
		graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, hovered ? PANEL_LIGHT : PANEL_OUTLINE);
		graphics.fill(x + 1, y + 1, x + w - 2, y + 2, PANEL_LIGHT);
		graphics.fill(x + 1, y + 1, x + 2, y + h - 2, PANEL_LIGHT);
		graphics.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, PANEL_DARK);
		graphics.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, PANEL_DARK);
	}

	public static void drawScrollbar(
			GuiGraphicsExtractor graphics,
			int x,
			int y,
			int w,
			int h,
			int scrollRow,
			int maxScroll
	) {
		// Recessed vanilla track
		graphics.fill(x, y, x + w - 1, y + 1, SLOT_SHADOW);
		graphics.fill(x, y, x + 1, y + h - 1, SLOT_SHADOW);
		graphics.fill(x + 1, y + h - 1, x + w, y + h, SLOT_LIGHT);
		graphics.fill(x + w - 1, y + 1, x + w, y + h, SLOT_LIGHT);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, SLOT_BG);

		int thumbH = 15;
		int trackSpan = Math.max(0, (h - 2) - thumbH);
		int thumbY = y + 1 + (maxScroll <= 0 ? 0 : (int) Math.round((double) scrollRow / maxScroll * trackSpan));
		Identifier scrollerSprite = maxScroll <= 0 ? MC_SCROLLER_DISABLED_SPRITE : MC_SCROLLER_SPRITE;
		graphics.blitSprite(GuiPipeline.TEXTURED, scrollerSprite, x + 1, thumbY, Math.min(12, w - 2), thumbH);
	}

	public static void setTooltipNow(
			GuiGraphicsExtractor graphics,
			Font font,
			List<Component> lines,
			int mouseX,
			int mouseY
	) {
		if (lines == null || lines.isEmpty()) {
			return;
		}
		graphics.setTooltipForNextFrame(
				font,
				lines.stream().map(Component::getVisualOrderText).toList(),
				DefaultTooltipPositioner.INSTANCE,
				mouseX,
				mouseY,
				true
		);
	}

	public static void drawMiniCount(GuiGraphicsExtractor graphics, Font font, int slotX, int slotY, int slotSize, int count) {
		String text = count >= 1000 ? (count / 1000) + "k" : String.valueOf(count);
		int w = font.width(text);
		graphics.pose().pushMatrix();
		graphics.pose().translate(slotX + slotSize - 1, slotY + slotSize - 1);
		graphics.pose().scale(0.65f, 0.65f);
		graphics.text(font, text, -w, -8, 0xFFFFFFFF, true);
		graphics.pose().popMatrix();
	}

	public static NearbyAvailability queryNearbyAvailability(ContainerIndex index, FetchClientConfig config, Identifier itemId) {
		Minecraft mc = Minecraft.getInstance();
		boolean hasWorld = mc != null && mc.level != null && mc.player != null;
		Identifier dimension = hasWorld ? mc.level.dimension().identifier() : null;
		BlockPos origin = hasWorld ? mc.player.blockPosition() : null;
		int maxDistance = config != null ? config.maxDistance : 0;
		double maxDistSq = (double) maxDistance * maxDistance;

		int total = 0;
		int containers = 0;
		for (ContainerRecord record : index.findByItem(itemId)) {
			if (hasWorld) {
				if (!record.key().dimension().equals(dimension)) {
					continue;
				}
				if (maxDistance > 0 && record.key().pos().distSqr(origin) > maxDistSq) {
					continue;
				}
			}
			int c = record.countOf(itemId);
			if (c > 0) {
				total += c;
				containers++;
			}
		}
		return new NearbyAvailability(total, containers);
	}

	public static List<Component> buildItemTooltip(
			ItemStack stack,
			NearbyAvailability nearby,
			Integer targetQty,
			boolean showSelectedHint
	) {
		Minecraft mc = Minecraft.getInstance();
		List<Component> lines = new ArrayList<>();
		try {
			if (mc != null && mc.level != null) {
				lines.addAll(Screen.getTooltipFromItem(mc, stack));
			} else {
				lines.add(stack.getHoverName());
			}
		} catch (Exception ignored) {
			lines.add(stack.getHoverName());
		}
		if (nearby.count() > 0) {
			String unit = nearby.containerCount() == 1 ? "container" : "containers";
			lines.add(Component.literal("In nearby chests: " + nearby.count() + " (" + nearby.containerCount() + " " + unit + ")")
					.withStyle(s -> s.withColor(0x55FF55)));
		} else {
			lines.add(Component.literal("In nearby chests: 0")
					.withStyle(s -> s.withColor(0xFF5555)));
		}
		if (targetQty != null) {
			lines.add(Component.literal("Target: " + nearby.count() + " / " + targetQty)
					.withStyle(s -> s.withColor(nearby.count() >= targetQty ? 0x55FF55 : 0xFF5555)));
			if (showSelectedHint) {
				lines.add(Component.literal("Scroll: qty | Click: remove")
						.withStyle(s -> s.withColor(0xAAAAAA)));
			}
		}
		return lines;
	}

	public static boolean isInside(double x, double y, int rx, int ry, int rw, int rh) {
		return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
	}
}
