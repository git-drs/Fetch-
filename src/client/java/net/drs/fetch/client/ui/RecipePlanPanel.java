package net.drs.fetch.client.ui;

import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.drs.fetch.recipe.plan.CraftPlanner.Ingredient;
import net.drs.fetch.recipe.plan.CraftPlanner.Plan;
import net.drs.fetch.recipe.plan.CraftPlanner.Requirement;
import net.drs.fetch.recipe.plan.CraftPlanner.Step;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Right-hand panel of the Recipes view. Shows the goals, then every crafting step grouped by recipe type
 * (crafting table, furnace, smoker, campfire, stonecutter, smithing table, other mods), then the base
 * materials that still have to be gathered.
 */
final class RecipePlanPanel {
	static final int WIDTH = 176;
	private static final int ROW_H = 20;
	private static final int PAD = 8;
	private static final int SLOT = 18;
	private static final int TEXT = FetchInventoryWidgets.TEXT_DARK;
	private static final int RED = 0xFFAA0000;
	private static final int GREEN = 0xFF00AA00;

	private enum Kind { HEADER, GOAL, STEP, RAW, INFO }

	private record Row(Kind kind, Identifier item, Identifier station, Step<Identifier> step,
					   Requirement<Identifier> raw, int quantity, String text, int color) {
		static Row info(String text, int color) {
			return new Row(Kind.INFO, null, null, null, null, 0, text, color);
		}
	}

	private final Font font;
	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private final RecipePlanState planState;

	private int scroll = 0;
	private List<Row> rows = List.of();
	private Plan<Identifier> currentPlan = null;
	private Set<Identifier> missingItems = Set.of();
	private Set<Identifier> craftedItems = Set.of();
	private Map<Identifier, Integer> inventory = Map.of();
	private int originX;
	private int originY;
	private int panelHeight;

	RecipePlanPanel(Font font, ContainerIndex index, SearchState searchState, FetchClientConfig config, RecipePlanState planState) {
		this.font = font;
		this.index = index;
		this.searchState = searchState;
		this.config = config;
		this.planState = planState;
	}

	private int listTop() {
		return originY + 22;
	}

	private int visibleRows() {
		return Math.max(1, (panelHeight - 22 - 6) / ROW_H);
	}

