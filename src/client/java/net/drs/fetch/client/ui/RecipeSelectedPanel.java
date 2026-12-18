package net.drs.fetch.client.ui;

import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.compat.jei.FetchJei;
import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.recipe.FetchRecipe;
import net.drs.fetch.recipe.RecipeSlot;
import net.drs.fetch.recipe.plan.CraftPlanner;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Selected tab while the panel is in recipe mode: a grid of slots, one per picked item.
 *
 * <p>Hovering a slot lists the materials needed to craft that item. Left click opens JEI's recipes for it
 * (Shift+click: uses), Ctrl+click unselects it, and scrolling over it changes the quantity. The items and
 * materials are selected in the world, so nearby containers holding any of them are highlighted.</p>
 *
 * <p>An item with several recipes can be pinned to one or more of them with the recipe picker, a small popup
 * listing every recipe type. Left click a row to (de)select that recipe, hover it for the pattern, and press Done to
 * save. It opens when such an item is picked, and on Shift+click of a picked item to change the choice.</p>
 */
final class RecipeSelectedPanel {
	private static final int PAD = 8;
	private static final int SLOT = 18;
	private static final int HEADER_H = 22;
	private static final int FOOTER_H = 6;
	private static final int SCROLLBAR_W = 6;

	private static final int TEXT = FetchInventoryWidgets.TEXT_DARK;
	private static final int RED = 0xFFAA0000;

	/** How long each recipe of the hovered item is shown before the tooltip moves to the next one. */
	private static final long RECIPE_CYCLE_MS = 2000L;
	/** How long each item a slot accepts (for example every plank type) is shown. */
	private static final long OPTION_CYCLE_MS = 1000L;
	private static final int MAX_RECIPES = 12;
	private static final int TINT_OK = 0xA040C040;
	private static final int TINT_CRAFTABLE = 0xA0FF9F1A;
	private static final int TINT_MISSING = 0xA0E02020;

	private final Font font;
	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private final RecipePlanState planState;
	private final int width;

	private int scroll = 0;
	private List<Identifier> items = List.of();
	/** What to draw for the slot under the mouse this frame (null when none). */
	private RecipeTooltipRenderer.Tip recipeTip = null;
	private Identifier hoveredItem = null;
	private long hoverStartMs = 0L;
	private Map<Identifier, Integer> inventory = Map.of();
	private int originX;
	private int originY;
	private int panelHeight;

	// ---- recipe picker popup
	private static final int PK_ROW = 18;
	private static final int PK_HEAD = 20;
	private static final int PK_FOOT = 26;
	private static final int PK_PAD = 6;
	private static final int PK_DONE = 22;
	private static final Identifier SPR_BTN = Identifier.withDefaultNamespace("container/beacon/button");
	private static final Identifier SPR_BTN_HI = Identifier.withDefaultNamespace("container/beacon/button_highlighted");
	private static final Identifier SPR_CONFIRM = Identifier.withDefaultNamespace("container/beacon/confirm");
	private Identifier pickerItem = null;
	private List<FetchRecipe> pickerRecipes = List.of();
	private final Set<String> pickerChosen = new LinkedHashSet<>();
	private int pickerScroll = 0;
	private int pickerHover = -1;
	private long pickerHoverMs = 0L;
	private int pkX;
	private int pkY;
	private int pkW;
	private int pkH;
	private int pkRows;
	private int pkCols = 1;
	private long lastPickMs = 0L;
	private double lastPickX;
	private double lastPickY;

	RecipeSelectedPanel(Font font, ContainerIndex index, SearchState searchState, FetchClientConfig config, RecipePlanState planState, int width) {
		this.width = width;
		this.font = font;
		this.index = index;
		this.searchState = searchState;
		this.config = config;
		this.planState = planState;
	}

	// ---------------------------------------------------------------- layout

	private int columns() {
		return Math.max(1, (width - PAD * 2 - SCROLLBAR_W) / SLOT);
	}

	private int gridX() {
		return originX + PAD;
	}

	private int gridY() {
		return originY + HEADER_H;
	}

	private int visibleRows() {
		return Math.max(1, (panelHeight - HEADER_H - FOOTER_H) / SLOT);
	}

	private int totalRows() {
		return (items.size() + columns() - 1) / columns();
	}

	private int maxScroll() {
		return Math.max(0, totalRows() - visibleRows());
	}

