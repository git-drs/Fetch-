package net.drs.fetch.client.ui;

import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.client.compat.jei.FetchJei;
import net.drs.fetch.client.recipe.RecipePlanState;
import net.drs.fetch.client.recipe.ClientRecipeStore;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.query.SearchState;
import net.drs.fetch.recipe.plan.CraftTree;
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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Selected tab while the panel is in recipe mode.
 *
 * <p>Every item the player picked is a group: the item itself, then the materials needed to craft it, and below
 * each material that is itself missing (and therefore crafted) the materials for that, and so on. The route that
 * suits the player's stock best comes first; every other way to make the same item follows as an "or" route
 * (sugar from honey bottles, or from sugar cane). Everything listed here, plus every other item an ingredient slot
 * accepts, is selected in the world, so nearby containers holding any of it are highlighted.</p>
 *
 * <p>Clicking an item opens JEI's recipe screen for it (Shift+click: uses), so there is no recipe UI of our own.</p>
 */
final class RecipeSelectedPanel {
	private static final int ROW_H = 20;
	private static final int PAD = 8;
	private static final int SLOT = 18;
	private static final int INDENT = 8;
	private static final int MAX_INDENT = 3;
	private static final int MAX_DEPTH = 12;
	private static final int REMOVE_W = 10;
	private static final int TOGGLE = 9;
	/** Width reserved left of every slot for the fold toggle, so all rows line up. */
	private static final int TOGGLE_COL = 11;

	private static final int TEXT = FetchInventoryWidgets.TEXT_DARK;
	private static final int RED = 0xFFAA0000;
	private static final int GREEN = 0xFF00AA00;
	private static final int LINE = 0xFF8B8B8B;
	private static final int FILL_MISSING = 0xC0E02020;
	private static final int FILL_CRAFTED = 0x90FF9F1A;

	private enum Kind { GOAL, NODE, ALT, INFO }

	private enum State { OK, MISSING, CRAFTED }

	/** {@code depth} is the visual depth (rows of an "or" route sit one level below their "or" row). */
	private record Row(Kind kind, Identifier item, int need, int depth, State state, boolean last, Identifier station,
					   List<Identifier> alsoAccepts, String text, int color, String key, boolean hasChildren, boolean collapsed) {
		static Row info(String text, int color) {
			return new Row(Kind.INFO, null, 0, 0, State.OK, false, null, List.of(), text, color, "", false, false);
		}

		Row withLast(boolean value) {
			return new Row(kind, item, need, depth, state, value, station, alsoAccepts, text, color, key, hasChildren, collapsed);
		}

		Row withCollapsed(boolean value) {
			return new Row(kind, item, need, depth, state, last, station, alsoAccepts, text, color, key, hasChildren, value);
		}
	}

	private final Font font;
	private final ContainerIndex index;
	private final SearchState searchState;
	private final FetchClientConfig config;
	private final RecipePlanState planState;
	private final int width;

	private int scroll = 0;
	/** Branch keys the player folded. A key is the path of items from the picked item down to the branch. */
	private final Set<String> collapsed = new HashSet<>();
	/** Keys of every branch that has children in the current tree (for fold / unfold all). */
	private final List<String> branchKeys = new ArrayList<>();
	private List<Row> rows = List.of();
	private Map<Identifier, Integer> inventory = Map.of();
	private int selectedCount = 0;
	private int originX;
	private int originY;
	private int panelHeight;

