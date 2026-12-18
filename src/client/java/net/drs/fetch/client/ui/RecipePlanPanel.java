package net.drs.fetch.client.ui;

import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.drs.fetch.recipe.FetchRecipe;
import net.drs.fetch.recipe.RecipeSlot;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Right-hand panel of the Recipes view (the "Plan" tab), laid out like JEI:
 * <ol>
 *   <li>the goals (editable quantities),</li>
 *   <li>every selected item as a slot, red when it is missing and orange when the plan crafts it,</li>
 *   <li>every known recipe of those items, grouped by recipe type and drawn as a real pattern
 *       (3x3 crafting grid, furnace input + fuel, smithing row, stonecutter, ...). Ingredient slots the player
 *       cannot cover get a red background; the recipes the plan actually uses are outlined in green.</li>
 * </ol>
 * Scrolling moves one block (header, row or recipe card) at a time so nothing is ever drawn half clipped.
 */
final class RecipePlanPanel {
	private static final int ROW_H = 20;
	private static final int PAD = 8;
	private static final int SLOT = 18;
	private static final int SCROLL_W = 6;
	private static final int CARD_GAP = 3;
	private static final int CARD_CAPTION_H = 13;
	private static final int ARROW_W = 13;
	private static final int ARROW_GAP = 6;
	/** Recipes shown per item and recipe type before a "+N more" row appears. */
	private static final int RECIPES_PER_ITEM = 3;

	private static final int TEXT = FetchInventoryWidgets.TEXT_DARK;
	private static final int CAPTION = 0xFFE0E0E0;
	private static final int RED = 0xFFAA0000;
	private static final int GREEN = 0xFF00AA00;
	private static final int LINK = 0xFF2A5FA8;

	private static final int FILL_MISSING = 0xC0E02020;
	private static final int FILL_CRAFTED = 0x90FF9F1A;
	private static final int PLANNED_OUTLINE = 0xFF2E9E2E;

	private enum Kind { SECTION, GOAL, ITEMS, CARD, MORE, INFO }

	/** Per-slot state used to colour a slot background. */
	private enum SlotState { OK, MISSING, CRAFTED }

	private enum Deco { NONE, FLAME, SHAPELESS }

	/** Where everything of one recipe sits, relative to the top-left of the recipe's pattern area. */
	private record Layout(int[] sx, int[] sy, int contentW, int contentH, Deco deco) {
		int totalW() {
			return contentW + ARROW_GAP + ARROW_W + ARROW_GAP + SLOT;
		}
	}

	private record Block(Kind kind, int height, Identifier item, Identifier station, int quantity, String text, int color,
						 List<Identifier> items, FetchRecipe recipe, Step<Identifier> step, Layout layout, String moreKey) {
		static Block section(Identifier station, String text, int count) {
			return new Block(Kind.SECTION, ROW_H, null, station, count, text, 0, null, null, null, null, null);
		}

		static Block info(String text, int color) {
			return new Block(Kind.INFO, 12, null, null, 0, text, color, null, null, null, null, null);
		}

		static Block goal(Identifier item, int qty) {
			return new Block(Kind.GOAL, ROW_H, item, null, qty, "", 0, null, null, null, null, null);
		}

		static Block items(List<Identifier> items) {
			return new Block(Kind.ITEMS, SLOT + 2, null, null, 0, "", 0, items, null, null, null, null);
		}

		static Block card(FetchRecipe recipe, Step<Identifier> step, Layout layout) {
			int h = CARD_CAPTION_H + layout.contentH() + 6;
			return new Block(Kind.CARD, h + CARD_GAP, recipe.result(), recipe.station(), 0, "", 0, null, recipe, step, layout, null);
		}

		static Block more(String key, int hidden) {
			return new Block(Kind.MORE, 14, null, null, hidden, "+" + hidden + " more recipe" + (hidden == 1 ? "" : "s"), 0,
					null, null, null, null, key);
		}
	}

	/** A clickable / scrollable region recorded during the last render. */
	private record Hit(int x, int y, int w, int h, Runnable click, Identifier goalItem, int goalQty) {
	}

	private final Font font;
	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private final RecipePlanState planState;
	private final int width;

	private int scroll = 0;
	private List<Block> blocks = List.of();
	private final List<Hit> hits = new ArrayList<>();
	private final Set<String> expanded = new HashSet<>();

