package net.drs.fetch.client.render;

import net.drs.fetch.Fetch;
import net.drs.fetch.client.FetchKeyMappings;
import net.drs.fetch.client.source.ObservedContainerTracker;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.query.SearchState;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Renders world markers, crosshair hover tree tooltip, and Peek HUD.
 */
public final class FetchHudOverlay {
	private final ContainerIndex index;
	private final SearchState searchState;
	private final MarkerRenderer markerRenderer;

	public FetchHudOverlay(ContainerIndex index, SearchState searchState, MarkerRenderer markerRenderer) {
		this.index = Objects.requireNonNull(index, "index");
		this.searchState = Objects.requireNonNull(searchState, "searchState");
		this.markerRenderer = Objects.requireNonNull(markerRenderer, "markerRenderer");
	}

	public void register() {
		HudElementRegistry.attachElementAfter(
				VanillaHudElements.CROSSHAIR,
				Fetch.id("hud"),
				this::render
		);
	}

	private void render(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || !mc.mouseHandler.isMouseGrabbed()) {
			return;
		}
		if (!searchState.hasSelection()) {
			return;
		}

		markerRenderer.renderScreenMarkers(mc, graphics);

		if (FetchKeyMappings.TOGGLE_PEEK.isDown()) {
			renderPeekHud(mc, graphics);
		}
		renderCrosshairHover(mc, graphics);
	}

	private void renderCrosshairHover(Minecraft mc, GuiGraphicsExtractor graphics) {
		if (!(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) {
			return;
		}
		BlockPos pos = ObservedContainerTracker.canonicalizePos(mc.level, bhr.getBlockPos());
		ContainerKey key = new ContainerKey(mc.level.dimension().identifier(), pos);
		ContainerRecord record = index.get(key);
		if (record == null || record.ignored()) {
			return;
		}

		Map<Identifier, Integer> matches = record.matchingCounts(searchState.selectedItemIds());
		if (matches.isEmpty()) {
			return;
		}

		List<NestedEntry> entries = record.nestedEntries().isEmpty()
				? FetchTooltipRenderer.fallbackDirectEntries(matches)
				: record.nestedEntries();

		int cx = graphics.guiWidth() / 2 + 12;
		int cy = graphics.guiHeight() / 2 + 12;
		FetchTooltipRenderer.renderTreeTooltip(mc.font, graphics, cx, cy, false, entries, searchState.selectedItemIds());
	}

	private void renderPeekHud(Minecraft mc, GuiGraphicsExtractor graphics) {
		Font font = mc.font;
		int x = 10;
		int y = 10;

		var selected = searchState.selectedItemIds();
		int maxWidth = font.width("Fetched");
		for (Identifier id : selected) {
			Item item = BuiltInRegistries.ITEM.getValue(id);
			int total = index.totalCountForItem(id);
			String line = new ItemStack(item).getHoverName().getString() + ": " + total;
			maxWidth = Math.max(maxWidth, 20 + font.width(line));
		}

		int boxWidth = maxWidth + 12;
		int boxHeight = 18 + selected.size() * 18 + 4;
		FetchTooltipRenderer.drawVanillaTooltipBox(graphics, x, y, boxWidth, boxHeight);
		graphics.text(font, "Fetched", x + 6, y + 5, 0xFFFFFFFF);

		int rowY = y + 19;
		for (Identifier id : selected) {
			Item item = BuiltInRegistries.ITEM.getValue(id);
			ItemStack stack = new ItemStack(item);
			int total = index.totalCountForItem(id);
			graphics.item(stack, x + 5, rowY);
			String line = stack.getHoverName().getString() + ": " + total;
			graphics.text(font, line, x + 24, rowY + 4, 0xFFFFFFFF);
			rowY += 18;
		}
	}
}
