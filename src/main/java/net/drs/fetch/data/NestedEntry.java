package net.drs.fetch.data;

import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * A fetched/stored item entry with its sub-container nesting path (empty if directly in the chest).
 */
public record NestedEntry(List<SubContainerRef> path, Identifier itemId, int count) {
}
