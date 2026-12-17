package net.drs.fetch.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.drs.fetch.client.FetchClient;
import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.client.recipe.ClientRecipeStore.RecipeTab;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.client.ui.FetchInventoryWidgets.Catalog;
import net.drs.fetch.client.ui.FetchInventoryWidgets.CategoryEntry;
import net.drs.fetch.client.ui.FetchInventoryWidgets.ItemEntry;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Minecraft inventory-styled item browser for Fetch:
 * - Top: Creative-style category tabs
 * - Center: Vanilla beveled panel with search bar, 18x18 recessed item slots, and scrollbar
 * - Right: Selected items panel with target quantities
 */
public final class FetchSearchScreen extends Screen {
	private static final int COLUMNS = 10;
	private static final int SLOT_SIZE = 18;
	private static final int GRID_WIDTH = COLUMNS * SLOT_SIZE;
	private static final int SCROLLBAR_W = 14;
	private static final int PANEL_PAD = 8;
	private static final int MAIN_W = PANEL_PAD * 2 + GRID_WIDTH + 4 + SCROLLBAR_W;

	private static final int TAB_W = 26;
	private static final int TAB_H = 32;
	private static final int TAB_STEP = 27;

	private static final int RIGHT_COLS = 5;
	private static final int RIGHT_WIDTH = PANEL_PAD * 2 + RIGHT_COLS * SLOT_SIZE;
	private static final int GAP = 6;

	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private final boolean showSurvivalTab;
	private final ItemStack survivalTabIcon = new ItemStack(Items.CHEST);

	private final Catalog catalog;
	private Catalog recipeCatalog;
	private List<Identifier> recipeTabKeys = List.of();
	private final RecipePlanState planState = FetchClient.RECIPE_PLAN;
	private RecipePlanPanel planPanel;
	private boolean recipeMode;
	private int otherCategoryIndex = 0;
	private int otherCatScrollCol = 0;
	private final ItemStack recipesTabIcon = new ItemStack(Items.CRAFTING_TABLE);
	private final List<ItemEntry> filteredItems = new ArrayList<>();

	private int selectedCategoryIndex = 0;
	private EditBox searchBox;

	private Identifier expandedSelectedItem = null;
	private EditBox customQtyBox;
	private Button customQtyApplyBtn;

	private int gridScrollRow = 0;
	private int catScrollCol = 0;

	private int panelX;
	private int panelY;
	private int panelH;
	private int gridLeft;
	private int gridTop;
	private int scrollbarX;
	private int gridHeight;
	private int rightPanelX;
	private int visibleGridRows;
	private int visibleCatCols;

	public FetchSearchScreen(ContainerIndex index, SearchState searchState, FetchClientConfig config) {
		this(index, searchState, config, false);
	}

	public FetchSearchScreen(ContainerIndex index, SearchState searchState, FetchClientConfig config, boolean startInRecipes) {
		super(Component.literal("Fetch"));
		this.index = Objects.requireNonNull(index, "index");
		this.searchState = Objects.requireNonNull(searchState, "searchState");
		this.config = Objects.requireNonNull(config, "config");
		Minecraft mc = Minecraft.getInstance();
		this.showSurvivalTab = mc.player != null && !mc.player.isCreative();
		this.catalog = FetchInventoryWidgets.buildCatalog(mc);
		if (startInRecipes) {
			enterRecipeMode(false);
		}
	}

	/** Swaps the top tab row between item categories and recipe types, keeping each side's selection. */
	private void enterRecipeMode(boolean refilter) {
		buildRecipeCatalog();
		int cat = selectedCategoryIndex;
		int scroll = catScrollCol;
		selectedCategoryIndex = otherCategoryIndex;
		catScrollCol = otherCatScrollCol;
		otherCategoryIndex = cat;
		otherCatScrollCol = scroll;
		recipeMode = true;
		expandedSelectedItem = null;
		if (selectedCategoryIndex >= recipeCatalog.categories().size()) {
			selectedCategoryIndex = 0;
		}
		if (refilter) {
			onModeChanged();
		}
	}

	private void leaveRecipeMode() {
		int cat = selectedCategoryIndex;
		int scroll = catScrollCol;
		selectedCategoryIndex = otherCategoryIndex;
		catScrollCol = otherCatScrollCol;
		otherCategoryIndex = cat;
		otherCatScrollCol = scroll;
		recipeMode = false;
		onModeChanged();
	}

