package net.drs.fetch.query;

import net.minecraft.resources.Identifier;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Holds the active item selection, target quantities, and marker display preferences.
 */
public final class SearchState {
	private static final int[] PALETTE = {
			0xFF55FF55, // green
			0xFF55FFFF, // aqua
			0xFFFFAA00, // gold
			0xFFFF55FF, // magenta
			0xFF5599FF, // blue
			0xFFFF5555, // red
			0xFFFFFF55, // yellow
			0xFFAA55FF  // purple
	};

	private final Map<Identifier, Integer> selectedItems = new LinkedHashMap<>();
	private boolean markersEnabled = true;
	private MarkerMode markerMode = MarkerMode.NEAREST;
	private MarkerStyle markerStyle = MarkerStyle.EXCLAMATION;
	private String lastQuery = "";

	public synchronized void toggleItem(Identifier itemId) {
		if (selectedItems.containsKey(itemId)) {
			selectedItems.remove(itemId);
		} else {
			selectedItems.put(itemId, 1);
		}
	}

	public synchronized void setTarget(Identifier itemId, int targetCount) {
		if (targetCount <= 0) {
			selectedItems.remove(itemId);
		} else {
			selectedItems.put(itemId, targetCount);
		}
	}

	public synchronized Map<Identifier, Integer> directSelectedItems() {
		return Collections.unmodifiableMap(new LinkedHashMap<>(selectedItems));
	}

	public synchronized boolean isDirectSelected(Identifier itemId) {
		return selectedItems.containsKey(itemId);
	}

	public synchronized boolean isSelected(Identifier itemId) {
		return selectedItems.containsKey(itemId);
	}

	public synchronized Set<Identifier> selectedItemIds() {
		return Set.copyOf(selectedItems.keySet());
	}

	public synchronized Map<Identifier, Integer> selectedTargets() {
		return Collections.unmodifiableMap(new LinkedHashMap<>(selectedItems));
	}

	public synchronized void clearSelection() {
		selectedItems.clear();
	}

	public synchronized boolean hasSelection() {
		return !selectedItems.isEmpty();
	}

	public synchronized int colorFor(Identifier itemId) {
		int index = 0;
		for (Identifier key : selectedItems.keySet()) {
			if (key.equals(itemId)) {
				return PALETTE[index % PALETTE.length];
			}
			index++;
		}
		return PALETTE[0];
	}

	public synchronized boolean markersEnabled() {
		return markersEnabled;
	}

	public synchronized void setMarkersEnabled(boolean markersEnabled) {
		this.markersEnabled = markersEnabled;
	}

	public synchronized void toggleMarkers() {
		this.markersEnabled = !this.markersEnabled;
	}

	public synchronized MarkerMode markerMode() {
		return markerMode;
	}

	public synchronized void cycleMarkerMode() {
		this.markerMode = this.markerMode.next();
	}

	public synchronized void setMarkerMode(MarkerMode markerMode) {
		this.markerMode = markerMode == null ? MarkerMode.NEAREST : markerMode;
	}

	public synchronized MarkerStyle markerStyle() {
		return markerStyle;
	}

	public synchronized void cycleMarkerStyle() {
		this.markerStyle = this.markerStyle.next();
	}

	public synchronized void setMarkerStyle(MarkerStyle markerStyle) {
		this.markerStyle = markerStyle == null ? MarkerStyle.EXCLAMATION : markerStyle;
	}

	public synchronized String lastQuery() {
		return lastQuery;
	}

	public synchronized void setLastQuery(String lastQuery) {
		this.lastQuery = lastQuery == null ? "" : lastQuery;
	}
}
