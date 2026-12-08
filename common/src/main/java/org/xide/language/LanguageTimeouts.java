package org.xide.language;

import java.util.Locale;
import java.util.Map;

/**
 * Shared fast-execution timeout defaults for languages supported by the submit worker.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class LanguageTimeouts {

	public static final long DEFAULT_BASE_TIMEOUT_MS = 5_000;

	public static final long DEFAULT_MAX_TIMEOUT_MS = 60_000;

	private static final Map<String, Integer> FACTORS = Map.ofEntries(Map.entry("java", 2), Map.entry("jav", 2),
			Map.entry("kotlin", 4), Map.entry("kt", 4), Map.entry("kts", 4), Map.entry("groovy", 3),
			Map.entry("gvy", 3), Map.entry("gy", 3), Map.entry("gsh", 3), Map.entry("javascript", 2),
			Map.entry("js", 2), Map.entry("jsx", 2), Map.entry("mjs", 2), Map.entry("cjs", 2), Map.entry("node", 2),
			Map.entry("nodejs", 2), Map.entry("python", 2), Map.entry("python3", 2), Map.entry("py", 2),
			Map.entry("py3", 2), Map.entry("c", 1), Map.entry("cpp", 1), Map.entry("c++", 1), Map.entry("cc", 1),
			Map.entry("cxx", 1), Map.entry("cplusplus", 1), Map.entry("csharp", 2), Map.entry("c#", 2),
			Map.entry("cs", 2), Map.entry("mono", 2), Map.entry("go", 1), Map.entry("golang", 1), Map.entry("rust", 1),
			Map.entry("rs", 1));

	private LanguageTimeouts() {
	}

	/**
	 * Calculates the worker's fast-execution default, falling back to the positive base
	 * timeout for an unrecognized language.
	 * @param languageId requested language, may be {@code null}
	 * @param fileName source file name used when the language is omitted or unknown
	 * @param baseTimeoutMs worker-configured base timeout
	 * @return the language-scaled timeout in milliseconds
	 */
	public static long defaultExecutionTimeoutMs(String languageId, String fileName, long baseTimeoutMs) {
		int factor = factor(languageId);
		if (factor == 0) {
			factor = factorFromFileName(fileName);
		}
		long positiveBase = Math.max(1, baseTimeoutMs);
		return factor == 0 ? positiveBase
				: positiveBase > Long.MAX_VALUE / factor ? Long.MAX_VALUE : positiveBase * factor;
	}

	private static int factor(String languageId) {
		if (languageId == null || languageId.isBlank()) {
			return 0;
		}
		else {
			return FACTORS.getOrDefault(languageId.trim().toLowerCase(Locale.ROOT), 0);
		}
	}

	private static int factorFromFileName(String fileName) {
		if (fileName == null || fileName.isBlank()) {
			return 0;
		}
		String name = fileName.trim().toLowerCase(Locale.ROOT);
		int separator = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
		int dot = name.lastIndexOf('.');
		if (dot <= separator || dot == name.length() - 1) {
			return 0;
		}
		return factor(name.substring(dot + 1));
	}

}
