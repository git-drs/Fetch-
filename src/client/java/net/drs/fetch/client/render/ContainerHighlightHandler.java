package net.drs.fetch.client.render;

import net.drs.fetch.client.mixin.AbstractContainerScreenAccessor;
import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.data.NestedItemExtractor;
import net.drs.fetch.query.SearchState;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Objects;

/**
 * Draws a bobbing white exclamation mark PNG over matching slots (including nested sub-containers)
 * and shows the "Fetched" tree tooltip when hovering a sub-container slot inside an opened chest.
 */
public final class ContainerHighlightHandler {
	private static final int WHITE = 0xFFFFFFFF;
	private final SearchState searchState;

	public ContainerHighlightHandler(SearchState searchState) {
		this.searchState = Objects.requireNonNull(searchState, "searchState");
	}

	public void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
				return;
			}
			ScreenEvents.afterExtract(screen).register((s, graphics) ->
					renderHighlights(client, containerScreen, graphics)
			);
		});
	}

	private void renderHighlights(
			Minecraft mc,
			AbstractContainerScreen<?> screen,
			GuiGraphicsExtractor graphics
	) {
		if (!searchState.hasSelection()) {
			return;
		}
		AbstractContainerScreenAccessor accessor = (AbstractContainerScreenAccessor) screen;
		int left = accessor.fetch$leftPos();
		int top = accessor.fetch$topPos();
		float bobOffset = (float) (Math.sin(System.currentTimeMillis() * 0.0025) * 1.8);
		int size = 14;

		int mouseX = graphics.mouseX();
		int mouseY = graphics.mouseY();
		List<NestedEntry> hoveredNested = null;

		for (Slot slot : screen.getMenu().slots) {
			if (slot.container instanceof Inventory || !slot.isActive()) {
				continue;
			}
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
			boolean directMatch = searchState.isSelected(itemId);

			List<NestedEntry> nested = NestedItemExtractor.extract(stack);
			boolean nestedMatch = false;
			for (NestedEntry entry : nested) {
				if (searchState.isSelected(entry.itemId())) {
					nestedMatch = true;
					break;
				}
			}

			if (!directMatch && !nestedMatch) {
				continue;
			}

			int slotX = left + slot.x;
			int slotY = top + slot.y;
			graphics.pose().pushMatrix();
			graphics.pose().translate(slotX + 1.0f, slotY - 4.0f + bobOffset);
			graphics.blit(GuiPipeline.TEXTURED, MarkerRenderer.EXCLAMATION_TEX, 0, 0, 0.0f, 0.0f, size, size, 16, 16, 16, 16, WHITE);
			graphics.pose().popMatrix();

			if (nestedMatch && mouseX >= slotX && mouseX < slotX + 16 && mouseY >= slotY && mouseY < slotY + 16) {
				hoveredNested = nested;
			}
		}

		if (hoveredNested != null) {
			FetchTooltipRenderer.renderTreeTooltip(mc.font, graphics, mouseX, mouseY - 12, true, hoveredNested, searchState.selectedItemIds());
		}
	}
}