	/** The item whose slot is under the mouse, or null. */
	private Identifier itemAt(double mx, double my) {
		int col = (int) Math.floor((mx - gridX()) / SLOT);
		int row = (int) Math.floor((my - gridY()) / SLOT);
		if (mx < gridX() || my < gridY() || col < 0 || col >= columns() || row < 0 || row >= visibleRows()) {
			return null;
		}
		int idx = (scroll + row) * columns() + col;
		return idx >= 0 && idx < items.size() ? items.get(idx) : null;
	}

	private static ItemStack stackOf(Identifier id) {
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item == Items.AIR ? Items.BARRIER : item);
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

	// ---------------------------------------------------------------- rendering

	/** Draws the panel and returns tooltip lines for whatever the mouse is over (or null). */
	List<Component> render(GuiGraphicsExtractor graphics, int x, int y, int h, int mouseX, int mouseY, boolean drawFrame) {
		this.originX = x;
		this.originY = y;
		this.panelHeight = h;
		this.inventory = RecipePlanState.inventoryCounts();
		this.recipeTip = null;
		planState.tick(index, searchState);
		Map<Identifier, Integer> goals = planState.goals();
		this.items = new ArrayList<>(goals.keySet());
		scroll = Math.max(0, Math.min(maxScroll(), scroll));

		if (drawFrame) {
			FetchInventoryWidgets.drawVanillaPanel(graphics, x, y, width, h);
		}
		graphics.text(font, "Selected (" + items.size() + ")", x + PAD, y + 8, TEXT, false);

		if (items.isEmpty()) {
			if (ClientRecipeStore.isEmpty()) {
				graphics.text(font, "No recipes received yet.", x + PAD, gridY() + 2, RED, false);
				graphics.text(font, "Fetch must also be on the", x + PAD, gridY() + 14, TEXT, false);
				graphics.text(font, "server (or single player).", x + PAD, gridY() + 26, TEXT, false);
			} else {
				graphics.text(font, "Click an item in the recipe tabs.", x + PAD, gridY() + 2, TEXT, false);
			}
			return null;
		}

		String clear = "Clear";
		int cw = font.width(clear);
		int cx = x + width - PAD - cw;
		boolean clearHover = FetchInventoryWidgets.isInside(mouseX, mouseY, cx - 2, y + 6, cw + 4, 12);
		graphics.text(font, clear, cx, y + 8, clearHover ? 0xFFAA2222 : TEXT, false);
		if (clearHover) {
			return List.of(Component.literal("Clear all selected items"));
		}

		int cols = columns();
		int visible = visibleRows();
		Identifier hovered = null;
		for (int r = 0; r < visible; r++) {
			for (int c = 0; c < cols; c++) {
				int idx = (scroll + r) * cols + c;
				if (idx >= items.size()) {
					break;
				}
				Identifier id = items.get(idx);
				int sx = gridX() + c * SLOT;
				int sy = gridY() + r * SLOT;
				FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT, false, false);
				graphics.item(stackOf(id), sx + 1, sy + 1);
				int need = goals.getOrDefault(id, 1);
				if (need > 1) {
					String count = need > 9_999 ? "9999+" : String.valueOf(need);
					graphics.text(font, count, sx + SLOT - 1 - font.width(count), sy + SLOT - 9, 0xFFFFFFFF, true);
				}
				if (FetchInventoryWidgets.isInside(mouseX, mouseY, sx, sy, SLOT, SLOT)) {
					graphics.fill(sx + 1, sy + 1, sx + SLOT - 1, sy + SLOT - 1, 0x60FFFFFF);
					hovered = id;
				}
			}
		}