	private void onModeChanged() {
		if (customQtyBox != null) {
			this.resize(this.width, this.height);
		}
	}

	private void buildRecipeCatalog() {
		List<CategoryEntry> categories = new ArrayList<>();
		List<Identifier> keys = new ArrayList<>();
		categories.add(new CategoryEntry(Component.literal("All Recipes"), new ItemStack(Items.KNOWLEDGE_BOOK),
				Set.copyOf(ClientRecipeStore.allResultItems())));
		keys.add(null);
		for (RecipeTab tab : ClientRecipeStore.tabs()) {
			ItemStack icon = new ItemStack(Items.KNOWLEDGE_BOOK);
			if (tab.isItem()) {
				Item stationItem = BuiltInRegistries.ITEM.getValue(tab.key());
				if (stationItem != Items.AIR) {
					icon = new ItemStack(stationItem);
				}
			}
			categories.add(new CategoryEntry(Component.literal(RecipePlanPanel.stationLabel(tab.key())), icon, tab.results()));
			keys.add(tab.key());
		}
		this.recipeCatalog = new Catalog(catalog.items(), List.copyOf(categories));
		this.recipeTabKeys = java.util.Collections.unmodifiableList(new ArrayList<>(keys)); // index 0 is intentionally null ("All Recipes"); List.copyOf rejects nulls
	}

	private Catalog activeCatalog() {
		return recipeMode && recipeCatalog != null ? recipeCatalog : catalog;
	}

	private int recipesTabX() {
		return panelX + 4 + (showSurvivalTab ? TAB_STEP + 4 : 0);
	}

	private int categoryStartX() {
		return recipesTabX() + TAB_STEP + 4;
	}

	@Override
	protected void init() {
		super.init();
		this.panelX = (this.width - MAIN_W) / 2;
		if (recipeMode) {
			this.panelX = Math.max(2, Math.min(this.panelX, this.width - MAIN_W - GAP - RecipePlanPanel.WIDTH - 2));
		}
		this.panelY = 30;
		this.gridLeft = this.panelX + PANEL_PAD;
		this.scrollbarX = this.gridLeft + GRID_WIDTH + 4;
		this.gridTop = this.panelY + 26;
		this.rightPanelX = this.panelX + MAIN_W + GAP;

		int availableHeight = Math.max(4 * SLOT_SIZE, this.height - this.gridTop - 24);
		this.visibleGridRows = Math.max(4, Math.min(9, availableHeight / SLOT_SIZE));
		this.gridHeight = this.visibleGridRows * SLOT_SIZE;
		this.panelH = (this.gridTop - this.panelY) + this.gridHeight + PANEL_PAD;
		this.visibleCatCols = Math.max(1, (MAIN_W - 8) / TAB_STEP);

		int searchW = Math.min(100, MAIN_W / 2);
		int searchX = this.panelX + MAIN_W - PANEL_PAD - searchW;
		int searchY = this.panelY + 7;
		this.searchBox = new EditBox(this.font, searchX, searchY, searchW, 14, Component.literal("Search..."));
		this.searchBox.setHint(Component.literal("Search..."));
		this.searchBox.setMaxLength(128);
		this.searchBox.setValue(searchState.lastQuery());
		this.searchBox.setResponder(this::applyFilter);
		this.addRenderableWidget(this.searchBox);
		this.setInitialFocus(this.searchBox);

		this.customQtyBox = new EditBox(this.font, rightPanelX + PANEL_PAD, panelY, 48, 16, Component.literal("Qty"));
		this.customQtyBox.setMaxLength(6);
		this.customQtyBox.setHint(Component.literal("Qty"));
		this.customQtyBox.setVisible(false);
		this.addRenderableWidget(this.customQtyBox);

		this.customQtyApplyBtn = Button.builder(Component.literal("Set"), b -> applyCustomQty())
				.bounds(rightPanelX + PANEL_PAD + 52, panelY, 34, 16).build();

		this.planPanel = new RecipePlanPanel(this.font, index, searchState, config, planState);

		applyFilter(this.searchBox.getValue());
		updateQtyEditorVisibility();
	}

	private void applyCustomQty() {
		if (expandedSelectedItem == null) {
			return;
		}
		try {
			int val = Integer.parseInt(customQtyBox.getValue().trim());
			searchState.setTarget(expandedSelectedItem, Math.max(1, val));
		} catch (NumberFormatException ignored) {
		}
		expandedSelectedItem = null;
		updateQtyEditorVisibility();
	}

