package com.chestatlas.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Small hand-rolled config, persisted once per change rather than debounced — writes are rare. */
public final class ChestAtlasConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public boolean trackEnderChests = false;
	public boolean autoClearWaypointOnArrival = true;
	public boolean showOtherDimensionResults = true;
	/** Off by default: the dimension icon is normally suppressed for results in the player's current dimension. */
	public boolean alwaysShowDimensionIcon = false;
	public boolean showWaypointHud = true;

	/** Item ids (e.g. "minecraft:dirt") never indexed regardless of which container holds them. */
	public List<String> blacklistedItemIds = new ArrayList<>();
	/** Container block ids (e.g. "minecraft:barrel") whose containers are never scanned at all. */
	public List<String> blacklistedContainerTypes = new ArrayList<>();
	/** Specific container locations excluded one by one, either from a settings screen or the in-world hotkey+click. */
	public List<BlacklistedContainer> blacklistedContainers = new ArrayList<>();

	private transient Path filePath;

	public boolean isItemBlacklisted(String itemId) {
		return blacklistedItemIds.contains(itemId);
	}

	public boolean isContainerTypeBlacklisted(String containerType) {
		return blacklistedContainerTypes.contains(containerType);
	}

	public boolean isContainerBlacklisted(String dimension, int x, int y, int z) {
		for (BlacklistedContainer entry : blacklistedContainers) {
			if (entry.matches(dimension, x, y, z)) {
				return true;
			}
		}
		return false;
	}

	/** @return the new state (true if now blacklisted, false if it was removed). */
	public boolean toggleItemBlacklist(String itemId) {
		if (!blacklistedItemIds.remove(itemId)) {
			blacklistedItemIds.add(itemId);
			return true;
		}
		return false;
	}

	/** @return the new state (true if now blacklisted, false if it was removed). */
	public boolean toggleContainerTypeBlacklist(String containerType) {
		if (!blacklistedContainerTypes.remove(containerType)) {
			blacklistedContainerTypes.add(containerType);
			return true;
		}
		return false;
	}

	/** @return the new state (true if now blacklisted, false if it was removed). */
	public boolean toggleBlacklistedContainer(String dimension, int x, int y, int z, String containerType) {
		if (isContainerBlacklisted(dimension, x, y, z)) {
			blacklistedContainers.removeIf(entry -> entry.matches(dimension, x, y, z));
			return false;
		}
		blacklistedContainers.add(new BlacklistedContainer(dimension, x, y, z, containerType));
		return true;
	}

	public void removeBlacklistedContainer(String dimension, int x, int y, int z) {
		blacklistedContainers.removeIf(entry -> entry.matches(dimension, x, y, z));
	}

	public static ChestAtlasConfig load(Path configDir) {
		Path file = configDir.resolve("chestatlas").resolve("config.json");
		ChestAtlasConfig config = null;
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				config = GSON.fromJson(reader, ChestAtlasConfig.class);
			} catch (IOException | RuntimeException ignored) {
				// Corrupt config: fall back to defaults below.
			}
		}
		if (config == null) {
			config = new ChestAtlasConfig();
		}
		config.filePath = file;
		return config;
	}

	public void save() {
		if (filePath == null) {
			return;
		}
		try {
			Files.createDirectories(filePath.getParent());
			try (Writer writer = Files.newBufferedWriter(filePath, StandardCharsets.UTF_8)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException ignored) {
			// Best-effort persistence.
		}
	}
}
