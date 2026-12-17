package net.drs.fetch.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.mixin.AbstractContainerScreenAccessor;
import net.drs.fetch.client.mixin.AbstractRecipeBookScreenAccessor;
import net.drs.fetch.client.ui.FetchInventoryWidgets.Catalog;
import net.drs.fetch.client.ui.FetchInventoryWidgets.CategoryEntry;
import net.drs.fetch.client.ui.FetchInventoryWidgets.ItemEntry;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Adds a recipe-book-style toggle button (Minecraft magnifying glass) to the survival InventoryScreen
 * that opens a centered Fetch panel with an ! Selected tab, top/bottom/scrollable-side category tabs,
 * and a draggable scrollbar.
 */
public final class InventorySearchButton {
	private static final Identifier MC_SEARCH_ICON = Identifier.withDefaultNamespace("icon/search");
	private static final Identifier MC_EXCLAMATION_ICON = Identifier.withDefaultNamespace("icon/unseen_notification");
	private static final Identifier MC_TAB_TOP_SELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_top_selected_2");
	private static final Identifier MC_TAB_TOP_UNSELECTED = Identifier.withDefaultNamespace("container/creative_inventory/tab_top_unselected_2");

	private static final int COLS = 7;
	private static final int SURVIVAL_ROWS = 7;
	private static final int CREATIVE_ROWS = 6;
	private static final int SLOT_SIZE = 18;
	private static final int GRID_W = COLS * SLOT_SIZE;
	private static final int SCROLLBAR_W = 14;
	private static final int PAD = 8;
	private static final int PANEL_W = PAD * 2 + GRID_W + 4 + SCROLLBAR_W;
	private static final int SURVIVAL_PANEL_H = 166;
	private static final int CREATIVE_PANEL_H = 136;

	private static final int TOP_TAB_W = 26;
	private static final int TOP_TAB_H = 32;
	private static final int TOP_TAB_STEP = 27;
	private static final int TOP_CAT_SLOTS = 3;
	private static final int BOTTOM_CAT_SLOTS = 5;

	private static final int SIDE_TAB_W = 24;
	private static final int SIDE_TAB_H = 24;
	private static final int SIDE_TAB_STEP = 25;
	private static final int SIDE_CAT_SLOTS = 5;

	private enum PanelTab {
		SEARCH,
		SELECTED
	}

	private enum TabPlacement {
		TOP,
		BOTTOM,
		SIDE
	}

	private static boolean panelOpen = false;
	private static PanelTab activeTab = PanelTab.SEARCH;

	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;

	public InventorySearchButton(ContainerIndex index, SearchState searchState, FetchClientConfig config) {
		this.index = Objects.requireNonNull(index, "index");
		this.searchState = Objects.requireNonNull(searchState, "searchState");
		this.config = Objects.requireNonNull(config, "config");
	}

