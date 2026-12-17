package net.drs.fetch.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.drs.fetch.Fetch;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Server-side configuration for Fetch enhanced mode.
 */
public final class FetchServerConfig {
	public enum Mode {
		OFF,
		OPENED_ONLY,
		RADIUS_SCAN
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public Mode mode = Mode.RADIUS_SCAN;
	public int scanRadius = 24;
	public int updateIntervalTicks = 20;
	public int maxUpdatesPerTick = 32;

	public static FetchServerConfig loadOrCreate(Path serverDir) {
		Path configFile = serverDir.resolve("config").resolve("fetch").resolve("server.json");
		if (Files.exists(configFile)) {
			try (BufferedReader reader = Files.newBufferedReader(configFile, StandardCharsets.UTF_8)) {
				FetchServerConfig loaded = GSON.fromJson(reader, FetchServerConfig.class);
				if (loaded != null) {
					return loaded;
				}
			} catch (Exception e) {
				Fetch.LOGGER.warn("Failed to read Fetch server config, using defaults", e);
			}
		}
		FetchServerConfig defaults = new FetchServerConfig();
		try {
			Files.createDirectories(configFile.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(configFile, StandardCharsets.UTF_8)) {
				GSON.toJson(defaults, writer);
			}
		} catch (Exception e) {
			Fetch.LOGGER.warn("Failed to write default Fetch server config", e);
		}
		return defaults;
	}
}
