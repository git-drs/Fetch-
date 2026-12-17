package net.drs.fetch.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.drs.fetch.Fetch;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Client keybindings for Fetch.
 */
public final class FetchKeyMappings {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Fetch.id("fetch"));

	public static final KeyMapping OPEN_SEARCH = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.fetch.open_search", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, CATEGORY)
	);

	public static final KeyMapping CYCLE_MARKER_MODE = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.fetch.cycle_mode", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, CATEGORY)
	);

	public static final KeyMapping TOGGLE_PEEK = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.fetch.peek", InputConstants.Type.KEYBOARD, InputConstants.KEY_B, CATEGORY)
	);

	public static final KeyMapping OPEN_CONFIG = KeyMappingHelper.registerKeyMapping(
			new KeyMapping("key.fetch.open_config", InputConstants.Type.KEYBOARD, InputConstants.KEY_O, CATEGORY)
	);

	private FetchKeyMappings() {
	}

	public static void init() {
		// Triggers static field registration.
	}
}
