package net.drs.fetch.query;

/**
 * Visual style for world container markers.
 */
public enum MarkerStyle {
	EXCLAMATION("! Marker"),
	ICON("Item Icon"),
	OUTLINE("Outline");

	private final String displayName;

	MarkerStyle(String displayName) {
		this.displayName = displayName;
	}

	public String displayName() {
		return displayName;
	}

	public MarkerStyle next() {
		MarkerStyle[] values = values();
		return values[(ordinal() + 1) % values.length];
	}
}
