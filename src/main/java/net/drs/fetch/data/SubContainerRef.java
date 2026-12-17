package net.drs.fetch.data;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * Reference to a sub-container (bundle, shulker box, backpack) along a nesting path.
 */
public record SubContainerRef(Identifier itemId, String displayName) {
}
