package org.xide.config;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.language.LanguageTimeouts;
import org.xide.utils.EnvRead;

/**
 * Resolves the same language-specific execution limits used by the submit worker.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmissionTimeouts {

	private SubmissionTimeouts() {
	}

	public static long resolve(JsonNode payload) {
		return resolve(payload.path("language").asText(null), payload.path("fileName").asText(null),
				requestedTimeout(payload));
	}

	public static long resolve(String languageId, String fileName, Long requestedTimeoutMs) {
		return resolve(languageId, fileName, requestedTimeoutMs, baseTimeoutMs(), maxTimeoutMs());
	}

	public static long resolveRequestedTimeout(Long requestedTimeoutMs, long fallbackTimeoutMs) {
		long requested = requestedTimeoutMs == null || requestedTimeoutMs <= 0 ? fallbackTimeoutMs : requestedTimeoutMs;
		return Math.min(Math.max(1, requested), maxTimeoutMs());
	}

	public static long resolve(String languageId, String fileName, Long requestedTimeoutMs, long baseTimeoutMs,
			long maximumTimeoutMs) {
		if (maximumTimeoutMs < 1) {
			throw new IllegalArgumentException("SUBMIT_MAX_TIMEOUT_MS must be positive.");
		}
		long fallback = LanguageTimeouts.defaultExecutionTimeoutMs(languageId, fileName, baseTimeoutMs);
		long requested = requestedTimeoutMs == null || requestedTimeoutMs <= 0 ? fallback : requestedTimeoutMs;
		return Math.min(Math.max(1, requested), maximumTimeoutMs);
	}

	private static Long requestedTimeout(JsonNode payload) {
		JsonNode timeout = payload.get("timeoutMs");
		return timeout != null && timeout.isNumber() ? timeout.longValue() : null;
	}

	private static long baseTimeoutMs() {
		return positiveEnvironmentValue("SUBMIT_DEFAULT_TIMEOUT_MS", LanguageTimeouts.DEFAULT_BASE_TIMEOUT_MS);
	}

	private static long maxTimeoutMs() {
		return positiveEnvironmentValue("SUBMIT_MAX_TIMEOUT_MS", LanguageTimeouts.DEFAULT_MAX_TIMEOUT_MS);
	}

	private static long positiveEnvironmentValue(String key, long fallback) {
		String value = System.getenv(key);
		if (value == null || value.isBlank()) {
			value = EnvRead.get(key);
		}
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			long parsed = Long.parseLong(value.trim());
			if (parsed > 0) {
				return parsed;
			}
		}
		catch (NumberFormatException exception) {
			throw new IllegalArgumentException(key + " must be a positive integer.", exception);
		}
		throw new IllegalArgumentException(key + " must be a positive integer.");
	}

}
