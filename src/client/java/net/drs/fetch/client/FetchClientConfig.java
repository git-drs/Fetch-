package net.drs.fetch.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.drs.fetch.Fetch;
import net.drs.fetch.query.MarkerMode;
import net.drs.fetch.query.MarkerStyle;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persisted client configuration for Fetch.
 */
public final class FetchClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public MarkerMode markerMode = MarkerMode.NEAREST;
	public MarkerStyle markerStyle = MarkerStyle.EXCLAMATION;
	public int maxDistance = 64;
	public int maxMarkers = 64;
	public int markerSize = 20;
	public boolean seeThroughWalls = true;
	public boolean bobbingAnimation = true;
	public boolean spinAnimation = true;
	public boolean staleDimming = true;

	private transient Path file;

	public static FetchClientConfig loadOrCreate(Path gameDir) {
		Path file = gameDir.resolve("config").resolve("fetch").resolve("client.json");
		FetchClientConfig config = null;
		if (Files.exists(file)) {
			try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				config = GSON.fromJson(reader, FetchClientConfig.class);
			} catch (Exception e) {
				Fetch.LOGGER.warn("Failed to read Fetch client config, using defaults", e);
			}
		}
		if (config == null) {
			config = new FetchClientConfig();
		}
		if (config.markerMode == null) {
			config.markerMode = MarkerMode.NEAREST;
		}
		if (config.markerStyle == null) {
			config.markerStyle = MarkerStyle.EXCLAMATION;
		}
		if (config.markerSize <= 0) {
			config.markerSize = 20;
		}
		config.file = file;
		config.save();
		return config;
	}

	public void save() {
		if (file == null) {
			return;
		}
		try {
			Files.createDirectories(file.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (Exception e) {
			Fetch.LOGGER.warn("Failed to save Fetch client config", e);
		}
	}
}
