package net.drs.fetch.client.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.drs.fetch.Fetch;
import net.drs.fetch.data.ContainerIndex;
import net.drs.fetch.data.ContainerKey;
import net.drs.fetch.data.ContainerRecord;
import net.drs.fetch.data.ContainerSourceType;
import net.drs.fetch.data.ItemKey;
import net.drs.fetch.data.SlotEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Compressed, versioned, per-world/per-server async storage for ContainerIndex.
 */
public final class ProfileStorage {
	private static final int FORMAT_VERSION = 1;
	private static final Gson GSON = new GsonBuilder().create();

	private final Path profilesDir;
	private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "fetch-storage-io");
		t.setDaemon(true);
		return t;
	});

	private volatile String activeProfileId;

	public ProfileStorage(Path gameDir) {
		this.profilesDir = gameDir.resolve("config").resolve("fetch").resolve("profiles");
	}

	public static String resolveCurrentProfileId(Minecraft mc) {
		IntegratedServer singleplayer = mc.getSingleplayerServer();
		if (singleplayer != null) {
			Path worldDir = singleplayer.getWorldPath(LevelResource.ROOT).normalize().getParent();
			String folderName = worldDir != null ? worldDir.getFileName().toString() : "singleplayer";
			return "sp_" + shortHash(folderName);
		}
		ServerData server = mc.getCurrentServer();
		if (server != null && server.ip != null) {
			return "mp_" + shortHash(server.ip);
		}
		return "default";
	}

	public void loadProfile(String profileId, ContainerIndex index) {
		this.activeProfileId = profileId;
		index.clear();
		Path file = profileFile(profileId);
		if (!Files.exists(file)) {
			return;
		}
		ioExecutor.execute(() -> {
			try (BufferedReader reader = new BufferedReader(
					new InputStreamReader(new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
				ProfilePayload payload = GSON.fromJson(reader, ProfilePayload.class);
				if (payload == null || payload.containers == null) {
					return;
				}
				if (!profileId.equals(this.activeProfileId)) {
					return;
				}
				for (StoredContainer sc : payload.containers) {
					ContainerRecord record = toRecord(sc);
					if (record != null) {
						index.upsert(record);
					}
				}
			} catch (Exception e) {
				Fetch.LOGGER.warn("Failed to load Fetch profile {}", profileId, e);
			}
		});
	}

	public void saveActiveProfileAsync(ContainerIndex index) {
		String profileId = this.activeProfileId;
		if (profileId == null) {
			return;
		}
		Collection<ContainerRecord> snapshot = index.allContainers();
		ioExecutor.execute(() -> writeProfile(profileId, snapshot));
	}

	public void clearActiveProfile() {
		this.activeProfileId = null;
	}

	private void writeProfile(String profileId, Collection<ContainerRecord> records) {
		try {
			Files.createDirectories(profilesDir);
			ProfilePayload payload = new ProfilePayload();
			payload.version = FORMAT_VERSION;
			payload.containers = new ArrayList<>(records.size());
			for (ContainerRecord record : records) {
				payload.containers.add(fromRecord(record));
			}

			Path target = profileFile(profileId);
			Path temp = profilesDir.resolve(profileId + ".tmp");
			try (BufferedWriter writer = new BufferedWriter(
					new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(temp)), StandardCharsets.UTF_8))) {
				GSON.toJson(payload, writer);
			}
			Files.move(temp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			Fetch.LOGGER.warn("Failed to save Fetch profile {}", profileId, e);
		}
	}

	private Path profileFile(String profileId) {
		return profilesDir.resolve(profileId + ".json.gz");
	}

	private static String shortHash(String input) {
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder(16);
			for (int i = 0; i < 8; i++) {
				sb.append(String.format("%02x", bytes[i]));
			}
			return sb.toString();
		} catch (Exception e) {
			return Integer.toHexString(input.hashCode());
		}
	}

	private static StoredContainer fromRecord(ContainerRecord r) {
		StoredContainer sc = new StoredContainer();
		sc.dimension = r.key().dimension().toString();
		sc.x = r.key().pos().getX();
		sc.y = r.key().pos().getY();
		sc.z = r.key().pos().getZ();
		sc.containerType = r.containerType();
		sc.lastSeenMillis = r.lastSeenMillis();
		sc.source = r.source().name();
		sc.groupId = r.groupId();
		sc.customLabel = r.customLabel();
		sc.ignored = r.ignored();
		sc.items = new ArrayList<>(r.aggregatedCounts().size());
		for (Map.Entry<ItemKey, Integer> entry : r.aggregatedCounts().entrySet()) {
			StoredItem si = new StoredItem();
			si.itemId = entry.getKey().itemId().toString();
			si.componentHash = entry.getKey().componentHash();
			si.count = entry.getValue();
			sc.items.add(si);
		}
		return sc;
	}

	private static ContainerRecord toRecord(StoredContainer sc) {
		if (sc.dimension == null) {
			return null;
		}
		Identifier dim = Identifier.tryParse(sc.dimension);
		if (dim == null) {
			return null;
		}
		ContainerKey key = new ContainerKey(dim, new BlockPos(sc.x, sc.y, sc.z));
		Map<ItemKey, Integer> counts = new LinkedHashMap<>();
		if (sc.items != null) {
			for (StoredItem si : sc.items) {
				Identifier itemId = si.itemId != null ? Identifier.tryParse(si.itemId) : null;
				if (itemId != null && si.count > 0) {
					counts.put(new ItemKey(itemId, si.componentHash), si.count);
				}
			}
		}
		ContainerSourceType source = ContainerSourceType.OBSERVED;
		if (sc.source != null) {
			try {
				source = ContainerSourceType.valueOf(sc.source);
			} catch (IllegalArgumentException ignored) {
			}
		}
		return new ContainerRecord(
				key,
				sc.containerType,
				counts,
				List.<SlotEntry>of(),
				sc.lastSeenMillis,
				source,
				sc.groupId,
				sc.customLabel,
				sc.ignored
		);
	}

	private static final class ProfilePayload {
		int version;
		List<StoredContainer> containers;
	}

	private static final class StoredContainer {
		String dimension;
		int x;
		int y;
		int z;
		String containerType;
		long lastSeenMillis;
		String source;
		String groupId;
		String customLabel;
		boolean ignored;
		List<StoredItem> items;
	}

	private static final class StoredItem {
		String itemId;
		int componentHash;
		int count;
	}
}
