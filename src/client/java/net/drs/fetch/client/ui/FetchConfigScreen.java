package net.drs.fetch.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import net.drs.fetch.client.FetchClientConfig;
import net.drs.fetch.query.SearchState;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Dedicated configuration screen styled to match Fetch's dark/white theme.
 */
public final class FetchConfigScreen extends Screen {
	private static final int BG_PANEL = 0xCC14161A;
	private static final int BORDER_SUBTLE = 0xFF3A3F4B;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int MUTED = 0xFFAAAAAA;

	private final FetchClientConfig config;
	private final SearchState searchState;
	private final Screen parent;
	private final List<TooltipEntry> tooltipEntries = new ArrayList<>();

	private int panelLeft;
	private int panelTop;
	private int panelWidth;
	private int panelHeight;

	private record TooltipEntry(int x, int y, int w, int h, Component tip) {
	}

	public FetchConfigScreen(FetchClientConfig config, SearchState searchState) {
		this(config, searchState, null);
	}

	public FetchConfigScreen(FetchClientConfig config, SearchState searchState, Screen parent) {
		super(Component.literal("Fetch Settings"));
		this.config = Objects.requireNonNull(config, "config");
		this.searchState = Objects.requireNonNull(searchState, "searchState");
		this.parent = parent;
	}

	@Override
	protected void init() {
		super.init();
		tooltipEntries.clear();

		this.panelWidth = 340;
		this.panelHeight = 232;
		this.panelLeft = (this.width - this.panelWidth) / 2;
		this.panelTop = (this.height - this.panelHeight) / 2;

		int col1 = this.panelLeft + 12;
		int col2 = this.panelLeft + 174;
		int btnW = 154;
		int y = this.panelTop + 34;

		addOption(col1, y, btnW, styleLabel(), "Visual style for world container markers.", b -> {
			config.markerStyle = config.markerStyle.next();
			searchState.setMarkerStyle(config.markerStyle);
			b.setMessage(styleLabel());
			config.save();
		});
		addOption(col2, y, btnW, modeLabel(), "How matching containers are prioritized and faded.", b -> {
			config.markerMode = config.markerMode.next();
			searchState.setMarkerMode(config.markerMode);
			b.setMessage(modeLabel());
			config.save();
		});

		y += 26;
		addOption(col1, y, btnW, distanceLabel(), "Maximum distance in blocks to display markers.", b -> {
			config.maxDistance = switch (config.maxDistance) {
				case 32 -> 64;
				case 64 -> 96;
				case 96 -> 128;
				default -> 32;
			};
			b.setMessage(distanceLabel());
			config.save();
		});
		addOption(col2, y, btnW, maxMarkersLabel(), "Maximum number of container markers shown at once.", b -> {
			config.maxMarkers = switch (config.maxMarkers) {
				case 16 -> 32;
				case 32 -> 64;
				case 64 -> 128;
				default -> 16;
			};
			b.setMessage(maxMarkersLabel());
			config.save();
		});

		y += 26;
		addOption(col1, y, btnW, sizeLabel(), "Screen size of the ! marker icon.", b -> {
			config.markerSize = switch (config.markerSize) {
				case 16 -> 20;
				case 20 -> 24;
				default -> 16;
			};
			b.setMessage(sizeLabel());
			config.save();
		});
		addOption(col2, y, btnW, seeThroughLabel(), "Render markers through solid blocks.", b -> {
			config.seeThroughWalls = !config.seeThroughWalls;
			b.setMessage(seeThroughLabel());
			config.save();
		});

		y += 26;
		addOption(col1, y, btnW, bobbingLabel(), "Smooth up-and-down bobbing animation on markers.", b -> {
			config.bobbingAnimation = !config.bobbingAnimation;
			b.setMessage(bobbingLabel());
			config.save();
		});
		addOption(col2, y, btnW, spinLabel(), "Rotate 3D item icon markers.", b -> {
			config.spinAnimation = !config.spinAnimation;
			b.setMessage(spinLabel());
			config.save();
		});

		y += 26;
		addOption(col1, y, btnW, staleLabel(), "Dim markers for containers not opened recently.", b -> {
			config.staleDimming = !config.staleDimming;
			b.setMessage(staleLabel());
			config.save();
		});
		addOption(col2, y, btnW, Component.literal("Clear Selections"), "Clear all selected items.", b -> searchState.clearSelection());

		int doneY = this.panelTop + this.panelHeight - 30;
		this.addRenderableWidget(Button.builder(Component.literal("Done"), b -> this.onClose())
				.bounds(this.panelLeft + (this.panelWidth - 100) / 2, doneY, 100, 20).build());
	}

	private void addOption(int x, int y, int w, Component label, String tooltip, Button.OnPress onPress) {
		this.addRenderableWidget(Button.builder(label, onPress).bounds(x, y, w, 20).build());
		tooltipEntries.add(new TooltipEntry(x, y, w, 20, Component.literal(tooltip)));
	}

	private Component styleLabel() {
		return Component.literal("Style: " + config.markerStyle.displayName());
	}

	private Component modeLabel() {
		return Component.literal("Mode: " + config.markerMode.displayName());
	}

	private Component distanceLabel() {
		return Component.literal("Range: " + config.maxDistance + "m");
	}

	private Component maxMarkersLabel() {
		return Component.literal("Max Markers: " + config.maxMarkers);
	}

	private Component sizeLabel() {
		return Component.literal("Icon Size: " + config.markerSize + "px");
	}

	private Component seeThroughLabel() {
		return Component.literal("Through Walls: " + (config.seeThroughWalls ? "On" : "Off"));
	}

	private Component bobbingLabel() {
		return Component.literal("Bobbing: " + (config.bobbingAnimation ? "On" : "Off"));
	}

	private Component spinLabel() {
		return Component.literal("Spin: " + (config.spinAnimation ? "On" : "Off"));
	}

	private Component staleLabel() {
		return Component.literal("Stale Dimming: " + (config.staleDimming ? "On" : "Off"));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		this.extractTransparentBackground(graphics);

		graphics.fill(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight, BG_PANEL);
		graphics.outline(panelLeft, panelTop, panelWidth, panelHeight, BORDER_SUBTLE);
		graphics.centeredText(this.font, this.title, this.panelLeft + this.panelWidth / 2, this.panelTop + 12, WHITE);
		graphics.horizontalLine(panelLeft + 10, panelLeft + panelWidth - 10, panelTop + 26, BORDER_SUBTLE);

		super.extractRenderState(graphics);

		int mx = graphics.mouseX();
		int my = graphics.mouseY();
		for (TooltipEntry entry : tooltipEntries) {
			if (mx >= entry.x() && mx < entry.x() + entry.w() && my >= entry.y() && my < entry.y() + entry.h()) {
				graphics.setTooltipForNextFrame(this.font, entry.tip(), mx, my);
				break;
			}
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null && this.parent != null) {
			this.minecraft.setScreenAndShow(this.parent);
			return;
		}
		super.onClose();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