	RecipeSelectedPanel(Font font, ContainerIndex index, SearchState searchState, FetchClientConfig config, RecipePlanState planState, int width) {
		this.width = width;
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

	// ---------------------------------------------------------------- rows

	private static State convert(CraftTree.State state) {
		return switch (state) {
			case OK -> State.OK;
			case MISSING -> State.MISSING;
			case CRAFTED -> State.CRAFTED;
		};
	}

	private void buildRows() {
		List<Row> out = new ArrayList<>();
		CraftTree.Result<Identifier> tree = planState.tree();
		var plan = planState.plan();

		if (planState.goals().isEmpty() || tree == null || plan == null) {
			if (ClientRecipeStore.isEmpty()) {
				out.add(Row.info("No recipes received yet.", RED));
				out.add(Row.info("Fetch must also be on the", TEXT));
				out.add(Row.info("server (or single player).", TEXT));
			} else {
				out.add(Row.info("Click an item in the recipe", TEXT));
				out.add(Row.info("tabs. What it needs (and what", TEXT));
				out.add(Row.info("those need) is selected here.", TEXT));
			}
			selectedCount = 0;
			rows = out;
			return;
		}

		selectedCount = tree.selection().size();
		out.add(plan.complete()
				? Row.info("Everything is available.", GREEN)
				: Row.info("Red: missing   Orange: crafted", TEXT));

		// Visual depth: the materials of an "or" route are indented under their "or" row.
		List<Row> raw = new ArrayList<>();
		boolean[] altActive = new boolean[64];
		String[] keys = new String[64];
		Map<String, Integer> altOrdinal = new HashMap<>();
		for (CraftTree.Node<Identifier> node : tree.nodes()) {
			int d = Math.min(node.depth(), 30);
			for (int k = d + 1; k < altActive.length; k++) {
				altActive[k] = false;
			}
			int shift = 0;
			for (int k = 0; k < d; k++) {
				if (altActive[k]) {
					shift++;
				}
			}
			boolean alt = node.kind() == CraftTree.Kind.ALTERNATIVE;
			if (!alt && altActive[d]) {
				shift++;
			}
			int vd = Math.min(d + shift, keys.length - 1);

			Kind kind = switch (node.kind()) {
				case GOAL -> Kind.GOAL;
				case MATERIAL -> Kind.NODE;
				case ALTERNATIVE -> Kind.ALT;
			};
			String parent = vd > 0 && keys[vd - 1] != null ? keys[vd - 1] : "";
			String token = alt ? "alt" + altOrdinal.merge(parent, 1, Integer::sum) : String.valueOf(node.item());
			keys[vd] = parent + "/" + token;
			if (alt) {
				altActive[d] = true;
			}
			Identifier station = node.station() instanceof Identifier id ? id : null;
			raw.add(new Row(kind, node.item(), node.need(), vd, convert(node.state()), false, station,
					node.alsoAccepts(), "", 0, keys[vd], false, false));
		}

		branchKeys.clear();
		for (int i = 0; i < raw.size(); i++) {
			Row r = raw.get(i);
			boolean children = i + 1 < raw.size() && raw.get(i + 1).depth() > r.depth();
			if (children) {
				branchKeys.add(r.key());
				raw.set(i, new Row(r.kind(), r.item(), r.need(), r.depth(), r.state(), false, r.station(), r.alsoAccepts(),
						"", 0, r.key(), true, false));
			}
		}

		// Drop rows under folded branches.
		List<Row> visible = new ArrayList<>();
		int hideBelow = -1;
		for (Row r : raw) {
			if (hideBelow >= 0) {
				if (r.depth() > hideBelow) {
					continue;
				}
				hideBelow = -1;
			}
			boolean folded = r.hasChildren() && collapsed.contains(r.key());
			visible.add(r.withCollapsed(folded));
			if (folded) {
				hideBelow = r.depth();
			}
		}

		// Connector shapes: a row is "last" when no later visible row shares its depth before a shallower one.
		for (int i = 0; i < visible.size(); i++) {
			Row r = visible.get(i);
			boolean last = true;
			for (int j = i + 1; j < visible.size(); j++) {
				int d = visible.get(j).depth();
				if (d < r.depth()) {
					break;
				}
				if (d == r.depth()) {
					last = false;
					break;
				}
			}
			out.add(r.withLast(last));
		}
		rows = out;
	}

	// ---------------------------------------------------------------- rendering

	/** Draws the panel and returns tooltip lines for whatever the mouse is over (or null). */
	List<Component> render(GuiGraphicsExtractor graphics, int x, int y, int h, int mouseX, int mouseY, boolean drawFrame) {
		this.originX = x;
		this.originY = y;
		this.panelHeight = h;
		this.inventory = RecipePlanState.inventoryCounts();
		planState.tick(index, searchState);
		buildRows();

		int maxScroll = Math.max(0, rows.size() - visibleRows());
		scroll = Math.max(0, Math.min(maxScroll, scroll));

		if (drawFrame) {
			FetchInventoryWidgets.drawVanillaPanel(graphics, x, y, width, h);
		}
		graphics.text(font, "Selected (" + selectedCount + ")", x + PAD, y + 8, TEXT, false);
		if (planState.hasGoals()) {
			String clear = "Clear";
			int cw = font.width(clear);
			int cx = x + width - PAD - cw;
			boolean hover = FetchInventoryWidgets.isInside(mouseX, mouseY, cx - 2, y + 6, cw + 4, 12);
			graphics.text(font, clear, cx, y + 8, hover ? 0xFFAA2222 : TEXT, false);
			if (hover) {
				return List.of(Component.literal("Clear all selected items"));
			}
			if (!branchKeys.isEmpty()) {
				String fold = foldLabel();
				int fx = foldX();
				boolean foldHover = FetchInventoryWidgets.isInside(mouseX, mouseY, fx - 2, y + 6, font.width(fold) + 4, 12);
				graphics.text(font, fold, fx, y + 8, foldHover ? 0xFF2A5FA8 : 0xFF505050, false);
				if (foldHover) {
					return List.of(Component.literal(collapsed.isEmpty() ? "Fold every branch" : "Unfold every branch"));
				}
			}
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
			List<Component> rowTip = drawRow(graphics, row, x, ry, mouseX, mouseY);
			if (rowTip != null) {
				tooltip = rowTip;
			}
		}

		if (rows.size() > visible) {
			int trackX = x + width - 6;
			int trackH = visible * ROW_H;
			graphics.fill(trackX, top, trackX + 2, top + trackH, 0xFF8B8B8B);
			int thumbH = Math.max(8, trackH * visible / rows.size());
			int thumbY = top + (maxScroll == 0 ? 0 : (trackH - thumbH) * scroll / maxScroll);
			graphics.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, 0xFF404040);
		}
		return tooltip;
	}

