package net.drs.fetch.client.source;

import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.data.ContainerSourceType;
import net.drs.fetch.data.ItemKey;
import net.drs.fetch.data.NestedEntry;
import net.drs.fetch.data.NestedItemExtractor;
import net.drs.fetch.data.SlotEntry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Observes container screens opened by the client and updates the ContainerIndex.
 */
public final class ObservedContainerTracker {
	private static final long INTERACTION_TIMEOUT_MS = 5000L;

	private final ContainerIndex index;
	private final Runnable onUpdated;
	private ContainerKey pendingKey;
	private String pendingType;
	private long pendingAtMillis;

	public ObservedContainerTracker(ContainerIndex index, Runnable onUpdated) {
		this.index = Objects.requireNonNull(index, "index");
		this.onUpdated = onUpdated;
	}

	public void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
			if (level.isClientSide() && player == Minecraft.getInstance().player) {
				BlockPos pos = canonicalizePos(level, hitResult.getBlockPos());
				BlockState state = level.getBlockState(pos);
				this.pendingKey = new ContainerKey(level.dimension().identifier(), pos);
				this.pendingType = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
				this.pendingAtMillis = System.currentTimeMillis();
			}
			return InteractionResult.PASS;
		});

		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) {
				return;
			}
			if (isPlayerOnlyScreen(containerScreen)) {
				return;
			}
			ContainerKey key = consumePendingKey();
			if (key == null) {
				return;
			}
			String type = this.pendingType != null ? this.pendingType : "unknown";
			ScreenEvents.afterTick(screen).register(s -> recordContainer(key, type, containerScreen));
			ScreenEvents.remove(screen).register(s -> recordContainer(key, type, containerScreen));
		});
	}

	private ContainerKey consumePendingKey() {
		if (pendingKey == null) {
			return null;
		}
		if (System.currentTimeMillis() - pendingAtMillis > INTERACTION_TIMEOUT_MS) {
			pendingKey = null;
			return null;
		}
		ContainerKey key = pendingKey;
		pendingKey = null;
		return key;
	}

	private void recordContainer(ContainerKey key, String containerType, AbstractContainerScreen<?> screen) {
		AbstractContainerMenu menu = screen.getMenu();
		Map<ItemKey, Integer> aggregated = new LinkedHashMap<>();
		List<SlotEntry> slotEntries = new ArrayList<>();
		List<NestedEntry> nestedEntries = new ArrayList<>();

		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory) {
				continue;
			}
			ItemStack stack = slot.getItem();
			if (stack.isEmpty()) {
				continue;
			}
			Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
			int componentHash = stack.getComponentsPatch().hashCode();
			ItemKey itemKey = new ItemKey(itemId, componentHash);
			int count = stack.getCount();
			slotEntries.add(new SlotEntry(slot.index, itemKey, count));
			aggregated.merge(itemKey, count, Integer::sum);
			nestedEntries.add(new NestedEntry(List.of(), itemId, count));

			for (NestedEntry nested : NestedItemExtractor.extract(stack)) {
				nestedEntries.add(nested);
				aggregated.merge(ItemKey.of(nested.itemId()), nested.count(), Integer::sum);
			}
		}

		ContainerRecord existing = index.get(key);
		String groupId = existing != null ? existing.groupId() : null;
		String customLabel = existing != null ? existing.customLabel() : null;
		boolean ignored = existing != null && existing.ignored();

		ContainerRecord record = new ContainerRecord(
				key,
				containerType,
				aggregated,
				slotEntries,
				nestedEntries,
				System.currentTimeMillis(),
				ContainerSourceType.OBSERVED,
				groupId,
				customLabel,
				ignored
		);
		index.upsert(record);
		if (onUpdated != null) {
			onUpdated.run();
		}
	}

	private static boolean isPlayerOnlyScreen(AbstractContainerScreen<?> screen) {
		if (screen instanceof CreativeModeInventoryScreen) {
			return true;
		}
		return screen.getMenu() instanceof InventoryMenu;
	}

	public static BlockPos canonicalizePos(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type != ChestType.SINGLE) {
				BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
				if (other.compareTo(pos) < 0) {
					return other.immutable();
				}
			}
		}
		return pos.immutable();
	}

	public static Vec3 getMarkerCenter(Level level, BlockPos canonicalPos) {
		BlockState state = level.getBlockState(canonicalPos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type != ChestType.SINGLE) {
				BlockPos other = canonicalPos.relative(ChestBlock.getConnectedDirection(state));
				return new Vec3(
						(canonicalPos.getX() + other.getX()) * 0.5 + 0.5,
						canonicalPos.getY() + 0.5,
						(canonicalPos.getZ() + other.getZ()) * 0.5 + 0.5
				);
			}
		}
		return Vec3.atCenterOf(canonicalPos);
	}

	public static AABB getMarkerBounds(Level level, BlockPos canonicalPos) {
		BlockState state = level.getBlockState(canonicalPos);
		if (state.getBlock() instanceof ChestBlock && state.hasProperty(ChestBlock.TYPE)) {
			ChestType type = state.getValue(ChestBlock.TYPE);
			if (type != ChestType.SINGLE) {
				BlockPos other = canonicalPos.relative(ChestBlock.getConnectedDirection(state));
				return new AABB(
						Math.min(canonicalPos.getX(), other.getX()),
						canonicalPos.getY(),
						Math.min(canonicalPos.getZ(), other.getZ()),
						Math.max(canonicalPos.getX(), other.getX()) + 1.0,
						canonicalPos.getY() + 1.0,
						Math.max(canonicalPos.getZ(), other.getZ()) + 1.0
				);
			}
		}
		return new AABB(canonicalPos);
	}
}