		if (totalRows() > visible) {
			int trackX = x + width - SCROLLBAR_W;
			int trackH = visible * SLOT;
			graphics.fill(trackX, gridY(), trackX + 2, gridY() + trackH, 0xFF8B8B8B);
			int thumbH = Math.max(8, trackH * visible / totalRows());
			int thumbY = gridY() + (maxScroll() == 0 ? 0 : (trackH - thumbH) * scroll / maxScroll());
			graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFF404040);
		}
		if (!java.util.Objects.equals(hovered, hoveredItem)) {
			hoveredItem = hovered;
			hoverStartMs = System.currentTimeMillis();
		}
		if (hovered != null) {
			recipeTip = recipeTip(hovered, goals.getOrDefault(hovered, 1), System.currentTimeMillis() - hoverStartMs);
		}
		return null;
	}

	/** The recipe tooltip for the slot hovered in the last {@link #render}, or null. */
	RecipeTooltipRenderer.Tip recipeTip() {
		return recipeTip;
	}

	/** Recipes of {@code item}: the one the plan uses first, then by station order, so cycling is stable. */
	private List<FetchRecipe> recipesOf(Identifier item) {
		List<FetchRecipe> all = new ArrayList<>(ClientRecipeStore.recipesFor(item));
		var plan = planState.plan();
		String planned = null;
		if (plan != null) {
			for (CraftPlanner.Step<Identifier> step : plan.steps()) {
				if (item.equals(step.recipe().result())) {
					planned = step.recipe().id();
					break;
				}
			}
		}
		final String plannedId = planned;
		all.sort(Comparator
				.comparingInt((FetchRecipe r) -> r.id().toString().equals(plannedId) ? 0 : 1)
				.thenComparing(FetchRecipe::station, ClientRecipeStore.stationComparator())
				.thenComparing(r -> r.id().toString()));
		// A pinned item only shows the recipes the player picked.
		Set<String> pinned = planState.pinnedRecipes(item);
		if (!pinned.isEmpty()) {
			List<FetchRecipe> only = new ArrayList<>();
			for (FetchRecipe r : all) {
				if (pinned.contains(r.id().toString())) {
					only.add(r);
				}
			}
			if (!only.isEmpty()) {
				all = only;
			}
		}
		return all.size() > MAX_RECIPES ? new ArrayList<>(all.subList(0, MAX_RECIPES)) : all;
	}

	/**
	 * The tooltip for a picked item: its name, then the recipe type icon and the recipe laid out as a pattern.
	 * When the item has several recipes (other types, or other ways in the same type) they take turns over time.
	 */
	private RecipeTooltipRenderer.Tip recipeTip(Identifier item, int need, long elapsedMs) {
		String title = stackOf(item).getHoverName().getString() + (need > 1 ? " x" + need : "");
		List<FetchRecipe> recipes = recipesOf(item);
		if (recipes.isEmpty()) {
			boolean enough = stock(item) >= need;
			return new RecipeTooltipRenderer.Tip(title, null, null, null, 0, 0, List.of(),
					enough ? "Already have enough" : "No crafting recipe", enough ? 0xFF55FF55 : 0xFFFF5555, null);
		}
		int recipeIdx = (int) ((elapsedMs / RECIPE_CYCLE_MS) % recipes.size());
		FetchRecipe recipe = recipes.get(recipeIdx);
		String page = recipes.size() > 1 ? (recipeIdx + 1) + "/" + recipes.size() : null;
		// Hint that another recipe can be chosen (only when the item really has several).
		String hint = ClientRecipeStore.recipesFor(item).size() > 1 ? "Shift+click: change recipe" : null;
		return buildTip(title, need, recipe, page, hint, elapsedMs);
	}

	/** The recipe tooltip of one specific recipe: type icon plus the pattern with availability tints. */
	private RecipeTooltipRenderer.Tip buildTip(String title, int need, FetchRecipe recipe, String page, String hint, long elapsedMs) {
		int optionTick = (int) (elapsedMs / OPTION_CYCLE_MS);
		int crafts = (need + recipe.resultCount() - 1) / recipe.resultCount();

		// Fuel (optional slots) is neither part of the pattern nor counted.
		List<RecipeSlot> slots = recipe.slots();
		int w = recipe.gridWidth();
		int h = recipe.gridHeight();
		boolean shaped = w > 0 && h > 0 && w * h == slots.size();

		// How many slots want the same set of items: the amount needed in total is crafts x that.
		Map<List<Identifier>, Integer> occurrences = new LinkedHashMap<>();
		for (RecipeSlot slot : slots) {
			if (!slot.isEmpty() && !slot.optional()) {
				occurrences.merge(slot.options(), 1, Integer::sum);
			}
		}
		Map<List<Identifier>, Integer> tints = new LinkedHashMap<>();
		Map<List<Identifier>, List<Identifier>> ordered = new LinkedHashMap<>();
		CraftPlanner<Identifier> planner = ClientRecipeStore.planner();
		for (Map.Entry<List<Identifier>, Integer> group : occurrences.entrySet()) {
			int totalNeed = crafts * group.getValue();
			int best = 0;
			boolean craftable = false;
			List<Identifier> byStock = new ArrayList<>(group.getKey());
			Map<Identifier, Integer> counts = new LinkedHashMap<>();
			for (Identifier option : group.getKey()) {
				int have = stock(option);
				counts.put(option, have);
				best = Math.max(best, have);
				craftable |= planner != null && planner.isCraftable(option);
			}
			byStock.sort(Comparator.comparingInt((Identifier o) -> -counts.get(o)));
			ordered.put(group.getKey(), byStock);
			tints.put(group.getKey(), best >= totalNeed ? TINT_OK : (craftable ? TINT_CRAFTABLE : TINT_MISSING));
		}

		List<RecipeTooltipRenderer.Cell> cells = new ArrayList<>();
		int cols;
		int rows;
		if (shaped) {
			cols = w;
			rows = h;
		} else {
			int n = occurrences.values().stream().mapToInt(Integer::intValue).sum();
			cols = Math.max(1, Math.min(3, n));
			rows = Math.max(1, (n + cols - 1) / cols);
		}
		int compact = 0;
		for (int i = 0; i < slots.size(); i++) {
			RecipeSlot slot = slots.get(i);
			if (slot.optional()) {
				continue;
			}
			int col;
			int row;
			if (shaped) {
				col = i % w;
				row = i / w;
			} else {
				if (slot.isEmpty()) {
					continue;
				}
				col = compact % cols;
				row = compact / cols;
				compact++;
			}
			if (slot.isEmpty()) {
				continue;
			}
			List<Identifier> options = ordered.get(slot.options());
			Identifier shown = options.get(optionTick % options.size());
			cells.add(new RecipeTooltipRenderer.Cell(col, row, shown, tints.get(slot.options()), crafts));
		}

		Identifier stationItem = recipe.stationIsItem() ? recipe.station() : null;
		String stationText = recipe.stationIsItem() ? null : stationLabel(recipe.station());
		return new RecipeTooltipRenderer.Tip(title, page, stationItem, stationText, cols, rows, cells, null, 0, hint);
	}

	// ---------------------------------------------------------------- recipe picker

	boolean pickerOpen() {
		return pickerItem != null;
	}

	/**
	 * Opens the recipe picker for {@code item}. Returns false (and opens nothing) when the item has fewer than two
	 * recipes, because there is nothing to choose. Recipes pinned earlier start out selected.
	 */
	boolean openPicker(Identifier item) {
		List<FetchRecipe> all = new ArrayList<>(ClientRecipeStore.recipesFor(item));
		net.drs.fetch.Fetch.LOGGER.info("[Fetch] openPicker {} recipes={}", item, all.size());
		if (all.size() < 2) {
			return false;
		}
		all.sort(Comparator
				.comparing(FetchRecipe::station, ClientRecipeStore.stationComparator())
				.thenComparing(r -> r.id().toString()));
		pickerItem = item;
		pickerRecipes = all;
		pickerChosen.clear();
		for (String id : planState.pinnedRecipes(item)) {
			for (FetchRecipe r : all) {
				if (r.id().toString().equals(id)) {
					pickerChosen.add(id);
				}
			}
		}
		pickerScroll = 0;
		pickerHover = -1;
		return true;
	}

	/** Closes the picker without saving. Returns true when it was open. */
	boolean cancelPicker() {
		boolean was = pickerItem != null;
		pickerItem = null;
		pickerRecipes = List.of();
		pickerChosen.clear();
		pickerHover = -1;
		return was;
	}

	private void confirmPicker() {
		if (pickerItem != null) {
			// Nothing picked means "automatic": the planner chooses the recipe that suits what the player owns.
			planState.setRecipes(pickerItem, new ArrayList<>(pickerChosen), index, searchState);
		}
		cancelPicker();
	}

	/** 1-based position of recipe {@code idx} among the picker recipes that share its recipe type. */
	private int nthOfStation(int idx) {
		FetchRecipe recipe = pickerRecipes.get(idx);
		int before = 0;
		for (int i = 0; i < idx; i++) {
			if (pickerRecipes.get(i).station().equals(recipe.station())) {
				before++;
			}
		}
		return before + 1;
	}

	private int pickerDoneX() {
		return pkX + pkW - PK_PAD - PK_DONE;
	}

	private int pickerDoneY() {
		return pkY + pkH - PK_FOOT + 2;
	}

	/** Index of the recipe icon under the mouse, or -1. */
	private int pickerRowAt(double mx, double my) {
		int gx = pkX + PK_PAD;
		int gy = pkY + PK_HEAD;
		if (mx < gx || my < gy || mx >= gx + pkCols * PK_ROW || my >= gy + pkRows * PK_ROW) {
			return -1;
		}
		int col = (int) ((mx - gx) / PK_ROW);
		int row = (int) ((my - gy) / PK_ROW);
		int idx = (pickerScroll + row) * pkCols + col;
		return idx >= 0 && idx < pickerRecipes.size() ? idx : -1;
	}

	/**
	 * Draws the recipe picker over the panel. One icon per recipe (left click toggles it, hover shows its
	 * pattern as a tooltip) and a Done button. Returns plain tooltip lines (Done button) or null; a recipe pattern
	 * for a hovered row is available from {@link #recipeTip()}.
	 */
	List<Component> renderPicker(GuiGraphicsExtractor graphics, int x, int y, int h, int mouseX, int mouseY) {
		this.originX = x;
		this.originY = y;
		this.panelHeight = h;
		this.recipeTip = null;
		if (pickerItem == null) {
			return null;
		}
		this.inventory = RecipePlanState.inventoryCounts();

		int maxCols = Math.max(1, (width - 16 - PK_PAD * 2) / PK_ROW);
		pkCols = Math.max(1, Math.min(pickerRecipes.size(), maxCols));
		int totalRows = (pickerRecipes.size() + pkCols - 1) / pkCols;
		int maxRows = Math.max(1, (h - 12 - PK_HEAD - PK_FOOT) / PK_ROW);
		pkRows = Math.min(totalRows, maxRows);
		pickerScroll = Math.max(0, Math.min(totalRows - pkRows, pickerScroll));
		// Wide enough for the icons and for the item icon + check button in the footer.
		pkW = Math.max(pkCols * PK_ROW, 4 * PK_ROW) + PK_PAD * 2;
		pkH = PK_HEAD + pkRows * PK_ROW + PK_FOOT;
		pkX = x + (width - pkW) / 2;
		pkY = y + (h - pkH) / 2;

		// Dim what is behind so the popup reads as a modal tab.
		graphics.fill(x + 3, y + 3, x + width - 3, y + h - 3, 0xA0000000);
		FetchInventoryWidgets.drawVanillaPanel(graphics, pkX, pkY, pkW, pkH);
		graphics.item(stackOf(pickerItem), pkX + PK_PAD, pkY + 2);

		int hover = pickerRowAt(mouseX, mouseY);
		if (hover != pickerHover) {
			pickerHover = hover;
			pickerHoverMs = System.currentTimeMillis();
		}
		// Icons only: one slot per recipe showing its recipe type (crafting table, furnace, ...). Picked ones are
		// highlighted; the pattern shows as a tooltip on hover.
		for (int r = 0; r < pkRows; r++) {
			for (int c = 0; c < pkCols; c++) {
				int idx = (pickerScroll + r) * pkCols + c;
				if (idx >= pickerRecipes.size()) {
					break;
				}
				FetchRecipe recipe = pickerRecipes.get(idx);
				boolean chosen = pickerChosen.contains(recipe.id().toString());
				int sx = pkX + PK_PAD + c * PK_ROW;
				int sy = pkY + PK_HEAD + r * PK_ROW;
				FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, PK_ROW, chosen, idx == hover);
				Item stationItem = recipe.stationIsItem() ? BuiltInRegistries.ITEM.getValue(recipe.station()) : Items.AIR;
				graphics.item(new ItemStack(stationItem == Items.AIR ? Items.KNOWLEDGE_BOOK : stationItem), sx + 1, sy + 1);
				if (chosen) {
					graphics.fill(sx + 1, sy + 1, sx + PK_ROW - 1, sy + PK_ROW - 1, 0x6040C040);
				}
				// Several recipes of the same type look identical: number the later ones.
				int nth = nthOfStation(idx);
				if (nth > 1) {
					FetchInventoryWidgets.drawMiniCount(graphics, font, sx, sy, PK_ROW, nth);
				}
			}
		}

		if (totalRows > pkRows) {
			int trackX = pkX + pkW - 4;
			int trackH = pkRows * PK_ROW;
			int trackY = pkY + PK_HEAD;
			graphics.fill(trackX, trackY, trackX + 2, trackY + trackH, 0xFF8B8B8B);
			int thumbH = Math.max(8, trackH * pkRows / totalRows);
			int maxScr = totalRows - pkRows;
			int thumbY = trackY + (maxScr == 0 ? 0 : (trackH - thumbH) * pickerScroll / maxScr);
			graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFF404040);
		}

		// Footer: the Done (check) button. Picking nothing means "automatic".
		int dx = pickerDoneX();
		int dy = pickerDoneY();
		boolean doneHover = FetchInventoryWidgets.isInside(mouseX, mouseY, dx, dy, PK_DONE, PK_DONE);
		// Minecraft's own green check button (the beacon confirm button).
		graphics.blitSprite(GuiPipeline.TEXTURED, doneHover ? SPR_BTN_HI : SPR_BTN, dx, dy, PK_DONE, PK_DONE);
		graphics.blitSprite(GuiPipeline.TEXTURED, SPR_CONFIRM, dx + 2, dy + 2, 18, 18);

		if (doneHover) {
			return List.of(Component.literal(pickerChosen.isEmpty()
					? "Save: the best recipe is picked automatically"
					: "Save and select these recipes' materials"));
		}
		if (hover >= 0) {
			FetchRecipe recipe = pickerRecipes.get(hover);
			int need = Math.max(1, planState.goals().getOrDefault(pickerItem, 1));
			String title = stackOf(pickerItem).getHoverName().getString() + (need > 1 ? " x" + need : "");
			recipeTip = buildTip(title, need, recipe, null, null, System.currentTimeMillis() - pickerHoverMs);
		}
		return null;
	}

	/** Click while the picker is open. Always handled: a click outside the popup cancels it. */
	boolean pickerClicked(double mx, double my, int button) {
		if (pickerItem == null) {
			return false;
		}
		net.drs.fetch.Fetch.LOGGER.info("[Fetch] pickerClicked {},{} button={} popup={},{} {}x{}", mx, my, button, pkX, pkY, pkW, pkH);
		if (!FetchInventoryWidgets.isInside(mx, my, pkX, pkY, pkW, pkH)) {
			cancelPicker();
			return FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight);
		}
		if (button != 0) {
			return true;
		}
		// Some devices (touch) deliver the same press twice; a duplicate would toggle the row straight back.
		long now = System.currentTimeMillis();
		if (now - lastPickMs < 120 && mx == lastPickX && my == lastPickY) {
			return true;
		}
		lastPickMs = now;
		lastPickX = mx;
		lastPickY = my;
		if (FetchInventoryWidgets.isInside(mx, my, pickerDoneX(), pickerDoneY(), PK_DONE, PK_DONE)) {
			confirmPicker();
			return true;
		}
		int row = pickerRowAt(mx, my);
		if (row >= 0) {
			String id = pickerRecipes.get(row).id().toString();
			if (!pickerChosen.remove(id)) {
				pickerChosen.add(id);
			}
		}
		return true;
	}

	boolean pickerScrolled(double mx, double my, int delta) {
		if (pickerItem == null) {
			return false;
		}
		if (FetchInventoryWidgets.isInside(mx, my, pkX, pkY, pkW, pkH)) {
			int totalRows = (pickerRecipes.size() + pkCols - 1) / pkCols;
			pickerScroll = Math.max(0, Math.min(Math.max(0, totalRows - pkRows), pickerScroll - delta));
		}
		return true;
	}

	// ---------------------------------------------------------------- input

	/** Click on the Selected tab. {@code button} 0 = left, 1 = right (opens the recipe picker for the item). */
	boolean mouseClicked(double mx, double my, int button, boolean shift, boolean ctrl) {
		if (pickerItem != null) {
			return pickerClicked(mx, my, button);
		}
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		if (button == 0 && planState.hasGoals()) {
			int cw = font.width("Clear");
			int cx = originX + width - PAD - cw;
			if (FetchInventoryWidgets.isInside(mx, my, cx - 2, originY + 6, cw + 4, 12)) {
				planState.clear(index, searchState);
				scroll = 0;
				return true;
			}
		}
		Identifier item = itemAt(mx, my);
		if (item == null) {
			return true;
		}
		if (button == 1) {
			openPicker(item);
			return true;
		}
		if (button != 0) {
			return true;
		}
		if (ctrl) {
			planState.setQuantity(item, 0, index, searchState);
		} else if (shift) {
			// Shift+click changes the recipe; items with a single recipe keep showing JEI's uses.
			if (!openPicker(item)) {
				FetchJei.showUses(item);
			}
		} else {
			FetchJei.showRecipes(item);
		}
		return true;
	}

	boolean mouseScrolled(double mx, double my, int delta, boolean shift) {
		if (pickerItem != null) {
			return pickerScrolled(mx, my, delta);
		}
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		Identifier item = itemAt(mx, my);
		if (item != null) {
			int step = shift ? 64 : 1;
			int current = planState.goals().getOrDefault(item, 1);
			planState.setQuantity(item, Math.max(1, current + delta * step), index, searchState);
			return true;
		}
		scroll = Math.max(0, Math.min(maxScroll(), scroll - delta));
		return true;
	}
}