	public void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen) {
				attachInlineFetchPanel(client, (AbstractContainerScreen<?>) screen);
			}
		});
	}

	private void attachInlineFetchPanel(Minecraft client, AbstractContainerScreen<?> screen) {
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) screen;
		Font font = Screens.getFont(screen);
		Catalog catalog = FetchInventoryWidgets.buildCatalog(client);
		PanelState state = new PanelState(catalog, searchState.lastQuery());

		int initialPx = computePanelX(screen, accessor);
		int initialPy = computePanelY(screen, accessor);
		boolean isCreative = screen instanceof CreativeModeInventoryScreen;
		int panelRows = isCreative ? CREATIVE_ROWS : SURVIVAL_ROWS;
		int panelH = isCreative ? CREATIVE_PANEL_H : SURVIVAL_PANEL_H;
		int gridTopOffset = isCreative ? 20 : 25;
		int initBtnX = isCreative ? (accessor.fetch$leftPos() - 22) : (accessor.fetch$leftPos() + 128);
		int initBtnY = isCreative ? (accessor.fetch$topPos() + 4) : (accessor.fetch$topPos() + 61);

		EditBox searchBox = new EditBox(font, initialPx + PAD, initialPy + 6, PANEL_W - PAD * 2, 12, Component.literal("Search..."));
		searchBox.setHint(Component.literal("Search..."));
		searchBox.setMaxLength(128);
		searchBox.setValue(searchState.lastQuery());
		searchBox.setResponder(query -> {
			searchState.setLastQuery(query);
			state.refilter(query);
		});
		searchBox.setVisible(panelOpen && activeTab == PanelTab.SEARCH);
		Screens.getWidgets(screen).add(searchBox);

		FetchPanelWidget panelWidget = new FetchPanelWidget(
				initialPx, initialPy, PANEL_W, panelH, panelRows, gridTopOffset,
				font, state, searchState, searchBox
		);
		panelWidget.setPanelVisible(panelOpen);
		Screens.getWidgets(screen).add(panelWidget);

		TooltipEmitterWidget tooltipEmitter = new TooltipEmitterWidget(font);
		Screens.getWidgets(screen).add(tooltipEmitter);

		Button toggleBtn = new RecipeBookToggleButton(
				initBtnX,
				initBtnY,
				20,
				18,
				b -> {
					panelOpen = !panelOpen;
					if (!panelOpen) {
						searchBox.setFocused(false);
						state.draggingScrollbar = false;
					}
					screen.resize(screen.width, screen.height);
				},
				() -> panelOpen
		);
		Screens.getWidgets(screen).add(toggleBtn);

		SelectedTabButton selectedTabBtn = new SelectedTabButton(
				initialPx + 4,
				initialPy - TOP_TAB_H + 2,
				TOP_TAB_W,
				TOP_TAB_H,
				b -> {
					activeTab = (activeTab == PanelTab.SELECTED) ? PanelTab.SEARCH : PanelTab.SELECTED;
					searchBox.setVisible(activeTab == PanelTab.SEARCH);
					if (activeTab == PanelTab.SELECTED) {
						searchBox.setFocused(false);
					}
					state.draggingScrollbar = false;
				},
				() -> activeTab == PanelTab.SELECTED
		);
		selectedTabBtn.setTabVisible(panelOpen);
		Screens.getWidgets(screen).add(selectedTabBtn);

		RecipesTabButton recipesTabBtn = new RecipesTabButton(
				initialPx + 6 + TOP_TAB_STEP,
				initialPy - TOP_TAB_H + 2,
				TOP_TAB_W,
				TOP_TAB_H,
				b -> Minecraft.getInstance().setScreenAndShow(new FetchSearchScreen(index, searchState, config, true))
		);
		recipesTabBtn.setTabVisible(panelOpen);
		Screens.getWidgets(screen).add(recipesTabBtn);

		List<CategoryTabButton> catButtons = new ArrayList<>();
		for (int i = 0; i < TOP_CAT_SLOTS; i++) {
			int slot = i;
			CategoryTabButton btn = new CategoryTabButton(
					TabPlacement.TOP, TOP_TAB_W, TOP_TAB_H,
					() -> slot,
					state, searchBox,
					b -> selectCategory(state, slot, searchBox)
			);
			catButtons.add(btn);
			Screens.getWidgets(screen).add(btn);
		}
		for (int i = 0; i < BOTTOM_CAT_SLOTS; i++) {
			int catIdx = TOP_CAT_SLOTS + i;
			CategoryTabButton btn = new CategoryTabButton(
					TabPlacement.BOTTOM, TOP_TAB_W, TOP_TAB_H,
					() -> catIdx,
					state, searchBox,
					b -> selectCategory(state, catIdx, searchBox)
			);
			catButtons.add(btn);
			Screens.getWidgets(screen).add(btn);
		}
		for (int i = 0; i < SIDE_CAT_SLOTS; i++) {
			int offset = i;
			CategoryTabButton btn = new CategoryTabButton(
					TabPlacement.SIDE, SIDE_TAB_W, SIDE_TAB_H,
					() -> TOP_CAT_SLOTS + BOTTOM_CAT_SLOTS + state.sideCatScroll + offset,
					state, searchBox,
					b -> selectCategory(state, TOP_CAT_SLOTS + BOTTOM_CAT_SLOTS + state.sideCatScroll + offset, searchBox)
			);
			catButtons.add(btn);
			Screens.getWidgets(screen).add(btn);
		}

		boolean[] lastRecipeBookOpen = { isRecipeBookOpen(screen) };
		ScreenEvents.beforeExtract(screen).register((s, graphics) -> {
			boolean currentRecipeBookOpen = isRecipeBookOpen(screen);
			if (currentRecipeBookOpen != lastRecipeBookOpen[0]) {
				lastRecipeBookOpen[0] = currentRecipeBookOpen;
				if (currentRecipeBookOpen && panelOpen && screen.width < 177 + accessor.fetch$imageWidth() + PANEL_W + 6) {
					panelOpen = false;
					searchBox.setFocused(false);
					state.draggingScrollbar = false;
				}
				screen.resize(screen.width, screen.height);
			}
		});

		ScreenEvents.afterForeground(screen).register((s, graphics) -> {
			int bx = isCreative ? (accessor.fetch$leftPos() - 22) : (accessor.fetch$leftPos() + 128);
			int by = isCreative ? (accessor.fetch$topPos() + 4) : (accessor.fetch$topPos() + 61);
			toggleBtn.setPosition(bx, by);
			selectedTabBtn.setTabVisible(panelOpen);
			recipesTabBtn.setTabVisible(panelOpen);
			panelWidget.setPanelVisible(panelOpen);

			int mouseX = graphics.mouseX();
			int mouseY = graphics.mouseY();
			boolean hoverToggle = FetchInventoryWidgets.isInside(mouseX, mouseY, bx, by, 20, 18);

			if (!panelOpen) {
				for (CategoryTabButton btn : catButtons) {
					btn.setTabVisible(false);
				}
				tooltipEmitter.setPendingTooltip(hoverToggle ? List.of(Component.literal("Fetch")) : null);
				return;
			}

			int px = computePanelX(screen, accessor);
			int py = computePanelY(screen, accessor);
			panelWidget.setPosition(px, py);
			int gridX = px + PAD;
			int gridY = py + gridTopOffset;
			int gridH = panelRows * SLOT_SIZE;
			int scrollX = gridX + GRID_W + 4;

			int topTabY = py - 28;
			int bottomTabY = py + panelH - 4;
			int sideTabX = px + PANEL_W - 2;
			int sideTabStartY = py + 6;

			searchBox.setPosition(px + PAD, py + (isCreative ? 5 : 7));
			searchBox.setWidth(PANEL_W - PAD * 2);
			searchBox.setVisible(activeTab == PanelTab.SEARCH);
			selectedTabBtn.setPosition(px + 6, topTabY);
			recipesTabBtn.setPosition(px + 6 + TOP_TAB_STEP, topTabY);

			// Position category buttons across top, bottom, and right side
			int catCount = state.catalog.categories().size();
			int idxInList = 0;
			for (int i = 0; i < TOP_CAT_SLOTS; i++) {
				CategoryTabButton btn = catButtons.get(idxInList++);
				btn.setPosition(px + 6 + 2 * TOP_TAB_STEP + i * TOP_TAB_STEP, topTabY);
				btn.setTabVisible(i < catCount);
			}
			for (int i = 0; i < BOTTOM_CAT_SLOTS; i++) {
				CategoryTabButton btn = catButtons.get(idxInList++);
				btn.setPosition(px + 6 + i * TOP_TAB_STEP, bottomTabY);
				btn.setTabVisible((TOP_CAT_SLOTS + i) < catCount);
			}
			for (int i = 0; i < SIDE_CAT_SLOTS; i++) {
				CategoryTabButton btn = catButtons.get(idxInList++);
				btn.setPosition(sideTabX, sideTabStartY + i * SIDE_TAB_STEP);
				btn.setTabVisible((TOP_CAT_SLOTS + BOTTOM_CAT_SLOTS + state.sideCatScroll + i) < catCount);
			}

			// 1. Inactive tabs behind main panel
			if (!selectedTabBtn.isTabSelected()) {
				selectedTabBtn.extractContents(graphics);
			}
			recipesTabBtn.extractContents(graphics);
			for (CategoryTabButton btn : catButtons) {
				if (btn.isTabVisible() && !btn.isTabSelected()) {
					btn.extractContents(graphics);
				}
			}

			// 2. Main panel frame
			FetchInventoryWidgets.drawVanillaPanel(graphics, px, py, PANEL_W, panelH);

			// 3. Active tab in front of panel border
			if (selectedTabBtn.isTabSelected()) {
				selectedTabBtn.extractContents(graphics);
			}
			for (CategoryTabButton btn : catButtons) {
				if (btn.isTabVisible() && btn.isTabSelected()) {
					btn.extractContents(graphics);
				}
			}

			List<Component> tooltip = null;

			if (activeTab == PanelTab.SEARCH) {
				searchBox.extractRenderState(graphics);

				int startIdx = state.searchScrollRow * COLS;
				for (int i = 0; i < panelRows * COLS; i++) {
					int idx = startIdx + i;
					int col = i % COLS;
					int row = i / COLS;
					int sx = gridX + col * SLOT_SIZE;
					int sy = gridY + row * SLOT_SIZE;

					if (idx >= state.filtered.size()) {
						FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT_SIZE, false, false);
						continue;
					}
					ItemEntry entry = state.filtered.get(idx);
					boolean selected = searchState.isDirectSelected(entry.id());
					boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, sx, sy, SLOT_SIZE, SLOT_SIZE);
					FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT_SIZE, selected, hovered);
					graphics.item(entry.stack(), sx + 1, sy + 1);
					if (hovered) {
						var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, entry.id());
						tooltip = FetchInventoryWidgets.buildItemTooltip(entry.stack(), nearby, null, false);
					}
				}

				int totalRows = (state.filtered.size() + COLS - 1) / COLS;
				int maxScroll = Math.max(0, totalRows - panelRows);
				FetchInventoryWidgets.drawScrollbar(graphics, scrollX, gridY, SCROLLBAR_W, gridH, state.searchScrollRow, maxScroll);
			} else {
				List<Map.Entry<Identifier, Integer>> selectedList = new ArrayList<>(searchState.directSelectedItems().entrySet());
				graphics.text(font, "Selected (" + selectedList.size() + ")", px + PAD, py + 7, FetchInventoryWidgets.TEXT_DARK, false);

				if (!selectedList.isEmpty()) {
					String clearText = "Clear";
					int cw = font.width(clearText);
					int cx = px + PANEL_W - PAD - cw;
					int cy = py + 7;
					boolean hoverClear = FetchInventoryWidgets.isInside(mouseX, mouseY, cx - 2, cy - 2, cw + 4, 12);
					graphics.text(font, clearText, cx, cy, hoverClear ? 0xFFAA2222 : FetchInventoryWidgets.TEXT_DARK, false);
					if (hoverClear) {
						tooltip = List.of(Component.literal("Clear all selected items"));
					}
				}

				int startIdx = state.selectedScrollRow * COLS;
				for (int i = 0; i < panelRows * COLS; i++) {
					int idx = startIdx + i;
					int col = i % COLS;
					int row = i / COLS;
					int sx = gridX + col * SLOT_SIZE;
					int sy = gridY + row * SLOT_SIZE;

					if (idx >= selectedList.size()) {
						FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT_SIZE, false, false);
						continue;
					}
					Map.Entry<Identifier, Integer> entry = selectedList.get(idx);
					boolean hovered = FetchInventoryWidgets.isInside(mouseX, mouseY, sx, sy, SLOT_SIZE, SLOT_SIZE);
					FetchInventoryWidgets.drawVanillaSlot(graphics, sx, sy, SLOT_SIZE, true, hovered);

					Item item = BuiltInRegistries.ITEM.getValue(entry.getKey());
					ItemStack stack = new ItemStack(item);
					graphics.item(stack, sx + 1, sy + 1);
					FetchInventoryWidgets.drawMiniCount(graphics, font, sx, sy, SLOT_SIZE, entry.getValue());

					if (hovered) {
						var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, entry.getKey());
						tooltip = FetchInventoryWidgets.buildItemTooltip(stack, nearby, entry.getValue(), true);
					}
				}

				int totalRows = (selectedList.size() + COLS - 1) / COLS;
				int maxScroll = Math.max(0, totalRows - panelRows);
				FetchInventoryWidgets.drawScrollbar(graphics, scrollX, gridY, SCROLLBAR_W, gridH, state.selectedScrollRow, maxScroll);
			}

			List<Component> nextTooltip = null;
			if (tooltip != null) {
				nextTooltip = tooltip;
			} else if (FetchInventoryWidgets.isInside(mouseX, mouseY, selectedTabBtn.getX(), selectedTabBtn.getY(), selectedTabBtn.getWidth(), selectedTabBtn.getHeight())) {
				nextTooltip = List.of(Component.literal("Selected Items (" + searchState.directSelectedItems().size() + ")"));
			} else if (FetchInventoryWidgets.isInside(mouseX, mouseY, recipesTabBtn.getX(), recipesTabBtn.getY(), recipesTabBtn.getWidth(), recipesTabBtn.getHeight())) {
				nextTooltip = List.of(Component.literal("Recipes"), Component.literal("Crafting table, furnace, smoker... plan any craft").withStyle(st -> st.withColor(0xAAAAAA)));
			} else if (hoverToggle) {
				nextTooltip = List.of(Component.literal("Fetch"));
			} else {
				for (CategoryTabButton btn : catButtons) {
					if (btn.isTabVisible() && FetchInventoryWidgets.isInside(mouseX, mouseY, btn.getX(), btn.getY(), btn.getWidth(), btn.getHeight())) {
						Component label = btn.categoryLabel();
						if (label != null) {
							nextTooltip = List.of(label);
						}
						break;
					}
				}
			}
			tooltipEmitter.setPendingTooltip(nextTooltip);
		});

		ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
			if (panelOpen && activeTab == PanelTab.SEARCH && searchBox.isFocused() && event.key() != InputConstants.KEY_ESCAPE) {
				searchBox.keyPressed(event);
				return false;
			}
			return true;
		});
	}

	private static void selectCategory(PanelState state, int categoryIndex, EditBox searchBox) {
		if (categoryIndex < 0 || categoryIndex >= state.catalog.categories().size()) {
			return;
		}
		state.categoryIndex = categoryIndex;
		state.refilter(searchBox.getValue());
		activeTab = PanelTab.SEARCH;
		searchBox.setVisible(true);
		searchBox.setFocused(false);
		state.draggingScrollbar = false;
	}

	private static void updateScrollFromMouseY(PanelState state, SearchState searchState, double mouseY, int gridY, int panelRows) {
		int gridH = panelRows * SLOT_SIZE;
		double ratio = Math.max(0.0, Math.min(1.0, (mouseY - gridY) / (double) gridH));
		if (activeTab == PanelTab.SEARCH) {
			int totalRows = (state.filtered.size() + COLS - 1) / COLS;
			int maxScroll = Math.max(0, totalRows - panelRows);
			state.searchScrollRow = (int) Math.round(ratio * maxScroll);
		} else {
			int totalRows = (searchState.directSelectedItems().size() + COLS - 1) / COLS;
			int maxScroll = Math.max(0, totalRows - panelRows);
			state.selectedScrollRow = (int) Math.round(ratio * maxScroll);
		}
	}

	public static int computeCenteredLeftPos(Screen screen, int imageW, int defaultLeft) {
		if (!panelOpen) {
			return defaultLeft;
		}
		int extraRight = PANEL_W + 4 + SIDE_TAB_W;
		if (screen instanceof AbstractRecipeBookScreenAccessor rbAccessor) {
			RecipeBookComponent<?> recipeBook = rbAccessor.fetch$recipeBookComponent();
			if (recipeBook != null && recipeBook.isVisible()) {
				int recipeLeft = 177;
				return Math.max(recipeLeft, (screen.width - (recipeLeft + imageW + extraRight)) / 2 + recipeLeft);
			}
		}
		int minLeft = (screen instanceof CreativeModeInventoryScreen) ? 26 : 4;
		return Math.max(minLeft, (screen.width - (imageW + extraRight)) / 2);
	}

	private static boolean isRecipeBookOpen(Screen screen) {
		if (screen instanceof AbstractRecipeBookScreenAccessor rbAccessor) {
			RecipeBookComponent<?> recipeBook = rbAccessor.fetch$recipeBookComponent();
			return recipeBook != null && recipeBook.isVisible();
		}
		return false;
	}

	private static int computePanelX(AbstractContainerScreen<?> screen, AbstractContainerScreenAccessor accessor) {
		int gap = (screen instanceof CreativeModeInventoryScreen) ? 4 : 2;
		int rightCandidate = accessor.fetch$leftPos() + accessor.fetch$imageWidth() + gap;
		if (rightCandidate + PANEL_W <= screen.width - 2) {
			return rightCandidate;
		}
		return Math.max(2, screen.width - PANEL_W - SIDE_TAB_W - 2);
	}

	private static int computePanelY(AbstractContainerScreen<?> screen, AbstractContainerScreenAccessor accessor) {
		return accessor.fetch$topPos();
	}

	private static final class RecipeBookToggleButton extends Button {
		private final BooleanSupplier activeSupplier;

		RecipeBookToggleButton(int x, int y, int width, int height, OnPress onPress, BooleanSupplier activeSupplier) {
			super(x, y, width, height, Component.empty(), onPress, DEFAULT_NARRATION);
			this.activeSupplier = activeSupplier;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			FetchInventoryWidgets.drawRecipeBookStyleButton(
					graphics, this.getX(), this.getY(), this.getWidth(), this.getHeight(),
					this.activeSupplier.getAsBoolean(), this.isHovered()
			);
			graphics.blitSprite(
					GuiPipeline.TEXTURED,
					MC_SEARCH_ICON,
					this.getX() + (this.getWidth() - 12) / 2,
					this.getY() + (this.getHeight() - 12) / 2,
					12, 12
			);
		}
	}

	private static final class SelectedTabButton extends Button {
		private final BooleanSupplier activeSupplier;

		SelectedTabButton(int x, int y, int width, int height, OnPress onPress, BooleanSupplier activeSupplier) {
			super(x, y, width, height, Component.empty(), onPress, DEFAULT_NARRATION);
			this.activeSupplier = activeSupplier;
		}

		void setTabVisible(boolean v) {
			this.visible = v;
		}

		boolean isTabSelected() {
			return activeSupplier.getAsBoolean();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			if (!this.visible) {
				return;
			}
			boolean active = isTabSelected();
			int x = this.getX();
			int y = this.getY();
			int w = this.getWidth();
			int h = this.getHeight();
			Identifier sprite = active ? MC_TAB_TOP_SELECTED : MC_TAB_TOP_UNSELECTED;
			graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, w, h);

			int ix = x + (w - 10) / 2;
			int iy = y + (active ? 10 : 12);
			graphics.blitSprite(GuiPipeline.TEXTURED, MC_EXCLAMATION_ICON, ix, iy, 10, 10);
		}
	}

	private static final class RecipesTabButton extends Button {
		RecipesTabButton(int x, int y, int width, int height, OnPress onPress) {
			super(x, y, width, height, Component.empty(), onPress, DEFAULT_NARRATION);
		}

		void setTabVisible(boolean v) {
			this.visible = v;
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			if (!this.visible) {
				return;
			}
			FetchInventoryWidgets.drawCreativeTab(graphics, getX(), getY(), getWidth(), getHeight(),
					new ItemStack(Items.CRAFTING_TABLE), false, this.isHovered());
		}
	}

	private static final class CategoryTabButton extends Button {
		private final TabPlacement placement;
		private final java.util.function.IntSupplier categoryIndexSupplier;
		private final PanelState state;
		private final EditBox searchBox;

		CategoryTabButton(
				TabPlacement placement,
				int width,
				int height,
				java.util.function.IntSupplier categoryIndexSupplier,
				PanelState state,
				EditBox searchBox,
				OnPress onPress
		) {
			super(0, 0, width, height, Component.empty(), onPress, DEFAULT_NARRATION);
			this.placement = placement;
			this.categoryIndexSupplier = categoryIndexSupplier;
			this.state = state;
			this.searchBox = searchBox;
		}

		void setTabVisible(boolean v) {
			this.visible = v;
		}

		boolean isTabVisible() {
			return this.visible;
		}

		boolean isTabSelected() {
			return activeTab == PanelTab.SEARCH && categoryIndexSupplier.getAsInt() == state.categoryIndex;
		}

		Component categoryLabel() {
			int idx = categoryIndexSupplier.getAsInt();
			if (idx < 0 || idx >= state.catalog.categories().size()) {
				return null;
			}
			return state.catalog.categories().get(idx).label();
		}

		@Override
		protected void extractContents(GuiGraphicsExtractor graphics) {
			if (!this.visible) {
				return;
			}
			int idx = categoryIndexSupplier.getAsInt();
			if (idx < 0 || idx >= state.catalog.categories().size()) {
				return;
			}
			CategoryEntry cat = state.catalog.categories().get(idx);
			boolean active = isTabSelected();
			boolean hovered = this.isHovered();
			switch (placement) {
				case TOP -> FetchInventoryWidgets.drawCreativeTab(graphics, getX(), getY(), getWidth(), getHeight(), cat.icon(), active, hovered);
				case BOTTOM -> FetchInventoryWidgets.drawBottomTab(graphics, getX(), getY(), getWidth(), getHeight(), cat.icon(), active, hovered);
				case SIDE -> FetchInventoryWidgets.drawRightSideTab(graphics, getX(), getY(), getWidth(), getHeight(), cat.icon(), active, hovered);
			}
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (!this.visible || placement != TabPlacement.SIDE) {
				return false;
			}
			int delta = scrollY > 0 ? 1 : (scrollY < 0 ? -1 : 0);
			if (delta == 0) {
				return false;
			}
			int remaining = Math.max(0, state.catalog.categories().size() - (TOP_CAT_SLOTS + BOTTOM_CAT_SLOTS));
			int maxCatScroll = Math.max(0, remaining - SIDE_CAT_SLOTS);
			state.sideCatScroll = Math.max(0, Math.min(maxCatScroll, state.sideCatScroll - delta));
			return true;
		}
	}

	private static final class FetchPanelWidget extends AbstractWidget {
		private final int panelRows;
		private final int gridTopOffset;
		private final Font font;
		private final PanelState state;
		private final SearchState searchState;
		private final EditBox searchBox;

		FetchPanelWidget(
				int x,
				int y,
				int width,
				int height,
				int panelRows,
				int gridTopOffset,
				Font font,
				PanelState state,
				SearchState searchState,
				EditBox searchBox
		) {
			super(x, y, width, height, Component.empty());
			this.panelRows = panelRows;
			this.gridTopOffset = gridTopOffset;
			this.font = font;
			this.state = state;
			this.searchState = searchState;
			this.searchBox = searchBox;
		}

		void setPanelVisible(boolean v) {
			this.visible = v;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
			// Rendered by ScreenEvents.afterForeground to preserve tab z-order around the panel frame.
		}

		@Override
		public void onClick(MouseButtonEvent event, boolean doubleClick) {
			if (!this.visible) {
				return;
			}
			double mx = event.x();
			double my = event.y();
			int px = this.getX();
			int py = this.getY();
			int gridX = px + PAD;
			int gridY = py + gridTopOffset;
			int gridH = panelRows * SLOT_SIZE;
			int scrollX = gridX + GRID_W + 4;

			if (FetchInventoryWidgets.isInside(mx, my, scrollX, gridY, SCROLLBAR_W, gridH)) {
				state.draggingScrollbar = true;
				updateScrollFromMouseY(state, searchState, my, gridY, panelRows);
				searchBox.setFocused(false);
				return;
			}

			if (activeTab == PanelTab.SELECTED) {
				List<Map.Entry<Identifier, Integer>> selectedList = new ArrayList<>(searchState.directSelectedItems().entrySet());
				if (!selectedList.isEmpty()) {
					int cw = font.width("Clear");
					int cx = px + PANEL_W - PAD - cw;
					int cy = py + 7;
					if (FetchInventoryWidgets.isInside(mx, my, cx - 2, cy - 2, cw + 4, 12)) {
						searchState.clearSelection();
						state.selectedScrollRow = 0;
						return;
					}
				}
			}

			if (FetchInventoryWidgets.isInside(mx, my, gridX, gridY, GRID_W, gridH)) {
				int col = (int) Math.floor((mx - gridX) / SLOT_SIZE);
				int row = (int) Math.floor((my - gridY) / SLOT_SIZE);
				if (activeTab == PanelTab.SEARCH) {
					int idx = (state.searchScrollRow + row) * COLS + col;
					if (idx >= 0 && idx < state.filtered.size()) {
						searchState.toggleItem(state.filtered.get(idx).id());
					}
				} else {
					List<Map.Entry<Identifier, Integer>> selectedList = new ArrayList<>(searchState.directSelectedItems().entrySet());
					int idx = (state.selectedScrollRow + row) * COLS + col;
					if (idx >= 0 && idx < selectedList.size()) {
						searchState.setTarget(selectedList.get(idx).getKey(), 0);
					}
				}
			}
			searchBox.setFocused(false);
		}

		@Override
		protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
			if (this.visible && state.draggingScrollbar) {
				int gridY = this.getY() + gridTopOffset;
				updateScrollFromMouseY(state, searchState, event.y(), gridY, panelRows);
			}
		}

		@Override
		public void onRelease(MouseButtonEvent event) {
			state.draggingScrollbar = false;
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (!this.visible) {
				return false;
			}
			int delta = scrollY > 0 ? 1 : (scrollY < 0 ? -1 : 0);
			if (delta == 0) {
				return false;
			}
			if (activeTab == PanelTab.SEARCH) {
				int totalRows = (state.filtered.size() + COLS - 1) / COLS;
				int maxScroll = Math.max(0, totalRows - panelRows);
				state.searchScrollRow = Math.max(0, Math.min(maxScroll, state.searchScrollRow - delta));
				return true;
			}
			int gridX = this.getX() + PAD;
			int gridY = this.getY() + gridTopOffset;
			int gridH = panelRows * SLOT_SIZE;
			List<Map.Entry<Identifier, Integer>> selectedList = new ArrayList<>(searchState.directSelectedItems().entrySet());
			if (FetchInventoryWidgets.isInside(mouseX, mouseY, gridX, gridY, GRID_W, gridH)) {
				int col = (int) Math.floor((mouseX - gridX) / SLOT_SIZE);
				int row = (int) Math.floor((mouseY - gridY) / SLOT_SIZE);
				int idx = (state.selectedScrollRow + row) * COLS + col;
				if (idx >= 0 && idx < selectedList.size()) {
					int step = Minecraft.getInstance().hasShiftDown() ? 64 : 1;
					Map.Entry<Identifier, Integer> entry = selectedList.get(idx);
					int next = Math.max(1, entry.getValue() + delta * step);
					searchState.setTarget(entry.getKey(), next);
					return true;
				}
			}
			int totalRows = (selectedList.size() + COLS - 1) / COLS;
			int maxScroll = Math.max(0, totalRows - panelRows);
			state.selectedScrollRow = Math.max(0, Math.min(maxScroll, state.selectedScrollRow - delta));
			return true;
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
		}
	}

	private static final class TooltipEmitterWidget extends AbstractWidget {
		private final Font font;
		private List<Component> pendingTooltip;

		TooltipEmitterWidget(Font font) {
			super(0, 0, 0, 0, Component.empty());
			this.font = font;
			this.active = false;
		}

		void setPendingTooltip(List<Component> tooltip) {
			this.pendingTooltip = tooltip;
		}

		@Override
		protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
			if (pendingTooltip != null && !pendingTooltip.isEmpty()) {
				FetchInventoryWidgets.setTooltipNow(graphics, font, pendingTooltip, graphics.mouseX(), graphics.mouseY());
			}
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
		}
	}

	private static final class PanelState {
		final Catalog catalog;
		List<ItemEntry> filtered;
		int categoryIndex = 0;
		int searchScrollRow = 0;
		int selectedScrollRow = 0;
		int sideCatScroll = 0;
		boolean draggingScrollbar = false;

		PanelState(Catalog catalog, String initialQuery) {
			this.catalog = catalog;
			this.filtered = FetchInventoryWidgets.filterItems(catalog, 0, initialQuery);
		}

		void refilter(String query) {
			this.filtered = FetchInventoryWidgets.filterItems(catalog, categoryIndex, query);
			this.searchScrollRow = 0;
		}
	}
}
