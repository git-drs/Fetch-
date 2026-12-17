package net.drs.fetch.query;

/**
 * Determines how matching containers are prioritized and faded.
 */
public enum MarkerMode {
	NEAREST("Nearest"),
	QUANTITY("Quantity"),
	REQUIREMENT_FIT("Requirement Fit");

	private final String displayName;

	MarkerMode(String displayName) {
		this.displayName = displayName;
	}

	public String displayName() {
		return displayName;
	}

	public MarkerMode next() {
		MarkerMode[] values = values();
		return values[(ordinal() + 1) % values.length];
	}
}
