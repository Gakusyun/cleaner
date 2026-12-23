package com.chikika;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Loads translation keys from assets/cleaner/lang and builds translatable components.
 * The fallback text is resolved for the player's client language so unmodded clients
 * still display readable text, while clients with this mod can use the translation key.
 */
public final class CleanerTranslations {
	private static final Gson GSON = new GsonBuilder().create();
	private static final String DEFAULT_LANGUAGE = "zh_cn";
	private static final Map<String, Map<String, String>> LANGUAGES = loadLanguages();

	private CleanerTranslations() {
	}

	public static MutableComponent component(@Nullable ServerPlayer player, String key, Object... args) {
		String language = languageFor(player);
		String fallback = lookup(language, key);
		if (args.length == 0) {
			return Component.translatableWithFallback(key, fallback);
		}
		return Component.translatableWithFallback(key, fallback, args);
	}

	private static String languageFor(@Nullable ServerPlayer player) {
		if (player == null) {
			return DEFAULT_LANGUAGE;
		}
		String language = player.clientInformation().language();
		if (language == null) {
			return DEFAULT_LANGUAGE;
		}
		String normalized = language.toLowerCase(Locale.ROOT);
		if (normalized.startsWith("zh")) {
			return "zh_cn";
		}
		if (normalized.startsWith("en")) {
			return "en_us";
		}
		return "en_us";
	}

	private static String lookup(String language, String key) {
		String value = lookupIn(language, key);
		if (value != null) {
			return value;
		}
		value = lookupIn("en_us", key);
		if (value != null) {
			return value;
		}
		value = lookupIn(DEFAULT_LANGUAGE, key);
		return value != null ? value : key;
	}

	@Nullable
	private static String lookupIn(String language, String key) {
		Map<String, String> translations = LANGUAGES.get(language);
		return translations == null ? null : translations.get(key);
	}

	private static Map<String, Map<String, String>> loadLanguages() {
		Map<String, Map<String, String>> languages = new HashMap<>();
		languages.put("en_us", loadLanguage("en_us"));
		languages.put("zh_cn", loadLanguage("zh_cn"));
		return Collections.unmodifiableMap(languages);
	}

	private static Map<String, String> loadLanguage(String language) {
		String path = "/assets/cleaner/lang/" + language + ".json";
		try (InputStream stream = CleanerTranslations.class.getResourceAsStream(path)) {
			if (stream == null) {
				Cleaner.LOGGER.warn("Missing translation file {}", path);
				return Collections.emptyMap();
			}
			JsonObject root = GSON.fromJson(new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
			if (root == null) {
				return Collections.emptyMap();
			}
			Map<String, String> translations = new HashMap<>();
			for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
				if (entry.getValue().isJsonPrimitive()) {
					translations.put(entry.getKey(), entry.getValue().getAsString());
				}
			}
			return Collections.unmodifiableMap(translations);
		} catch (Exception e) {
			Cleaner.LOGGER.warn("Could not load translation file {}", path, e);
			return Collections.emptyMap();
		}
	}
}
