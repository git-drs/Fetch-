package net.drs.fetch.client.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("leftPos")
	int fetch$leftPos();

	@Accessor("leftPos")
	void fetch$setLeftPos(int leftPos);

	@Accessor("topPos")
	int fetch$topPos();

	@Accessor("imageWidth")
	int fetch$imageWidth();

	@Accessor("imageHeight")
	int fetch$imageHeight();

	@Invoker("updateSlotWidgets")
	void fetch$updateSlotWidgets();
}