	private String foldLabel() {
		return collapsed.isEmpty() ? "Fold" : "Unfold";
	}

	private int foldX() {
		return originX + width - PAD - font.width("Clear") - 10 - font.width(foldLabel());
	}

	private int rowRight() {
		return originX + width - PAD - 6;
	}

	private boolean overRemove(Row row, double mx, double my, int ry) {
		return row.kind() == Kind.GOAL
				&& FetchInventoryWidgets.isInside(mx, my, rowRight() - REMOVE_W, ry, REMOVE_W + 2, ROW_H);
	}

	private int baseX(Row row, int left) {
		return left + Math.min(row.depth(), MAX_INDENT) * INDENT;
	}

	private boolean overToggle(Row row, double mx, double my, int ry) {
		return row.hasChildren()
				&& FetchInventoryWidgets.isInside(mx, my, baseX(row, originX + PAD) - 1, ry + 4, TOGGLE + 2, TOGGLE + 2);
	}

	private void drawToggle(GuiGraphicsExtractor graphics, int x, int y, boolean folded, boolean hover) {
		graphics.fill(x, y, x + TOGGLE, y + TOGGLE, 0xFF555555);
		graphics.fill(x + 1, y + 1, x + TOGGLE - 1, y + TOGGLE - 1, hover ? 0xFFFFFFFF : 0xFFC6C6C6);
		graphics.fill(x + 2, y + 4, x + TOGGLE - 2, y + 5, 0xFF202020);
		if (folded) {
			graphics.fill(x + 4, y + 2, x + 5, y + TOGGLE - 2, 0xFF202020);
		}
	}

	/** Connector from the parent's toggle down into this row. */
	private void drawConnector(GuiGraphicsExtractor graphics, Row row, int base, int ry) {
		if (row.depth() == 0) {
			return;
		}
		int lx = base - 4;
		int mid = ry + ROW_H / 2;
		graphics.fill(lx, ry, lx + 1, row.last() ? mid + 1 : ry + ROW_H, LINE);
		graphics.fill(lx, mid, lx + (row.hasChildren() ? 4 : TOGGLE_COL - 1), mid + 1, LINE);
	}

