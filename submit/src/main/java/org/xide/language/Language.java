package org.xide.language;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Languages supported by SIMPLE-IDE 1.1.0 and the source extension each one uses.
 *
 * <p>
 * The submit worker resolves a requested language name (or a file extension) to one of
 * these values, writes the source file with the matching extension, and lets
 * {@link io.simpleide.api.Languages} build the toolchain command. The toolchain names are
 * the executables the SIMPLE-IDE documentation requires on {@code PATH}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public enum Language {

	JAVA("java", ".java", "Java", "java", 2, 120_000), KOTLIN("kotlin", ".kt", "Kotlin", "java", 4, 60_000),
	GROOVY("groovy", ".groovy", "Groovy", "java", 3, 60_000),
	JAVASCRIPT("javascript", ".js", "JavaScript", "node", 2, 60_000),
	PYTHON("python3", ".py", "Python 3", "python3", 2, 60_000), C("c", ".c", "C", "gcc", 1, 60_000),
	CPP("cpp", ".cpp", "C++", "g++", 1, 60_000), CSHARP("csharp", ".cs", "C#", "mcs", 2, 60_000),
	GO("go", ".go", "Go", "go", 1, 60_000), RUST("rust", ".rs", "Rust", "rustc", 1, 60_000);

	private final String id;

	private final String extension;

	private final String displayName;

	private final String toolchain;

	private final int executionTimeoutFactor;

	private final long debugTimeoutMs;

	Language(String id, String extension, String displayName, String toolchain, int executionTimeoutFactor,
			long debugTimeoutMs) {
		this.id = id;
		this.extension = extension;
		this.displayName = displayName;
		this.toolchain = toolchain;
		this.executionTimeoutFactor = executionTimeoutFactor;
		this.debugTimeoutMs = debugTimeoutMs;
	}

	/**
	 * Stable identifier used in WebSocket payloads.
	 * @return the language id
	 */
	public String id() {
		return id;
	}

	/**
	 * Source file extension, including the leading dot.
	 * @return the extension
	 */
	public String extension() {
		return extension;
	}

	/**
	 * Human-readable language name.
	 * @return the display name
	 */
	public String displayName() {
		return displayName;
	}

	/**
	 * Executable that must be on {@code PATH} for this language.
	 * @return the toolchain executable name
	 */
	public String toolchain() {
		return toolchain;
	}

	/**
	 * Default execution timeout for {@code /test} and {@code /submit}, scaled from the
	 * worker's configured base to account for the measured runtime overhead of this
	 * language.
	 * @param baseTimeoutMs configured base timeout in milliseconds
	 * @return the language-specific default timeout
	 */
	public long defaultExecutionTimeoutMs(long baseTimeoutMs) {
		long positiveBase = Math.max(1, baseTimeoutMs);
		return positiveBase > Long.MAX_VALUE / executionTimeoutFactor ? Long.MAX_VALUE
				: positiveBase * executionTimeoutFactor;
	}

	/**
	 * Default session timeout for {@code /debug}. Java receives more time because the JDT
	 * language server has a substantially slower startup than the standalone adapters.
	 * @return the language-specific debug timeout in milliseconds
	 */
	public long defaultDebugTimeoutMs() {
		return debugTimeoutMs;
	}

	/**
	 * Whether SIMPLE-IDE 1.1.0 can debug this language.
	 * @return {@code true} for JavaScript, Python, Go and Java
	 */
	public boolean debuggable() {
		return this == JAVASCRIPT || this == PYTHON || this == GO || this == JAVA;
	}

	/**
	 * Default file name for a submission of this language.
	 * @return the file name
	 */
	public String defaultFileName() {
		return this == JAVA ? "Main.java" : "main" + extension;
	}

	/**
	 * Resolves a language from an id, display name or alias.
	 * @param value the requested language, case-insensitive
	 * @return the matching language, or empty when unknown
	 */
	public static Optional<Language> fromId(String value) {
		if (value == null || value.isBlank()) {
			return Optional.empty();
		}
		String normalized = value.trim().toLowerCase(Locale.ROOT);
		return switch (normalized) {
			case "java", "jav" -> Optional.of(JAVA);
			case "kotlin", "kt", "kts" -> Optional.of(KOTLIN);
			case "groovy", "gvy", "gy", "gsh" -> Optional.of(GROOVY);
			case "javascript", "js", "jsx", "mjs", "cjs", "node", "nodejs" -> Optional.of(JAVASCRIPT);
			case "python", "python3", "py", "py3" -> Optional.of(PYTHON);
			case "c" -> Optional.of(C);
			case "cpp", "c++", "cc", "cxx", "cplusplus" -> Optional.of(CPP);
			case "csharp", "c#", "cs", "mono" -> Optional.of(CSHARP);
			case "go", "golang" -> Optional.of(GO);
			case "rust", "rs" -> Optional.of(RUST);
			default -> Optional.empty();
		};
	}

	/**
	 * Resolves a language from a source file extension.
	 * @param extension the extension, with or without the leading dot
	 * @return the matching language, or empty when unknown
	 */
	public static Optional<Language> fromExtension(String extension) {
		if (extension == null || extension.isBlank()) {
			return Optional.empty();
		}
		String normalized = extension.trim().toLowerCase(Locale.ROOT);
		if (!normalized.startsWith(".")) {
			normalized = "." + normalized;
		}
		if (normalized.equals(".kts")) {
			return Optional.of(KOTLIN);
		}
		for (Language language : values()) {
			if (language.extension.equals(normalized)) {
				return Optional.of(language);
			}
		}
		return Optional.empty();
	}

	/**
	 * Resolves a language from an optional id and a file name, preferring the explicit
	 * id.
	 * @param id requested language id, may be {@code null}
	 * @param fileName requested file name, may be {@code null}
	 * @return the resolved language
	 * @throws IllegalArgumentException when neither value identifies a supported language
	 */
	public static Language resolve(String id, String fileName) {
		Optional<Language> explicit = fromId(id);
		if (explicit.isPresent()) {
			return explicit.get();
		}
		if (fileName != null && !fileName.isBlank()) {
			Optional<Language> byExtension = fromExtension(extensionOf(fileName));
			if (byExtension.isPresent()) {
				return byExtension.get();
			}
		}
		throw new IllegalArgumentException("Unsupported language: " + (id == null ? fileName : id));
	}

	private static String extensionOf(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot < 0 ? "" : fileName.substring(dot);
	}

	/**
	 * Sanitizes a client supplied file name so it can only create a file inside the
	 * execution workspace.
	 * @param fileName requested file name, may be {@code null}
	 * @return a safe file name ending with this language extension
	 */
	public String safeFileName(String fileName) {
		if (this == JAVA) {
			return defaultFileName();
		}
		if (fileName == null || fileName.isBlank()) {
			return defaultFileName();
		}
		String name;
		try {
			name = Path.of(fileName).getFileName().toString();
		}
		catch (RuntimeException error) {
			return defaultFileName();
		}
		if (name.isBlank() || name.equals(".") || name.equals("..")) {
			return defaultFileName();
		}
		if (this == KOTLIN && name.toLowerCase(Locale.ROOT).endsWith(".kts")) {
			return name;
		}
		if (!name.toLowerCase(Locale.ROOT).endsWith(extension)) {
			return defaultFileName();
		}
		return name;
	}

}