	private void updateQtyEditorVisibility() {
		boolean show = expandedSelectedItem != null && searchState.isDirectSelected(expandedSelectedItem);
		if (!show) {
			expandedSelectedItem = null;
		}
		customQtyBox.setVisible(show);
		if (show) {
			if (!this.children().contains(customQtyApplyBtn)) {
				this.addRenderableWidget(customQtyApplyBtn);
			}
		} else {
			this.removeWidget(customQtyApplyBtn);
		}
	}

	private void applyFilter(String rawQuery) {
		searchState.setLastQuery(rawQuery);
		filteredItems.clear();
		if (recipeMode) {
			if (!ClientRecipeStore.isEmpty()) {
				buildRecipeCatalog();
				if (selectedCategoryIndex >= recipeCatalog.categories().size()) {
					selectedCategoryIndex = 0;
				}
				filteredItems.addAll(FetchInventoryWidgets.filterItems(recipeCatalog, selectedCategoryIndex, rawQuery));
			}
		} else {
			filteredItems.addAll(FetchInventoryWidgets.filterItems(catalog, selectedCategoryIndex, rawQuery));
		}
		this.gridScrollRow = 0;
	}

	private boolean shouldShowRightPanel() {
		return !searchState.directSelectedItems().isEmpty();
	}