	private List<Component> drawRow(GuiGraphicsExtractor graphics, Row row, int x, int ry, int mouseX, int mouseY) {
		int left = x + PAD;
		if (row.kind() == Kind.INFO) {
			graphics.text(font, row.text(), left, ry + 6, row.color(), false);
			return null;
		}

		int base = baseX(row, left);
		boolean toggleHover = overToggle(row, mouseX, mouseY, ry);
		if (row.kind() == Kind.ALT) {
			return drawAlternative(graphics, row, base, ry, mouseX, mouseY, toggleHover);
		}

		boolean goal = row.kind() == Kind.GOAL;
		int sx = base + TOGGLE_COL;
		boolean hovered = !toggleHover && FetchInventoryWidgets.isInside(mouseX, mouseY, sx, ry, x + width - 10 - sx, ROW_H);
		boolean removeHover = overRemove(row, mouseX, mouseY, ry);

		if (goal) {
			graphics.fill(x + 4, ry + 1, x + width - 10, ry + ROW_H - 1, 0x22000000);
		}
		drawConnector(graphics, row, base, ry);
		if (row.hasChildren()) {
			drawToggle(graphics, base, ry + 5, row.collapsed(), toggleHover);
		}

		FetchInventoryWidgets.drawVanillaSlot(graphics, sx, ry + 1, SLOT, goal, false);
		if (row.state() == State.MISSING) {
			graphics.fill(sx + 1, ry + 2, sx + SLOT - 1, ry + SLOT, FILL_MISSING);
		} else if (row.state() == State.CRAFTED) {
			graphics.fill(sx + 1, ry + 2, sx + SLOT - 1, ry + SLOT, FILL_CRAFTED);
		}
		graphics.item(stackOf(row.item()), sx + 1, ry + 2);
		if (hovered && !removeHover) {
			graphics.fill(sx + 1, ry + 2, sx + SLOT - 1, ry + SLOT, 0x60FFFFFF);
		}

		// Right side: have / need (and the remove button on goals).
		int have = stock(row.item());
		String count = Math.min(have, 99_999) + "/" + row.need();
		int right = rowRight() - (goal ? REMOVE_W : 0);
		int countColor = row.state() == State.MISSING ? RED : (have >= row.need() ? GREEN : TEXT);
		graphics.text(font, count, right - font.width(count), ry + 6, countColor, false);
		if (goal) {
			graphics.text(font, "x", rowRight() - 6, ry + 6, removeHover ? 0xFFAA2222 : 0xFF707070, false);
		}

		int nameX = sx + SLOT + 4;
		int nameW = right - font.width(count) - 4 - nameX;
		String name = stackOf(row.item()).getHoverName().getString();
		graphics.text(font, font.plainSubstrByWidth(name, Math.max(8, nameW)), nameX, ry + 6, TEXT, false);

		if (toggleHover) {
			return List.of(Component.literal(row.collapsed() ? "Expand" : "Collapse"));
		}
		if (removeHover) {
			return List.of(Component.literal("Remove " + name));
		}
		return hovered ? rowTooltip(row, have) : null;
	}

	/** "or  Furnace": the materials below are another way to make the item above. The whole row folds it. */
	private List<Component> drawAlternative(GuiGraphicsExtractor graphics, Row row, int base, int ry, int mouseX, int mouseY, boolean toggleHover) {
		boolean hover = toggleHover || FetchInventoryWidgets.isInside(mouseX, mouseY, base, ry, rowRight() - base, ROW_H);
		drawConnector(graphics, row, base, ry);
		if (row.hasChildren()) {
			drawToggle(graphics, base, ry + 5, row.collapsed(), hover);
		}
		String label = "or  " + (row.station() == null ? "" : stationLabel(row.station()));
		int textX = base + TOGGLE_COL;
		graphics.text(font, font.plainSubstrByWidth(label, rowRight() - textX), textX, ry + 6, hover ? 0xFF303030 : 0xFF6A6A6A, false);
		return hover ? List.of(
				Component.literal("Another way to craft it"),
				Component.literal(row.collapsed() ? "Click: expand" : "Click: collapse").withStyle(s -> s.withColor(0xAAAAAA))) : null;
	}