	private Plan<Identifier> currentPlan = null;
	private Set<Identifier> missingItems = Set.of();
	private Set<Identifier> craftedItems = Set.of();
	private Map<String, Step<Identifier>> stepById = Map.of();
	private Map<Identifier, Integer> inventory = Map.of();
	private int originX;
	private int originY;
	private int panelHeight;

	RecipePlanPanel(Font font, ContainerIndex index, SearchState searchState, FetchClientConfig config, RecipePlanState planState, int width) {
		this.width = width;
		this.font = font;
		this.index = index;
		this.searchState = searchState;
		this.config = config;
		this.planState = planState;
	}

	// ---------------------------------------------------------------- helpers

	private int listTop() {
		return originY + 22;
	}

	private int viewHeight() {
		return panelHeight - 22 - 6;
	}

	private int innerWidth() {
		return width - PAD * 2 - SCROLL_W;
	}

	private static ItemStack stackOf(Identifier id) {
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item == Items.AIR ? Items.BARRIER : item);
	}

	private static ItemStack stationIcon(Identifier station) {
		Item item = station == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(station);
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

	// ---------------------------------------------------------------- recipe layouts

	private static Layout layoutFor(FetchRecipe r) {
		int n = r.slots().size();
		int[] sx = new int[n];
		int[] sy = new int[n];
		java.util.Arrays.fill(sx, -1);
		java.util.Arrays.fill(sy, -1);
		String type = r.type().getPath();
		String station = r.station().getPath();

		if (r.gridWidth() > 0 && r.gridHeight() > 0) {
			// Shaped crafting: always show the full 3x3 (or larger) frame with the pattern at its top-left.
			int gw = r.gridWidth();
			int gh = r.gridHeight();
			for (int i = 0; i < n; i++) {
				sx[i] = (i % gw) * SLOT;
				sy[i] = (i / gw) * SLOT;
			}
			return new Layout(sx, sy, Math.max(3, gw) * SLOT, Math.max(3, gh) * SLOT, Deco.NONE);
		}
		if (type.equals("smelting") || type.equals("blasting") || type.equals("smoking") || type.equals("campfire_cooking")
				|| station.contains("furnace") || station.contains("smoker") || station.contains("campfire")) {
			boolean showFuel = !(type.equals("campfire_cooking") || station.contains("campfire"));
			if (n > 0) {
				sx[0] = 0;
				sy[0] = 0;
			}
			if (n > 1 && showFuel) {
				sx[1] = 0;
				sy[1] = SLOT * 2;
				return new Layout(sx, sy, SLOT, SLOT * 3, Deco.FLAME);
			}
			return new Layout(sx, sy, SLOT, SLOT, Deco.NONE);
		}
		if (type.startsWith("smithing") || station.contains("smithing")) {
			int count = Math.min(n, 3);
			for (int i = 0; i < count; i++) {
				sx[i] = i * SLOT;
				sy[i] = 0;
			}
			return new Layout(sx, sy, Math.max(1, count) * SLOT, SLOT, Deco.NONE);
		}
		if (type.startsWith("crafting") || station.equals("crafting_table")) {
			// Shapeless crafting: ingredients fill a 3x3 frame left to right, top to bottom.
			int cols = n <= 9 ? 3 : (int) Math.ceil(Math.sqrt(n));
			int rows = n <= 9 ? 3 : (int) Math.ceil(n / (double) cols);
			for (int i = 0; i < n; i++) {
				sx[i] = (i % cols) * SLOT;
				sy[i] = (i / cols) * SLOT;
			}
			return new Layout(sx, sy, cols * SLOT, rows * SLOT, Deco.SHAPELESS);
		}
		// Stonecutter and every unknown (modded) type: a compact grid of up to three columns.
		int cols = Math.min(3, Math.max(1, n));
		int rows = Math.max(1, (int) Math.ceil(n / (double) cols));
		for (int i = 0; i < n; i++) {
			sx[i] = (i % cols) * SLOT;
			sy[i] = (i / cols) * SLOT;
		}
		return new Layout(sx, sy, cols * SLOT, rows * SLOT, Deco.NONE);
	}

	// ---------------------------------------------------------------- block building

	private void computeSets() {
		Plan<Identifier> plan = currentPlan;
		Set<Identifier> missing = new HashSet<>();
		Set<Identifier> crafted = new HashSet<>();
		Map<String, Step<Identifier>> byId = new HashMap<>();
		if (plan != null) {
			for (Requirement<Identifier> r : plan.rawMaterials()) {
				if (r.missing() > 0) {
					missing.add(r.item());
				}
			}
			for (Step<Identifier> s : plan.steps()) {
				crafted.add(s.recipe().result());
				byId.put(s.recipe().id(), s);
			}
		}
		missingItems = missing;
		craftedItems = crafted;
		stepById = byId;
	}

	private void buildBlocks() {
		List<Block> out = new ArrayList<>();
		Map<Identifier, Integer> goals = planState.goals();
		Plan<Identifier> plan = currentPlan;

		if (goals.isEmpty() || plan == null) {
			if (ClientRecipeStore.isEmpty()) {
				out.add(Block.info("No recipes received yet.", RED));
				out.add(Block.info("Fetch must also be on the", TEXT));
				out.add(Block.info("server (or single player).", TEXT));
			} else {
				out.add(Block.info("Click an item to plan its", TEXT));
				out.add(Block.info("crafting. Its ingredients", TEXT));
				out.add(Block.info("and every recipe are shown", TEXT));
				out.add(Block.info("here, missing parts in red.", TEXT));
			}
			blocks = out;
			return;
		}

		// 1. Goals
		out.add(Block.section(null, "Goals", 0));
		for (Map.Entry<Identifier, Integer> goal : goals.entrySet()) {
			out.add(Block.goal(goal.getKey(), goal.getValue()));
		}
		out.add(plan.complete()
				? Block.info("Everything is available.", GREEN)
				: Block.info("Missing materials are red.", RED));

		// 2. Every selected item (goals, ingredients, intermediates), in one slot grid.
		List<Identifier> selected = new ArrayList<>(goals.keySet());
		for (Identifier id : plan.allItemQuantities().keySet()) {
			if (!goals.containsKey(id)) {
				selected.add(id);
			}
		}
		selected.sort((a, b) -> Integer.compare(rank(a), rank(b)));
		out.add(Block.section(Identifier.withDefaultNamespace("chest"), "Selected items", selected.size()));
		int perRow = Math.max(1, innerWidth() / SLOT);
		for (int i = 0; i < selected.size(); i += perRow) {
			out.add(Block.items(List.copyOf(selected.subList(i, Math.min(selected.size(), i + perRow)))));
		}
		out.add(Block.info("Red: missing   Orange: crafted", TEXT));

		// 3. Every recipe of those items, grouped by recipe type.
		LinkedHashSet<Identifier> craftable = new LinkedHashSet<>();
		for (Identifier id : selected) {
			if (!ClientRecipeStore.recipesFor(id).isEmpty()) {
				craftable.add(id);
			}
		}
		// station -> item -> recipes
		Map<Identifier, Map<Identifier, List<FetchRecipe>>> byStation = new LinkedHashMap<>();
		for (Identifier item : craftable) {
			for (FetchRecipe recipe : ClientRecipeStore.recipesFor(item)) {
				byStation.computeIfAbsent(recipe.station(), k -> new LinkedHashMap<>())
						.computeIfAbsent(item, k -> new ArrayList<>()).add(recipe);
			}
		}
		List<Identifier> stations = new ArrayList<>(byStation.keySet());
		stations.sort((a, b) -> ClientRecipeStore.stationComparator().compare(a, b));

		for (Identifier station : stations) {
			List<Block> group = new ArrayList<>();
			int cards = 0;
			for (Map.Entry<Identifier, List<FetchRecipe>> entry : byStation.get(station).entrySet()) {
				List<FetchRecipe> recipes = new ArrayList<>(entry.getValue());
				// Recipes the plan runs come first.
				recipes.sort((a, b) -> Boolean.compare(stepById.containsKey(b.id().toString()), stepById.containsKey(a.id().toString())));
				String key = entry.getKey() + "|" + station;
				boolean open = expanded.contains(key);
				int limit = open ? recipes.size() : Math.max(RECIPES_PER_ITEM, plannedCount(recipes));
				for (int i = 0; i < recipes.size() && i < limit; i++) {
					FetchRecipe recipe = recipes.get(i);
					group.add(Block.card(recipe, stepById.get(recipe.id().toString()), layoutFor(recipe)));
					cards++;
				}
				if (recipes.size() > limit) {
					group.add(Block.more(key, recipes.size() - limit));
				}
			}
			out.add(Block.section(station, stationLabel(station), cards));
			out.addAll(group);
		}
		blocks = out;
	}

	private int plannedCount(List<FetchRecipe> recipes) {
		int n = 0;
		for (FetchRecipe r : recipes) {
			if (stepById.containsKey(r.id().toString())) {
				n++;
			}
		}
		return n;
	}

	/** Missing first, then crafted, then the rest, so problems are at the top of the slot grid. */
	private int rank(Identifier id) {
		if (missingItems.contains(id)) {
			return 0;
		}
		if (craftedItems.contains(id)) {
			return 1;
		}
		return 2;
	}

	private int maxScroll() {
		int viewH = viewHeight();
		int sum = 0;
		int first = blocks.size();
		for (int i = blocks.size() - 1; i >= 0; i--) {
			sum += blocks.get(i).height();
			if (sum > viewH) {
				break;
			}
			first = i;
		}
		return first;
	}

	// ---------------------------------------------------------------- rendering

	/** Draws the panel and returns tooltip lines for whatever the mouse is over (or null). */
	List<Component> render(GuiGraphicsExtractor graphics, int x, int y, int h, int mouseX, int mouseY, boolean drawFrame) {
		this.originX = x;
		this.originY = y;
		this.panelHeight = h;
		this.inventory = RecipePlanState.inventoryCounts();
		planState.tick(index, searchState);
		this.currentPlan = planState.plan();
		computeSets();
		buildBlocks();
		hits.clear();

		int maxScroll = maxScroll();
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		if (drawFrame) {
			FetchInventoryWidgets.drawVanillaPanel(graphics, x, y, width, h);
		}
		graphics.text(font, "Crafting Plan", x + PAD, y + 8, TEXT, false);
		if (planState.hasGoals()) {
			String clear = "Clear";
			int cw = font.width(clear);
			int cx = x + width - PAD - cw;
			boolean hover = FetchInventoryWidgets.isInside(mouseX, mouseY, cx - 2, y + 6, cw + 4, 12);
			graphics.text(font, clear, cx, y + 8, hover ? 0xFFAA2222 : TEXT, false);
		}

		List<Component> tooltip = null;
		int top = listTop();
		int bottom = top + viewHeight();
		int bx = x + PAD;
		int by = top;
		int drawn = 0;
		for (int i = scroll; i < blocks.size(); i++) {
			Block block = blocks.get(i);
			if (by + block.height() > bottom && drawn > 0) {
				break;
			}
			List<Component> tip = drawBlock(graphics, block, bx, by, mouseX, mouseY);
			if (tip != null) {
				tooltip = tip;
			}
			by += block.height();
			drawn++;
		}

		if (maxScroll > 0) {
			int trackX = x + width - 6;
			int trackH = viewHeight();
			graphics.fill(trackX, top, trackX + 2, top + trackH, 0xFF8B8B8B);
			int thumbH = Math.max(8, trackH * drawn / blocks.size());
			int thumbY = top + (trackH - thumbH) * scroll / maxScroll;
			graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFF404040);
		}
		return tooltip;
	}

	private List<Component> drawBlock(GuiGraphicsExtractor graphics, Block block, int x, int y, int mouseX, int mouseY) {
		switch (block.kind()) {
			case INFO -> {
				graphics.text(font, block.text(), x, y + 2, block.color(), false);
				return null;
			}
			case SECTION -> {
				graphics.fill(x - 4, y + 1, x + innerWidth() + 4, y + ROW_H - 1, 0x33000000);
				graphics.item(stationIcon(block.station()), x, y + 2);
				String label = block.text() + (block.quantity() > 0 ? "  (" + block.quantity() + ")" : "");
				graphics.text(font, font.plainSubstrByWidth(label, innerWidth() - 22), x + 20, y + 6, TEXT, false);
				return null;
			}
			case GOAL -> {
				return drawGoal(graphics, block, x, y, mouseX, mouseY);
			}
			case ITEMS -> {
				return drawItemsRow(graphics, block, x, y, mouseX, mouseY);
			}
			case CARD -> {
				return drawCard(graphics, block, x, y, mouseX, mouseY);
			}
			case MORE -> {
				boolean hover = FetchInventoryWidgets.isInside(mouseX, mouseY, x, y, innerWidth(), block.height());
				graphics.text(font, block.text() + " (click)", x + 4, y + 3, hover ? 0xFF103060 : LINK, false);
				String key = block.moreKey();
				hits.add(new Hit(x, y, innerWidth(), block.height(), () -> expanded.add(key), null, 0));
				return null;
			}
		}
		return null;
	}

	private List<Component> drawGoal(GuiGraphicsExtractor graphics, Block row, int x, int y, int mouseX, int mouseY) {
		boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, x - 4, y, innerWidth() + 8, ROW_H);
		FetchInventoryWidgets.drawVanillaSlot(graphics, x, y + 1, SLOT, true, hovered);
		graphics.item(stackOf(row.item()), x + 1, y + 2);
		int have = stock(row.item());
		String text = "x" + row.quantity() + "   have " + have;
		graphics.text(font, text, x + 24, y + 6, have >= row.quantity() ? GREEN : TEXT, false);
		Identifier item = row.item();
		int qty = row.quantity();
		hits.add(new Hit(x - 4, y, innerWidth() + 8, ROW_H,
				() -> planState.setQuantity(item, 0, index, searchState), item, qty));
		if (!hovered) {
			return null;
		}
		List<Component> tip = new ArrayList<>();
		tip.add(stackOf(item).getHoverName());
		tip.add(Component.literal("Click: remove goal").withStyle(s -> s.withColor(0xAAAAAA)));
		tip.add(Component.literal("Scroll: quantity (Shift: x64)").withStyle(s -> s.withColor(0xAAAAAA)));
		return tip;
	}

	private List<Component> drawItemsRow(GuiGraphicsExtractor graphics, Block row, int x, int y, int mouseX, int mouseY) {
		List<Component> tip = null;
		Map<Identifier, Integer> quantities = currentPlan.allItemQuantities();
		for (int i = 0; i < row.items().size(); i++) {
			Identifier id = row.items().get(i);
			int sx = x + i * SLOT;
			int need = quantities.getOrDefault(id, 0);
			SlotState state = missingItems.contains(id) ? SlotState.MISSING
					: craftedItems.contains(id) ? SlotState.CRAFTED : SlotState.OK;
			boolean hovered = drawSlot(graphics, sx, y + 1, stackOf(id), state, need, mouseX, mouseY);
			if (hovered) {
				var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, id);
				List<Component> lines = new ArrayList<>(FetchInventoryWidgets.buildItemTooltip(stackOf(id), nearby, null, false));
				int have = stock(id);
				lines.add(Component.literal("Need " + need + " | Have " + have)
						.withStyle(s -> s.withColor(have >= need ? 0x55FF55 : 0xFF5555)));
				if (state == SlotState.CRAFTED) {
					lines.add(Component.literal("Crafted as part of this plan").withStyle(s -> s.withColor(0xFFAA00)));
				}
				tip = lines;
			}
		}
		return tip;
	}

	/**
	 * Draws one item slot with a state background and returns whether the mouse is over it.
	 * A count above one is drawn in the corner.
	 */
	private boolean drawSlot(GuiGraphicsExtractor graphics, int sx, int sy, ItemStack stack, SlotState state, int count,
							 int mouseX, int mouseY) {
		boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, sx, sy, SLOT, SLOT);
		FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT, false, false);
		if (state == SlotState.MISSING) {
			graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, FILL_MISSING);
		} else if (state == SlotState.CRAFTED) {
			graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, FILL_CRAFTED);
		}
		if (!stack.isEmpty()) {
			graphics.item(stack, sx + 1, sy + 1);
			if (count > 1) {
				FetchInventoryWidgets.drawMiniCount(graphics, font, sx, sy, SLOT, count);
			}
		}
		if (hovered) {
			graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x60FFFFFF);
		}
		return hovered;
	}

	// ---------------------------------------------------------------- recipe cards

	private List<Component> drawCard(GuiGraphicsExtractor graphics, Block block, int x, int y, int mouseX, int mouseY) {
		FetchRecipe r = block.recipe();
		Step<Identifier> step = block.step();
		Layout layout = block.layout();
		int cardW = innerWidth();
		int cardH = block.height() - CARD_GAP;

		FetchInventoryWidgets.drawRecipeInnerBox(graphics, x, y, cardW, cardH);
		if (step != null) {
			graphics.outline(x, y, cardW, cardH, PLANNED_OUTLINE);
		}

		// Caption: result name on the left, plan usage on the right.
		String name = stackOf(r.result()).getHoverName().getString();
		String tag = step != null ? "Used x" + step.crafts() : "";
		int tagW = tag.isEmpty() ? 0 : font.width(tag);
		graphics.text(font, font.plainSubstrByWidth(name, cardW - 10 - tagW), x + 4, y + 3, CAPTION, false);
		if (!tag.isEmpty()) {
			graphics.text(font, tag, x + cardW - 4 - tagW, y + 3, 0xFF55FF55, false);
		}

		int ox = x + Math.max(3, (cardW - layout.totalW()) / 2);
		int oy = y + CARD_CAPTION_H;

		// Ingredient groups (identical option lists merge), so planned picks and needed counts line up with the planner.
		List<List<Identifier>> groups = new ArrayList<>();
		Map<List<Identifier>, Integer> groupCount = new LinkedHashMap<>();
		for (RecipeSlot slot : r.slots()) {
			if (slot.isEmpty() || slot.optional()) {
				continue;
			}
			if (!groupCount.containsKey(slot.options())) {
				groups.add(slot.options());
			}
			groupCount.merge(slot.options(), 1, Integer::sum);
		}

		List<Component> tip = null;
		int time = (int) ((System.currentTimeMillis() / 1000L) % 100_000L);

		for (int i = 0; i < r.slots().size(); i++) {
			if (layout.sx()[i] < 0) {
				continue;
			}
			RecipeSlot slot = r.slots().get(i);
			int sx = ox + layout.sx()[i];
			int sy = oy + layout.sy()[i];
			if (slot.isEmpty()) {
				drawSlot(graphics, sx, sy, ItemStack.EMPTY, SlotState.OK, 0, mouseX, mouseY);
				continue;
			}

			Identifier planned = null;
			if (step != null && !slot.optional()) {
				int g = groups.indexOf(slot.options());
				if (g >= 0 && g < step.chosenInputs().size()) {
					planned = step.chosenInputs().get(g);
				}
			}
			Identifier shown = displayItem(slot, planned, time);
			SlotState state = slotState(slot, planned, step != null, groupCount.getOrDefault(slot.options(), 1));
			boolean hovered = drawSlot(graphics, sx, sy, stackOf(shown), state, 0, mouseX, mouseY);
			if (slot.optional()) {
				graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x50000000);
			}
			if (hovered) {
				tip = ingredientTooltip(slot, shown, state, groupCount.getOrDefault(slot.options(), 1), step);
			}
		}

		// Decorations and arrow.
		int arrowX = ox + layout.contentW() + ARROW_GAP;
		int arrowY = oy + layout.contentH() / 2 - 3;
		if (layout.deco() == Deco.FLAME) {
			drawFlame(graphics, ox + (SLOT - 9) / 2, oy + SLOT + (SLOT - 9) / 2);
		}
		drawArrow(graphics, arrowX, arrowY);
		if (layout.deco() == Deco.SHAPELESS) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(arrowX - 1, arrowY + 10);
			graphics.pose().scale(0.6f, 0.6f);
			graphics.text(font, "shapeless", 0, 0, 0xFFA0A0A0, false);
			graphics.pose().popMatrix();
		}

		// Result slot.
		int rx = arrowX + ARROW_W + ARROW_GAP;
		int ry = oy + (layout.contentH() - SLOT) / 2;
		ItemStack result = stackOf(r.result());
		boolean resultHover = drawSlot(graphics, rx, ry, result, SlotState.OK, r.resultCount(), mouseX, mouseY);
		if (resultHover) {
			var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, r.result());
			List<Component> lines = new ArrayList<>(FetchInventoryWidgets.buildItemTooltip(result, nearby, null, false));
			lines.add(Component.literal("Makes " + r.resultCount() + " per craft | " + stationLabel(r.station()))
					.withStyle(s -> s.withColor(0xFFFF55)));
			if (!planState.isGoal(r.result())) {
				lines.add(Component.literal("Click: add as goal (prefers this recipe type)")
						.withStyle(s -> s.withColor(0xAAAAAA)));
			}
			tip = lines;
		}
		Identifier resultId = r.result();
		Identifier station = r.station();
		hits.add(new Hit(rx, ry, SLOT, SLOT, () -> {
			if (!planState.isGoal(resultId)) {
				planState.toggleGoal(resultId, station, index, searchState);
			}
		}, null, 0));

		return tip;
	}

	/** Item to draw in an ingredient slot: the planned pick, else one the player owns, else cycle through the options. */
	private Identifier displayItem(RecipeSlot slot, Identifier planned, int time) {
		List<Identifier> options = slot.options();
		if (planned != null && options.contains(planned)) {
			return planned;
		}
		Identifier best = null;
		int bestStock = 0;
		for (Identifier option : options) {
			int s = stock(option);
			if (s > bestStock) {
				bestStock = s;
				best = option;
			}
		}
		if (best != null) {
			return best;
		}
		return options.get(time % options.size());
	}

	private SlotState slotState(RecipeSlot slot, Identifier planned, boolean isPlannedStep, int groupCount) {
		if (slot.optional()) {
			return SlotState.OK;
		}
		if (isPlannedStep && planned != null) {
			if (missingItems.contains(planned)) {
				return SlotState.MISSING;
			}
			return craftedItems.contains(planned) ? SlotState.CRAFTED : SlotState.OK;
		}
		int best = 0;
		for (Identifier option : slot.options()) {
			best = Math.max(best, stock(option));
		}
		return best >= groupCount ? SlotState.OK : SlotState.MISSING;
	}

	private List<Component> ingredientTooltip(RecipeSlot slot, Identifier shown, SlotState state, int needPerCraft, Step<Identifier> step) {
		var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, shown);
		List<Component> lines = new ArrayList<>(FetchInventoryWidgets.buildItemTooltip(stackOf(shown), nearby, null, false));
		if (slot.optional()) {
			lines.add(Component.literal("Fuel (optional)").withStyle(s -> s.withColor(0xAAAAAA)));
			return lines;
		}
		int need = needPerCraft * (step != null ? step.crafts() : 1);
		int have = stock(shown);
		lines.add(Component.literal("Need " + need + " | Have " + have)
				.withStyle(s -> s.withColor(have >= need ? 0x55FF55 : 0xFF5555)));
		if (state == SlotState.MISSING) {
			lines.add(Component.literal("Missing").withStyle(s -> s.withColor(0xFF5555)));
		} else if (state == SlotState.CRAFTED) {
			lines.add(Component.literal("Crafted in another step").withStyle(s -> s.withColor(0xFFAA00)));
		}
		if (slot.options().size() > 1) {
			lines.add(Component.literal("Accepts " + slot.options().size() + " different items")
					.withStyle(s -> s.withColor(0xAAAAAA)));
		}
		return lines;
	}

	private static void drawArrow(GuiGraphicsExtractor graphics, int x, int y) {
		int c = 0xFF8B8B8B;
		graphics.fill(x, y + 2, x + 9, y + 5, c);
		graphics.fill(x + 9, y, x + 10, y + 7, c);
		graphics.fill(x + 10, y + 1, x + 11, y + 6, c);
		graphics.fill(x + 11, y + 2, x + 12, y + 5, c);
		graphics.fill(x + 12, y + 3, x + 13, y + 4, c);
	}

	private static void drawFlame(GuiGraphicsExtractor graphics, int x, int y) {
		int orange = 0xFFFF8800;
		graphics.fill(x + 4, y, x + 5, y + 2, orange);
		graphics.fill(x + 3, y + 2, x + 6, y + 4, orange);
		graphics.fill(x + 1, y + 4, x + 8, y + 9, orange);
		graphics.fill(x + 3, y + 6, x + 6, y + 9, 0xFFFFDD33);
	}

	// ---------------------------------------------------------------- input

	boolean mouseClicked(double mx, double my) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		if (planState.hasGoals()) {
			int cw = font.width("Clear");
			int cx = originX + width - PAD - cw;
			if (FetchInventoryWidgets.isInside(mx, my, cx - 2, originY + 6, cw + 4, 12)) {
				planState.clear(index, searchState);
				scroll = 0;
				expanded.clear();
				return true;
			}
		}
		// Later hits are drawn on top of earlier ones, so test them last to first.
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit hit = hits.get(i);
			if (FetchInventoryWidgets.isInside(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
				hit.click().run();
				return true;
			}
		}
		return true;
	}

	boolean mouseScrolled(double mx, double my, int delta, boolean shift) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		for (Hit hit : hits) {
			if (hit.goalItem() != null && FetchInventoryWidgets.isInside(mx, my, hit.x(), hit.y(), hit.w(), hit.h())) {
				int step = shift ? 64 : 1;
				planState.setQuantity(hit.goalItem(), Math.max(1, hit.goalQty() + delta * step), index, searchState);
				return true;
			}
		}
		scroll = Math.max(0, Math.min(maxScroll(), scroll - delta));
		return true;
	}
}
