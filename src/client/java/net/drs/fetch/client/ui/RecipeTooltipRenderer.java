package net.drs.fetch.client.ui;

import net.drs.fetch.client.render.FetchTooltipRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * The hover tooltip of a picked item in the Selected tab, drawn with vanilla tooltip styling:
 *
 * <pre>
 * Item name                     1/3
 * [station icon]  [recipe pattern]
 * </pre>
 *
 * The pattern is the recipe laid out like JEI shows it (shaped grids keep their shape). Each ingredient sits in a
 * slot whose background shows whether the player has enough of it, with the amount per slot in its corner.
 */
final class RecipeTooltipRenderer {
	static final int CELL = 18;
	private static final int PAD = 6;
	private static final int ICON = 16;
	private static final int TITLE_H = 12;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;

	private RecipeTooltipRenderer() {
	}

	/**
	 * One ingredient position of the pattern.
	 *
	 * @param item   the item drawn now (a slot that accepts several items cycles through them), null for an empty cell
	 * @param tint   ARGB slot background (availability), 0 for none
	 * @param amount amount per slot shown in the corner, 0 or 1 for none
	 */
	record Cell(int col, int row, Identifier item, int tint, int amount) {
	}

	/**
	 * @param station     item icon of the recipe type (crafting table, furnace, ...), or null
	 * @param stationText text used instead of the icon when the recipe type has no item, or null
	 * @param page        "2/3" when the item has several recipes (they cycle), or null
	 * @param note        shown instead of a pattern when there is no recipe, or null
	 * @param hint        small gray line under the pattern (for example how to change the recipe), or null
	 */
	record Tip(String title, String page, Identifier station, String stationText, int cols, int rows, List<Cell> cells,
			   String note, int noteColor, String hint) {
	}

	private static ItemStack stackOf(Identifier id) {
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return new ItemStack(item == Items.AIR ? Items.BARRIER : item);
	}

	static void render(Font font, GuiGraphicsExtractor graphics, int mouseX, int mouseY, Tip tip) {
		if (tip == null) {
			return;
		}
		boolean hasPattern = tip.note() == null && !tip.cells().isEmpty();
		int titleW = font.width(tip.title()) + (tip.page() != null ? 10 + font.width(tip.page()) : 0);
		int stationW = tip.station() != null ? ICON : (tip.stationText() != null ? font.width(tip.stationText()) : 0);
		int patternW = hasPattern ? tip.cols() * CELL : font.width(tip.note() == null ? "" : tip.note());
		int patternH = hasPattern ? tip.rows() * CELL : 10;
		int bodyW = hasPattern ? (stationW > 0 ? stationW + 8 : 0) + patternW : patternW;

		int hintW = tip.hint() != null ? font.width(tip.hint()) : 0;
		int hintH = tip.hint() != null ? 12 : 0;
		int boxW = Math.max(Math.max(titleW, bodyW), hintW) + PAD * 2;
		int boxH = PAD + TITLE_H + 2 + patternH + hintH + PAD;

		int guiW = graphics.guiWidth();
		int guiH = graphics.guiHeight();
		int x = mouseX + 12;
		int y = mouseY - 12;
		if (x + boxW > guiW - 4) {
			x = mouseX - boxW - 12;
		}
		x = Math.max(4, Math.min(x, guiW - boxW - 4));
		y = Math.max(4, Math.min(y, guiH - boxH - 4));

		FetchTooltipRenderer.drawVanillaTooltipBox(graphics, x, y, boxW, boxH);

		graphics.text(font, tip.title(), x + PAD, y + PAD + 1, WHITE, true);
		if (tip.page() != null) {
			graphics.text(font, tip.page(), x + boxW - PAD - font.width(tip.page()), y + PAD + 1, GRAY, true);
		}

		int bodyY = y + PAD + TITLE_H + 2;
		if (tip.hint() != null) {
			graphics.text(font, tip.hint(), x + PAD, bodyY + patternH + 4, GRAY, true);
		}
		if (!hasPattern) {
			if (tip.note() != null) {
				graphics.text(font, tip.note(), x + PAD, bodyY, tip.noteColor(), true);
			}
			return;
		}

		int px = x + PAD;
		if (tip.station() != null) {
			graphics.item(stackOf(tip.station()), px, bodyY + (patternH - ICON) / 2);
			px += ICON + 8;
		} else if (tip.stationText() != null) {
			graphics.text(font, tip.stationText(), px, bodyY + (patternH - 8) / 2, GRAY, true);
			px += stationW + 8;
		}

		for (int c = 0; c < tip.cols(); c++) {
			for (int r = 0; r < tip.rows(); r++) {
				FetchInventoryWidgets.drawVanillaSlot(graphics, px + c * CELL, bodyY + r * CELL, CELL, false, false);
			}
		}
		for (Cell cell : tip.cells()) {
			int sx = px + cell.col() * CELL;
			int sy = bodyY + cell.row() * CELL;
			if (cell.tint() != 0) {
				graphics.fill(sx + 1, sy + 1, sx + CELL - 1, sy + CELL - 1, cell.tint());
			}
			if (cell.item() != null) {
				graphics.item(stackOf(cell.item()), sx + 1, sy + 1);
				if (cell.amount() > 1) {
					FetchInventoryWidgets.drawMiniCount(graphics, font, sx, sy, CELL, cell.amount());
				}
			}
		}
	}
}
