package net.drs.fetch.client.mixin;

import net.drs.fetch.client.ui.InventorySearchButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Centers InventoryScreen and CreativeModeInventoryScreen together with the Fetch panel during init().
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenInitMixin {
	@Shadow
	protected int leftPos;

	@Shadow
	@Final
	protected int imageWidth;

	@Inject(method = "init", at = @At("TAIL"))
	private void fetch$centerOnInit(CallbackInfo ci) {
		Object self = this;
		if (self instanceof InventoryScreen || self instanceof CreativeModeInventoryScreen) {
			Screen screen = (Screen) self;
			this.leftPos = InventorySearchButton.computeCenteredLeftPos(screen, this.imageWidth, this.leftPos);
		}
	}
}
