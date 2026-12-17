package net.drs.fetch.client.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.drs.fetch.Fetch;
import net.minecraft.resources.Identifier;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persists named item selection lists to config/fetch/saved_lists.json.
 */
public final class SavedListsStorage {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type MAP_TYPE = new TypeToken<Map<String, Map<String, Integer>>>() {}.getType();

	private final Path file;
	private final Map<String, Map<String, Integer>> lists = new LinkedHashMap<>();

	public SavedListsStorage(Path gameDir) {
		this.file = gameDir.resolve("config").resolve("fetch").resolve("saved_lists.json");
		load();
	}

	public synchronized void saveList(String name, Map<Identifier, Integer> targets) {
		if (name == null || name.isBlank() || targets.isEmpty()) {
			return;
		}
		Map<String, Integer> encoded = new LinkedHashMap<>();
		for (Map.Entry<Identifier, Integer> entry : targets.entrySet()) {
			encoded.put(entry.getKey().toString(), entry.getValue());
		}
		lists.put(name.trim(), encoded);
		write();
	}

	public synchronized Map<Identifier, Integer> loadList(String name) {
		Map<String, Integer> raw = lists.get(name);
		if (raw == null) {
			return Map.of();
		}
		Map<Identifier, Integer> result = new LinkedHashMap<>();
		for (Map.Entry<String, Integer> entry : raw.entrySet()) {
			Identifier id = Identifier.tryParse(entry.getKey());
			if (id != null && entry.getValue() != null && entry.getValue() > 0) {
				result.put(id, entry.getValue());
			}
		}
		return result;
	}

	public synchronized Map<String, Map<String, Integer>> allLists() {
		return Map.copyOf(lists);
	}

	public synchronized void deleteList(String name) {
		if (lists.remove(name) != null) {
			write();
		}
	}

	private void load() {
		if (!Files.exists(file)) {
			return;
		}
		try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			Map<String, Map<String, Integer>> loaded = GSON.fromJson(reader, MAP_TYPE);
			if (loaded != null) {
				lists.clear();
				lists.putAll(loaded);
			}
		} catch (Exception e) {
			Fetch.LOGGER.warn("Failed to load saved lists", e);
		}
	}

	private void write() {
		try {
			Files.createDirectories(file.getParent());
			try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(lists, writer);
			}
		} catch (Exception e) {
			Fetch.LOGGER.warn("Failed to write saved lists", e);
		}
	}
}
