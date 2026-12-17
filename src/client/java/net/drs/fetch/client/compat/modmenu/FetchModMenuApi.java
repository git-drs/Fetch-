package net.drs.fetch.client.compat.modmenu;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.drs.fetch.client.FetchClient;
import net.drs.fetch.client.ui.FetchConfigScreen;

/**
 * Mod Menu integration exposing Fetch's configuration screen.
 */
public final class FetchModMenuApi implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> new FetchConfigScreen(FetchClient.getConfig(), FetchClient.SEARCH_STATE, parent);
	}
}
