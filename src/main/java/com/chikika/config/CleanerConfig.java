package com.chikika.config;

import com.chikika.Cleaner;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads and saves the server-side cleaner configuration.
 */
public final class CleanerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public static final int DEFAULT_INTERVAL_SECONDS = 300;
	public static final int DEFAULT_WARNING_SECONDS = 10;
	public static final int MIN_INTERVAL_SECONDS = 10;
	// Vanilla item entities despawn after 6000 ticks (300 seconds); cleaning later would miss them.
	public static final int MAX_INTERVAL_SECONDS = 300;

	public boolean enabled = true;
	public int intervalSeconds = DEFAULT_INTERVAL_SECONDS;
	public int warningSeconds = DEFAULT_WARNING_SECONDS;
	public boolean skipNamedItems = false;

	public static CleanerConfig load(Path path) {
		CleanerConfig config = new CleanerConfig();

		if (!Files.exists(path)) {
			config.normalize();
			config.save(path);
			return config;
		}

		try {
			JsonObject root = GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), JsonObject.class);
			if (root != null) {
				config.enabled = getBoolean(root, "enabled", config.enabled);
				config.intervalSeconds = getInt(root, "interval_seconds", config.intervalSeconds);
				config.warningSeconds = getInt(root, "warning_seconds", config.warningSeconds);
				config.skipNamedItems = getBoolean(root, "skip_named_items", config.skipNamedItems);
			}
		} catch (Exception e) {
			Cleaner.LOGGER.warn("Could not read config {}, using defaults", path, e);
		}

		config.normalize();
		return config;
	}

	public void save(Path path) {
		try {
			Path parent = path.getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}

			JsonObject root = new JsonObject();
			root.addProperty("enabled", enabled);
			root.addProperty("interval_seconds", intervalSeconds);
			root.addProperty("warning_seconds", warningSeconds);
			root.addProperty("skip_named_items", skipNamedItems);
			Files.writeString(path, GSON.toJson(root), StandardCharsets.UTF_8);
		} catch (IOException e) {
			Cleaner.LOGGER.warn("Could not write config {}", path, e);
		}
	}

	public void normalize() {
		intervalSeconds = Math.max(MIN_INTERVAL_SECONDS, Math.min(intervalSeconds, MAX_INTERVAL_SECONDS));
		warningSeconds = Math.max(0, Math.min(warningSeconds, intervalSeconds));
	}

	private static boolean getBoolean(JsonObject root, String key, boolean defaultValue) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isBoolean()) {
			return defaultValue;
		}
		return element.getAsBoolean();
	}

	private static int getInt(JsonObject root, String key, int defaultValue) {
		JsonElement element = root.get(key);
		if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
			return defaultValue;
		}
		try {
			return element.getAsInt();
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}
}
