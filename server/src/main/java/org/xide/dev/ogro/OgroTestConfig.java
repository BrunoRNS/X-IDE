package org.xide.dev.ogro;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.xide.language.LanguageTimeouts;
import org.xide.models.enums.Lang;
import org.xide.utils.EnvRead;

/**
 * Configuration for the isolated, manual Ogro exam fixture.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public record OgroTestConfig(boolean enabled, String userName, String userEmail, String userPassword,
		int durationMinutes, Set<Lang> languages, long defaultTimeoutMs, long maxTimeoutMs, Path pdfPath) {

	private static final String ENABLED = "XIDE_OGRO_TEST_ENABLED";

	public OgroTestConfig {
		languages = Set.copyOf(languages);
	}

	public static OgroTestConfig fromEnvironment() {
		return from(Map.of(ENABLED, environmentValue(ENABLED, "false"), "XIDE_OGRO_USER_NAME",
				environmentValue("XIDE_OGRO_USER_NAME", "default"), "XIDE_OGRO_USER_EMAIL",
				environmentValue("XIDE_OGRO_USER_EMAIL", "default@xide.local"), "XIDE_OGRO_USER_PASSWORD",
				environmentValue("XIDE_OGRO_USER_PASSWORD", "default"), "XIDE_OGRO_DURATION_MINUTES",
				environmentValue("XIDE_OGRO_DURATION_MINUTES", "5"), "XIDE_OGRO_LANGUAGES",
				environmentValue("XIDE_OGRO_LANGUAGES", "all"), "SUBMIT_DEFAULT_TIMEOUT_MS",
				environmentValue("SUBMIT_DEFAULT_TIMEOUT_MS", Long.toString(LanguageTimeouts.DEFAULT_BASE_TIMEOUT_MS)),
				"SUBMIT_MAX_TIMEOUT_MS",
				environmentValue("SUBMIT_MAX_TIMEOUT_MS", Long.toString(LanguageTimeouts.DEFAULT_MAX_TIMEOUT_MS)),
				"XIDE_OGRO_PDF_PATH", environmentValue("XIDE_OGRO_PDF_PATH", "/opt/xide/ogro/ogro.pdf")));
	}

	static OgroTestConfig from(Map<String, String> values) {
		return new OgroTestConfig(booleanValue(values.get(ENABLED)), value(values, "XIDE_OGRO_USER_NAME", "default"),
				value(values, "XIDE_OGRO_USER_EMAIL", "default@xide.local"),
				value(values, "XIDE_OGRO_USER_PASSWORD", "default"),
				positiveInt(values, "XIDE_OGRO_DURATION_MINUTES", 5),
				languages(value(values, "XIDE_OGRO_LANGUAGES", "all")),
				positiveLong(values, "SUBMIT_DEFAULT_TIMEOUT_MS", LanguageTimeouts.DEFAULT_BASE_TIMEOUT_MS),
				positiveLong(values, "SUBMIT_MAX_TIMEOUT_MS", LanguageTimeouts.DEFAULT_MAX_TIMEOUT_MS),
				Path.of(value(values, "XIDE_OGRO_PDF_PATH", "/opt/xide/ogro/ogro.pdf")));
	}

	private static String environmentValue(String key, String fallback) {
		String processValue = System.getenv(key);
		if (processValue != null) {
			return processValue;
		}
		String dotenvValue = EnvRead.get(key);
		return dotenvValue == null ? fallback : dotenvValue;
	}

	private static String value(Map<String, String> values, String key, String fallback) {
		String value = values.get(key);
		return value == null || value.isBlank() ? fallback : value.trim();
	}

	private static boolean booleanValue(String value) {
		if (value == null || value.isBlank() || "false".equalsIgnoreCase(value) || "0".equals(value)) {
			return false;
		}
		if ("true".equalsIgnoreCase(value) || "1".equals(value)) {
			return true;
		}
		throw new IllegalArgumentException(ENABLED + " must be true, false, 1, or 0.");
	}

	private static int positiveInt(Map<String, String> values, String key, int fallback) {
		try {
			int parsed = Integer.parseInt(value(values, key, Integer.toString(fallback)));
			if (parsed > 0) {
				return parsed;
			}
		}
		catch (NumberFormatException exception) {
			throw new IllegalArgumentException(key + " must be a positive integer.", exception);
		}
		throw new IllegalArgumentException(key + " must be a positive integer.");
	}

	private static long positiveLong(Map<String, String> values, String key, long fallback) {
		try {
			long parsed = Long.parseLong(value(values, key, Long.toString(fallback)));
			if (parsed > 0) {
				return parsed;
			}
		}
		catch (NumberFormatException exception) {
			throw new IllegalArgumentException(key + " must be a positive integer.", exception);
		}
		throw new IllegalArgumentException(key + " must be a positive integer.");
	}

	private static Set<Lang> languages(String value) {
		if ("all".equalsIgnoreCase(value) || value.isBlank()) {
			return EnumSet.allOf(Lang.class);
		}
		try {
			EnumSet<Lang> languages = EnumSet.noneOf(Lang.class);
			Arrays.stream(value.split(","))
				.map(String::trim)
				.filter(language -> !language.isEmpty())
				.map(Lang::fromDatabase)
				.forEach(languages::add);
			if (languages.isEmpty()) {
				throw new IllegalArgumentException("XIDE_OGRO_LANGUAGES must contain at least one language.");
			}
			return languages;
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Invalid XIDE_OGRO_LANGUAGES: " + value, exception);
		}
	}

}