	private List<Component> rowTooltip(Row row, int have) {
		var nearby = FetchInventoryWidgets.queryNearbyAvailability(index, config, row.item());
		List<Component> lines = new ArrayList<>(FetchInventoryWidgets.buildItemTooltip(stackOf(row.item()), nearby, null, false));
		lines.add(Component.literal("Need " + row.need() + " | Have " + have)
				.withStyle(s -> s.withColor(have >= row.need() ? 0x55FF55 : 0xFF5555)));
		if (row.state() == State.CRAFTED) {
			lines.add(Component.literal("Short - crafted from the materials below").withStyle(s -> s.withColor(0xFFAA00)));
		} else if (row.state() == State.MISSING) {
			lines.add(Component.literal("Short - cannot be crafted").withStyle(s -> s.withColor(0xFF5555)));
		}
		if (!row.alsoAccepts().isEmpty()) {
			StringBuilder names = new StringBuilder();
			int shown = 0;
			for (Identifier other : row.alsoAccepts()) {
				if (shown == 4) {
					names.append(", +").append(row.alsoAccepts().size() - shown);
					break;
				}
				names.append(shown == 0 ? "" : ", ").append(stackOf(other).getHoverName().getString());
				shown++;
			}
			lines.add(Component.literal("Also accepts: " + names).withStyle(s -> s.withColor(0x55FFFF)));
		}
		if (FetchJei.isAvailable()) {
			lines.add(Component.literal("Click: recipes in JEI | Shift+click: uses").withStyle(s -> s.withColor(0xAAAAAA)));
		} else {
			lines.add(Component.literal("Install JEI to view recipes").withStyle(s -> s.withColor(0xAAAAAA)));
		}
		if (row.kind() == Kind.GOAL) {
			lines.add(Component.literal("Scroll: quantity (Shift: x64)").withStyle(s -> s.withColor(0xAAAAAA)));
		}
		return lines;
	}

	// ---------------------------------------------------------------- input

	boolean mouseClicked(double mx, double my, boolean shift) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		if (planState.hasGoals()) {
			int cw = font.width("Clear");
			int cx = originX + width - PAD - cw;
			if (FetchInventoryWidgets.isInside(mx, my, cx - 2, originY + 6, cw + 4, 12)) {
				planState.clear(index, searchState);
				scroll = 0;
				collapsed.clear();
				return true;
			}
			if (!branchKeys.isEmpty()) {
				int fx = foldX();
				if (FetchInventoryWidgets.isInside(mx, my, fx - 2, originY + 6, font.width(foldLabel()) + 4, 12)) {
					if (collapsed.isEmpty()) {
						collapsed.addAll(branchKeys);
					} else {
						collapsed.clear();
					}
					scroll = 0;
					return true;
				}
			}
		}
		int rel = (int) Math.floor((my - listTop()) / ROW_H);
		Row row = rowAt(my);
		if (row == null || row.kind() == Kind.INFO) {
			return true;
		}
		int ry = listTop() + rel * ROW_H;
		if (row.hasChildren() && (row.kind() == Kind.ALT || overToggle(row, mx, my, ry))) {
			if (!collapsed.remove(row.key())) {
				collapsed.add(row.key());
			}
			return true;
		}
		if (row.kind() == Kind.ALT) {
			return true;
		}
		if (overRemove(row, mx, my, ry)) {
			planState.setQuantity(row.item(), 0, index, searchState);
			return true;
		}
		if (shift) {
			FetchJei.showUses(row.item());
		} else {
			FetchJei.showRecipes(row.item());
		}
		return true;
	}

	boolean mouseScrolled(double mx, double my, int delta, boolean shift) {
		if (!FetchInventoryWidgets.isInside(mx, my, originX, originY, width, panelHeight)) {
			return false;
		}
		Row row = rowAt(my);
		if (row != null && row.kind() == Kind.GOAL) {
			int step = shift ? 64 : 1;
			planState.setQuantity(row.item(), Math.max(1, row.need() + delta * step), index, searchState);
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
