package net.drs.fetch.data;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Canonical key for a container in a specific dimension.
 * Double chests should be normalized to their primary half before constructing this key.
 */
public record ContainerKey(Identifier dimension, BlockPos pos) {
	public ContainerKey {
		Objects.requireNonNull(dimension, "dimension");
		Objects.requireNonNull(pos, "pos");
		pos = pos.immutable();
	}
}
