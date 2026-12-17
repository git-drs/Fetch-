package net.drs.fetch.data;

import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Identifies a stacked item variant by registry ID and optional data-component hash.
 */
public record ItemKey(Identifier itemId, int componentHash) {
	public ItemKey {
		Objects.requireNonNull(itemId, "itemId");
	}

	public static ItemKey of(Identifier itemId) {
		return new ItemKey(itemId, 0);
	}
}
