package net.drs.fetch.data;

/**
 * Per-slot item entry for open-and-highlight support.
 */
public record SlotEntry(int slotIndex, ItemKey item, int count) {
}