	private static ItemStack stackOf(Identifier id) {
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item == Items.AIR ? Items.BARRIER : item);
	}

	private static ItemStack stationIcon(Identifier station) {
		Item item = BuiltInRegistries.ITEM.getValue(station);
		return new ItemStack(item == Items.AIR ? Items.KNOWLEDGE_BOOK : item);
	}

	static String stationLabel(Identifier station) {
		Item item = BuiltInRegistries.ITEM.getValue(station);
		if (item != Items.AIR) {
			return new ItemStack(item).getHoverName().getString();
		}
		String path = station.getPath().replace('_', ' ').replace('/', ' ');
		StringBuilder sb = new StringBuilder();
		for (String word : path.split(" ")) {
			if (!word.isEmpty()) {
				sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1)).append(' ');
			}
		}
		String label = sb.toString().trim();
		return station.getNamespace().equals("minecraft") ? label : label + " (" + station.getNamespace() + ")";
	}

	private int stock(Identifier id) {
		return RecipePlanState.stock(index, inventory, id);
	}

	private void buildRows() {
		List<Row> out = new ArrayList<>();
		Map<Identifier, Integer> goals = planState.goals();
		Plan<Identifier> plan = currentPlan;

		if (goals.isEmpty() || plan == null) {
			if (ClientRecipeStore.isEmpty()) {
				out.add(Row.info("No recipes received yet.", RED));
				out.add(Row.info("Fetch must also be on the", TEXT));
				out.add(Row.info("server (or single player).", TEXT));
			} else {
				out.add(Row.info("Click an item to plan its", TEXT));
				out.add(Row.info("crafting. Its ingredients", TEXT));
				out.add(Row.info("and any missing parts are", TEXT));
				out.add(Row.info("selected for you.", TEXT));
			}
			rows = out;
			return;
		}

		Set<Identifier> missing = new HashSet<>();
		for (Requirement<Identifier> r : plan.rawMaterials()) {
			if (r.missing() > 0) {
				missing.add(r.item());
			}
		}
		Set<Identifier> crafted = new HashSet<>();
		for (Step<Identifier> s : plan.steps()) {
			crafted.add(s.recipe().result());
		}
		missingItems = missing;
		craftedItems = crafted;

		out.add(new Row(Kind.HEADER, null, Identifier.withDefaultNamespace("target"), null, null, 0, "Goals", 0));
		for (Map.Entry<Identifier, Integer> goal : goals.entrySet()) {
			out.add(new Row(Kind.GOAL, goal.getKey(), null, null, null, goal.getValue(), "", 0));
		}
		out.add(plan.complete()
				? Row.info("Everything is available.", GREEN)
				: Row.info("Missing materials (red).", RED));

		// Steps grouped by recipe type, in the same order as the recipe tabs.
		Map<Identifier, List<Step<Identifier>>> byStation = new LinkedHashMap<>();
		List<Step<Identifier>> sorted = new ArrayList<>(plan.steps());
		sorted.sort((a, b) -> ClientRecipeStore.stationComparator().compare(a.recipe().station(), b.recipe().station()));
		for (Step<Identifier> step : sorted) {
			byStation.computeIfAbsent((Identifier) step.recipe().station(), k -> new ArrayList<>()).add(step);
		}
		for (Map.Entry<Identifier, List<Step<Identifier>>> group : byStation.entrySet()) {
			out.add(new Row(Kind.HEADER, null, group.getKey(), null, null, group.getValue().size(),
					stationLabel(group.getKey()), 0));
			for (Step<Identifier> step : group.getValue()) {
				out.add(new Row(Kind.STEP, step.recipe().result(), group.getKey(), step, null, step.crafts(), "", 0));
			}
		}

		if (!plan.rawMaterials().isEmpty()) {
			out.add(new Row(Kind.HEADER, null, Identifier.withDefaultNamespace("chest"), null, null, plan.rawMaterials().size(),
					"Gather", 0));
			for (Requirement<Identifier> r : plan.rawMaterials()) {
				out.add(new Row(Kind.RAW, r.item(), null, null, r, r.need(), "", 0));
			}
		}
		rows = out;
	}

	/** Draws the panel and returns tooltip lines for whatever the mouse is over (or null). */
	List<Component> render(GuiGraphicsExtractor graphics, int x, int y, int h, int mouseX, int mouseY) {
		this.originX = x;
		this.originY = y;
		this.panelHeight = h;
		this.inventory = RecipePlanState.inventoryCounts();
		planState.tick(index, searchState);
		this.currentPlan = planState.plan();
		buildRows();

		int maxScroll = Math.max(0, rows.size() - visibleRows());
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		FetchInventoryWidgets.drawVanillaPanel(graphics, x, y, WIDTH, h);
		graphics.text(font, "Crafting Plan", x + PAD, y + 8, TEXT, false);
		if (planState.hasGoals()) {
			String clear = "Clear";
			int cw = font.width(clear);
			int cx = x + WIDTH - PAD - cw;
			boolean hover = FetchInventoryWidgets.isInside(mouseX, mouseY, cx - 2, y + 6, cw + 4, 12);
			graphics.text(font, clear, cx, y + 8, hover ? 0xFFAA2222 : TEXT, false);
		}

		List<Component> tooltip = null;
		int top = listTop();
		int visible = visibleRows();
		for (int i = 0; i < visible; i++) {
			int idx = scroll + i;
			if (idx >= rows.size()) {
				break;
			}
			Row row = rows.get(idx);
			int ry = top + i * ROW_H;
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, x + 4, ry, WIDTH - 8, ROW_H);
			List<Component> rowTip = drawRow(graphics, row, x, ry, hovered, mouseX, mouseY);
			if (hovered && rowTip != null) {
				tooltip = rowTip;
			}
		}

		if (rows.size() > visible) {
			int trackX = x + WIDTH - 6;
			int trackH = visible * ROW_H;
			graphics.fill(trackX, top, trackX + 2, top + trackH, 0xFF8B8B8B);
			int thumbH = Math.max(8, trackH * visible / rows.size());
			int thumbY = top + (maxScroll == 0 ? 0 : (trackH - thumbH) * scroll / maxScroll);
			graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFF404040);
		}
		return tooltip;
	}

	private List<Component> drawRow(GuiGraphicsExtractor graphics, Row row, int x, int ry, boolean hovered, int mouseX, int mouseY) {
		int left = x + PAD;
		switch (row.kind()) {
			case INFO -> {
				graphics.text(font, row.text(), left, ry + 6, row.color(), false);
				return null;
			}
			case HEADER -> {
				graphics.fill(x + 4, ry + 1, x + WIDTH - 8, ry + ROW_H - 1, 0x33000000);
				ItemStack icon = row.station() != null ? stationIcon(row.station()) : new ItemStack(Items.CHEST);
				graphics.item(icon, left, ry + 2);
				String label = row.text() + (row.quantity() > 0 && !row.text().equals("Goals") ? "  (" + row.quantity() + ")" : "");
				graphics.text(font, font.plainSubstrByWidth(label, WIDTH - 40), left + 20, ry + 6, TEXT, false);
				return null;
			}
			case GOAL -> {
				FetchInventoryWidgets.drawVanillaSlot(graphics, left, ry + 1, SLOT, true, hovered);
				graphics.item(stackOf(row.item()), left + 1, ry + 2);
				int have = stock(row.item());
				String text = "x" + row.quantity() + "   have " + have;
				graphics.text(font, text, left + 24, ry + 6, have >= row.quantity() ? GREEN : TEXT, false);
				if (hovered) {
					List<Component> tip = new ArrayList<>();
					tip.add(stackOf(row.item()).getHoverName());
					tip.add(Component.literal("Click: remove goal").withStyle(s -> s.withColor(0xAAAAAA)));
					tip.add(Component.literal("Scroll: quantity (Shift: x64)").withStyle(s -> s.withColor(0xAAAAAA)));
					return tip;
				}
				return null;
			}
			case RAW -> {
				Requirement<Identifier> r = row.raw();
				boolean short_ = r.missing() > 0;
				FetchInventoryWidgets.drawVanillaSlot(graphics, left, ry + 1, SLOT, false, hovered);
				graphics.item(stackOf(row.item()), left + 1, ry + 2);
				if (short_) {
					graphics.outline(left, ry + 1, SLOT, SLOT, 0xFFFF5555);
				}
				String text = Math.min(r.need(), stock(row.item())) + " / " + r.need();
				graphics.text(font, text, left + 24, ry + 6, short_ ? RED : GREEN, false);
				if (short_) {
					String miss = "-" + r.missing();
					graphics.text(font, miss, x + WIDTH - PAD - 6 - font.width(miss), ry + 6, RED, false);
				}
				if (hovered) {
					var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, row.item());
					return FetchInventoryWidgets.buildItemTooltip(stackOf(row.item()), nearby, r.need(), false);
				}
				return null;
			}
			case STEP -> {
				return drawStep(graphics, row, x, ry, hovered);
			}
		}
		return null;
	}

	private List<Component> drawStep(GuiGraphicsExtractor graphics, Row row, int x, int ry, boolean hovered) {
		Step<Identifier> step = row.step();
		int left = x + PAD;
		FetchInventoryWidgets.drawVanillaSlot(graphics, left, ry + 1, SLOT, false, hovered);
		graphics.item(stackOf(step.recipe().result()), left + 1, ry + 2);
		FetchInventoryWidgets.drawMiniCount(graphics, font, left, ry + 1, SLOT, step.produced());
		graphics.text(font, "<", left + SLOT + 3, ry + 6, TEXT, false);

		int ix = left + SLOT + 12;
		int maxIcons = Math.max(1, (x + WIDTH - 10 - ix) / SLOT);
		List<Ingredient<Identifier>> ingredients = step.recipe().ingredients();
		int shown = 0;
		for (int i = 0; i < ingredients.size(); i++) {
			Identifier pick = i < step.chosenInputs().size() ? step.chosenInputs().get(i) : null;
			if (pick == null) {
				continue;
			}
			if (shown >= maxIcons) {
				graphics.text(font, "+" + (ingredients.size() - i), ix - 6, ry + 6, TEXT, false);
				break;
			}
			int sx = ix + shown * SLOT;
			FetchInventoryWidgets.drawVanillaSlot(graphics, sx, ry + 1, SLOT, false, false);
			graphics.item(stackOf(pick), sx + 1, ry + 2);
			FetchInventoryWidgets.drawMiniCount(graphics, font, sx, ry + 1, SLOT, step.crafts() * ingredients.get(i).count());
			if (missingItems.contains(pick)) {
				graphics.outline(sx, ry + 1, SLOT, SLOT, 0xFFFF5555);
			} else if (craftedItems.contains(pick)) {
				graphics.outline(sx, ry + 1, SLOT, SLOT, 0xFFFFAA00);
			}
			shown++;
		}

		if (!hovered) {
			return null;
		}
		List<Component> tip = new ArrayList<>();
		tip.add(Component.literal("Craft x" + step.crafts() + " in " + stationLabel(row.station())));
		tip.add(Component.literal("Makes " + step.produced() + "x ").append(stackOf(step.recipe().result()).getHoverName())
				.withStyle(s -> s.withColor(0xFFFF55)));
		for (int i = 0; i < ingredients.size(); i++) {
			Identifier pick = i < step.chosenInputs().size() ? step.chosenInputs().get(i) : null;
			if (pick == null) {
				continue;
			}
			int need = step.crafts() * ingredients.get(i).count();
			int color = missingItems.contains(pick) ? 0xFF5555 : (craftedItems.contains(pick) ? 0xFFAA00 : 0x55FF55);
			String suffix = ingredients.get(i).options().size() > 1 ? "  (or " + (ingredients.get(i).options().size() - 1) + " alternatives)" : "";
			tip.add(Component.literal("  " + need + "x ").append(stackOf(pick).getHoverName()).append(Component.literal(suffix))
					.withStyle(s -> s.withColor(color)));
		}
		tip.add(Component.literal("Red: still missing | Orange: crafted in another step")
				.withStyle(s -> s.withColor(0xAAAAAA)));
		return tip;
	}

	boolean mouseClicked(double mx, double my) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, WIDTH, panelHeight)) {
			return false;
		}
		if (planState.hasGoals()) {
			int cw = font.width("Clear");
			int cx = originX + WIDTH - PAD - cw;
			if (FetchInventoryWidgets.isInside(mx, my, cx - 2, originY + 6, cw + 4, 12)) {
				planState.clear(index, searchState);
				scroll = 0;
				return true;
			}
		}
		Row row = rowAt(my);
		if (row != null && row.kind() == Kind.GOAL) {
			planState.setQuantity(row.item(), 0, index, searchState);
			return true;
		}
		return true;
	}

	boolean mouseScrolled(double mx, double my, int delta, boolean shift) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, WIDTH, panelHeight)) {
			return false;
		}
		Row row = rowAt(my);
		if (row != null && row.kind() == Kind.GOAL) {
			int step = shift ? 64 : 1;
			planState.setQuantity(row.item(), Math.max(1, row.quantity() + delta * step), index, searchState);
			return true;
		}
		int maxScroll = Math.max(0, rows.size() - visibleRows());
		scroll = Math.max(0, Math.min(maxScroll, scroll - delta));
		return true;
	}

	private Row rowAt(double my) {
		int rel = (int) Math.floor((my - listTop()) / ROW_H);
		if (rel < 0 || rel >= visibleRows()) {
			return null;
		}
		int idx = scroll + rel;
		return idx >= 0 && idx < rows.size() ? rows.get(idx) : null;
	}
}