	private int computeRightBoxHeight() {
		int count = searchState.directSelectedItems().size();
		int rows = Math.max(1, (count + RIGHT_COLS - 1) / RIGHT_COLS);
		int h = 20 + rows * SLOT_SIZE + PANEL_PAD;
		if (customQtyBox.isVisible()) {
			h += 22;
		}
		return h;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		this.extractTransparentBackground(graphics);

		int rightBoxH = !recipeMode && shouldShowRightPanel() ? computeRightBoxHeight() : 0;
		if (!recipeMode && customQtyBox.isVisible()) {
			int rows = Math.max(1, (searchState.directSelectedItems().size() + RIGHT_COLS - 1) / RIGHT_COLS);
			int editorY = panelY + 20 + rows * SLOT_SIZE + 2;
			customQtyBox.setPosition(rightPanelX + PANEL_PAD, editorY);
			customQtyApplyBtn.setPosition(rightPanelX + PANEL_PAD + 52, editorY);
		}

		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();

		// Top creative-style category tabs (inactive tabs behind main panel)
		Component catTooltip = renderCategoryTabs(graphics, mouseX, mouseY, false);

		// Main Minecraft inventory-styled panel
		FetchInventoryWidgets.drawVanillaPanel(graphics, panelX, panelY, MAIN_W, panelH);

		// Active tab drawn in front of top border
		Component activeTabTooltip = renderCategoryTabs(graphics, mouseX, mouseY, true);
		if (catTooltip == null) {
			catTooltip = activeTabTooltip;
		}

		// Category title in header
		Component title = selectedCategoryIndex >= 0 && selectedCategoryIndex < activeCatalog().categories().size()
				? activeCatalog().categories().get(selectedCategoryIndex).label()
				: Component.literal("Items");
		int maxTitleW = (searchBox.getX() - 6) - (panelX + PANEL_PAD);
		String clippedTitle = this.font.plainSubstrByWidth(title.getString(), Math.max(20, maxTitleW));
		graphics.text(this.font, clippedTitle, panelX + PANEL_PAD, panelY + 10, FetchInventoryWidgets.TEXT_DARK, false);

		super.extractRenderState(graphics);

		ItemEntry hoveredGridItem = renderCenterGrid(graphics, mouseX, mouseY);
		int totalRows = (filteredItems.size() + COLUMNS - 1) / COLUMNS;
		int maxScroll = Math.max(0, totalRows - this.visibleGridRows);
		FetchInventoryWidgets.drawScrollbar(graphics, scrollbarX, gridTop, SCROLLBAR_W, gridHeight, gridScrollRow, maxScroll);

		List<Component> rightTooltip;
		if (recipeMode) {
			int planX = Math.min(panelX + MAIN_W + GAP, this.width - RecipePlanPanel.WIDTH - 2);
			rightTooltip = planPanel.render(graphics, planX, panelY, panelH, mouseX, mouseY);
		} else {
			rightTooltip = shouldShowRightPanel()
					? renderRightPanel(graphics, mouseX, mouseY, rightBoxH)
					: null;
		}

		if (rightTooltip != null) {
			FetchInventoryWidgets.setTooltipNow(graphics, this.font, rightTooltip, mouseX, mouseY);
		} else if (hoveredGridItem != null) {
			var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, hoveredGridItem.id());
			List<Component> lines = new ArrayList<>(FetchInventoryWidgets.buildItemTooltip(hoveredGridItem.stack(), nearby, null, false));
			if (recipeMode) {
				int n = ClientRecipeStore.recipesFor(hoveredGridItem.id()).size();
				lines.add(Component.literal(n + (n == 1 ? " recipe" : " recipes")).withStyle(s -> s.withColor(0x55FFFF)));
				lines.add(Component.literal("Click: plan crafting (selects ingredients)").withStyle(s -> s.withColor(0xAAAAAA)));
			}
			FetchInventoryWidgets.setTooltipNow(graphics, this.font, lines, mouseX, mouseY);
		} else if (catTooltip != null) {
			FetchInventoryWidgets.setTooltipNow(graphics, this.font, List.of(catTooltip), mouseX, mouseY);
		}
	}

	private Component renderCategoryTabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean drawActiveOnly) {
		Component hoveredLabel = null;
		int tabBarY = panelY - 28;
		if (showSurvivalTab && !drawActiveOnly) {
			int sx = panelX + 4;
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, sx, tabBarY, TAB_W, TAB_H);
			FetchInventoryWidgets.drawCreativeTab(graphics, sx, tabBarY, TAB_W, TAB_H, survivalTabIcon, false, hovered);
			if (hovered) {
				hoveredLabel = Component.literal("Survival Inventory");
			}
		}
		if (recipeMode == drawActiveOnly) {
			int rx = recipesTabX();
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, rx, tabBarY, TAB_W, TAB_H);
			FetchInventoryWidgets.drawCreativeTab(graphics, rx, tabBarY, TAB_W, TAB_H, recipesTabIcon, recipeMode, hovered);
			if (hovered) {
				hoveredLabel = Component.literal(recipeMode ? "Recipes (click to go back to items)" : "Recipes");
			}
		}
		int catStartX = categoryStartX();
		List<CategoryEntry> cats = activeCatalog().categories();
		int availCatTabs = Math.max(1, (panelX + MAIN_W - 4 - catStartX) / TAB_STEP);
		for (int i = 0; i < availCatTabs; i++) {
			int idx = catScrollCol + i;
			if (idx >= cats.size()) {
				break;
			}
			boolean active = idx == selectedCategoryIndex;
			if (active != drawActiveOnly) {
				continue;
			}
			CategoryEntry cat = cats.get(idx);
			int x = catStartX + i * TAB_STEP;
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, x, tabBarY, TAB_W, TAB_H);
			FetchInventoryWidgets.drawCreativeTab(graphics, x, tabBarY, TAB_W, TAB_H, cat.icon(), active, hovered);
			if (hovered) {
				hoveredLabel = cat.label();
			}
		}
		return hoveredLabel;
	}

	private ItemEntry renderCenterGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		ItemEntry hoveredEntry = null;
		Set<Identifier> craftableNow = new LinkedHashSet<>();
		if (recipeMode) {
			var inventory = RecipePlanState.inventoryCounts();
			int from = this.gridScrollRow * COLUMNS;
			int to = Math.min(filteredItems.size(), from + this.visibleGridRows * COLUMNS);
			for (int i = from; i < to; i++) {
				Identifier id = filteredItems.get(i).id();
				if (ClientRecipeStore.canCraftNow(id, item -> RecipePlanState.stock(index, inventory, item))) {
					craftableNow.add(id);
				}
			}
		}
		int startIndex = this.gridScrollRow * COLUMNS;
		int maxVisible = this.visibleGridRows * COLUMNS;

		for (int i = 0; i < maxVisible; i++) {
			int idx = startIndex + i;
			int col = i % COLUMNS;
			int row = i / COLUMNS;
			int x = this.gridLeft + col * SLOT_SIZE;
			int y = this.gridTop + row * SLOT_SIZE;

			if (idx >= filteredItems.size()) {
				FetchInventoryWidgets.drawVanillaSlot(graphics, x, y, SLOT_SIZE, false, false);
				continue;
			}
			ItemEntry entry = filteredItems.get(idx);
			boolean selected = recipeMode ? planState.isGoal(entry.id()) : searchState.isDirectSelected(entry.id());
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, x, y, SLOT_SIZE, SLOT_SIZE);
			FetchInventoryWidgets.drawVanillaSlot(graphics, x, y, SLOT_SIZE, selected, hovered);
			graphics.item(entry.stack(), x + 1, y + 1);
			if (recipeMode && craftableNow.contains(entry.id())) {
				graphics.fill(x + 1, y + 1, x + 4, y + 4, 0xFF55FF55);
			}
			if (hovered) {
				hoveredEntry = entry;
			}
		}
		return hoveredEntry;
	}

	private List<Component> renderRightPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int boxH) {
		FetchInventoryWidgets.drawVanillaPanel(graphics, rightPanelX, panelY, RIGHT_WIDTH, boxH);
		graphics.text(this.font, "Selected", rightPanelX + PANEL_PAD, panelY + 8, FetchInventoryWidgets.TEXT_DARK, false);

		List<Map.Entry<Identifier, Integer>> list = new ArrayList<>(searchState.directSelectedItems().entrySet());
		List<Component> tooltip = null;
		int innerTop = panelY + 20;
		for (int i = 0; i < list.size(); i++) {
			Map.Entry<Identifier, Integer> entry = list.get(i);
			int col = i % RIGHT_COLS;
			int row = i / RIGHT_COLS;
			int sx = rightPanelX + PANEL_PAD + col * SLOT_SIZE;
			int sy = innerTop + row * SLOT_SIZE;

			boolean active = entry.getKey().equals(expandedSelectedItem);
			boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, sx, sy, SLOT_SIZE, SLOT_SIZE);
			FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT_SIZE, active, hovered);

			Item item = BuiltInRegistries.ITEM.getValue(entry.getKey());
			ItemStack stack = new ItemStack(item);
			graphics.item(stack, sx + 1, sy + 1);
			FetchInventoryWidgets.drawMiniCount(graphics, this.font, sx, sy, SLOT_SIZE, entry.getValue());

			if (hovered) {
				var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, entry.getKey());
				tooltip = FetchInventoryWidgets.buildItemTooltip(stack, nearby, entry.getValue(), false);
			}
		}
		return tooltip;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == 0) {
			double mx = event.x();
			double my = event.y();

			// Top tabs: Survival Inventory, Recipes, then categories (item categories or recipe types)
			int tabBarY = panelY - 28;
			if (showSurvivalTab && FetchInventoryWidgets.isInside(mx, my, panelX + 4, tabBarY, TAB_W, TAB_H)) {
				Minecraft mc = Minecraft.getInstance();
				if (mc.player != null) {
					mc.setScreenAndShow(new InventoryScreen(mc.player));
				}
				return true;
			}
			if (FetchInventoryWidgets.isInside(mx, my, recipesTabX(), tabBarY, TAB_W, TAB_H)) {
				if (recipeMode) {
					leaveRecipeMode();
				} else {
					enterRecipeMode(true);
				}
				return true;
			}
			int catStartX = categoryStartX();
			int availCatTabs = Math.max(1, (panelX + MAIN_W - 4 - catStartX) / TAB_STEP);
			for (int i = 0; i < availCatTabs; i++) {
				int idx = catScrollCol + i;
				if (idx >= activeCatalog().categories().size()) {
					break;
				}
				int x = catStartX + i * TAB_STEP;
				if (FetchInventoryWidgets.isInside(mx, my, x, tabBarY, TAB_W, TAB_H)) {
					this.selectedCategoryIndex = idx;
					applyFilter(this.searchBox.getValue());
					return true;
				}
			}

			// Center item grid
			if (FetchInventoryWidgets.isInside(mx, my, gridLeft, gridTop, GRID_WIDTH, gridHeight)) {
				int col = (int) Math.floor((mx - gridLeft) / SLOT_SIZE);
				int row = (int) Math.floor((my - gridTop) / SLOT_SIZE);
				int idx = (this.gridScrollRow + row) * COLUMNS + col;
				if (idx >= 0 && idx < filteredItems.size()) {
					Identifier clickedId = filteredItems.get(idx).id();
					if (recipeMode) {
						Identifier station = selectedCategoryIndex > 0 && selectedCategoryIndex < recipeTabKeys.size()
								? recipeTabKeys.get(selectedCategoryIndex) : null;
						planState.toggleGoal(clickedId, station, index, searchState);
						return true;
					}
					searchState.toggleItem(clickedId);
					if (clickedId.equals(expandedSelectedItem) && !searchState.isDirectSelected(clickedId)) {
						expandedSelectedItem = null;
					}
					updateQtyEditorVisibility();
					return true;
				}
			}

			// Right panel: crafting plan in recipe mode, Selected otherwise
			if (recipeMode) {
				if (planPanel.mouseClicked(mx, my)) {
					return true;
				}
			} else if (shouldShowRightPanel()) {
				int innerTop = panelY + 20;
				int rCol = (int) Math.floor((mx - (rightPanelX + PANEL_PAD)) / SLOT_SIZE);
				int rRow = (int) Math.floor((my - innerTop) / SLOT_SIZE);

				List<Map.Entry<Identifier, Integer>> list = new ArrayList<>(searchState.directSelectedItems().entrySet());
				int rows = Math.max(1, (list.size() + RIGHT_COLS - 1) / RIGHT_COLS);
				if (rCol >= 0 && rCol < RIGHT_COLS && rRow >= 0 && rRow < rows) {
					int idx = rRow * RIGHT_COLS + rCol;
					if (idx >= 0 && idx < list.size()) {
						Identifier id = list.get(idx).getKey();
						if (event.hasShiftDown()) {
							searchState.setTarget(id, 0);
							if (id.equals(expandedSelectedItem)) {
								expandedSelectedItem = null;
							}
						} else if (id.equals(expandedSelectedItem)) {
							expandedSelectedItem = null;
						} else {
							expandedSelectedItem = id;
							customQtyBox.setValue(String.valueOf(list.get(idx).getValue()));
						}
						updateQtyEditorVisibility();
						return true;
					}
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int delta = verticalAmount > 0 ? 1 : (verticalAmount < 0 ? -1 : 0);
		if (delta == 0) {
			return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
		}

		// Horizontal scroll on top categories bar
		int tabBarY = panelY - 28;
		if (FetchInventoryWidgets.isInside(mouseX, mouseY, panelX, tabBarY, MAIN_W, 28)) {
			int maxScroll = Math.max(0, activeCatalog().categories().size() - visibleCatCols);
			catScrollCol = Math.max(0, Math.min(maxScroll, catScrollCol - delta));
			return true;
		}

		if (recipeMode && planPanel.mouseScrolled(mouseX, mouseY, delta, Minecraft.getInstance().hasShiftDown())) {
			return true;
		}

		if (!recipeMode && shouldShowRightPanel()) {
			boolean shift = Minecraft.getInstance().hasShiftDown();
			int step = shift ? 64 : 1;
			int innerTop = panelY + 20;
			int rCol = (int) Math.floor((mouseX - (rightPanelX + PANEL_PAD)) / SLOT_SIZE);
			int rRow = (int) Math.floor((mouseY - innerTop) / SLOT_SIZE);

			List<Map.Entry<Identifier, Integer>> list = new ArrayList<>(searchState.directSelectedItems().entrySet());
			int rows = Math.max(1, (list.size() + RIGHT_COLS - 1) / RIGHT_COLS);
			if (rCol >= 0 && rCol < RIGHT_COLS && rRow >= 0 && rRow < rows) {
				int idx = rRow * RIGHT_COLS + rCol;
				if (idx >= 0 && idx < list.size()) {
					Map.Entry<Identifier, Integer> entry = list.get(idx);
					int next = Math.max(1, entry.getValue() + delta * step);
					searchState.setTarget(entry.getKey(), next);
					if (entry.getKey().equals(expandedSelectedItem)) {
						customQtyBox.setValue(String.valueOf(next));
					}
					return true;
				}
			}
		}

		int totalRows = (filteredItems.size() + COLUMNS - 1) / COLUMNS;
		int maxScroll = Math.max(0, totalRows - this.visibleGridRows);
		this.gridScrollRow = Math.max(0, Math.min(maxScroll, this.gridScrollRow - delta));
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
			if (customQtyBox.isFocused()) {
				applyCustomQty();
				return true;
			}
			if (recipeMode && !filteredItems.isEmpty()) {
				Identifier station = selectedCategoryIndex > 0 && selectedCategoryIndex < recipeTabKeys.size()
						? recipeTabKeys.get(selectedCategoryIndex) : null;
				planState.toggleGoal(filteredItems.get(0).id(), station, index, searchState);
				return true;
			}
			if (!filteredItems.isEmpty()) {
				searchState.toggleItem(filteredItems.get(0).id());
				this.onClose();
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}