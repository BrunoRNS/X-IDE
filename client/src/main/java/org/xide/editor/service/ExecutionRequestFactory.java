package org.xide.editor.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Builds the wire payloads for the submit module's test and submission routes.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ExecutionRequestFactory {

	private static final Map<String, String> LANGUAGE_BY_EXTENSION = Map.ofEntries(Map.entry("py", "python"),
			Map.entry("kt", "kotlin"), Map.entry("kts", "kotlin"), Map.entry("java", "java"), Map.entry("cpp", "cpp"),
			Map.entry("cc", "cpp"), Map.entry("cxx", "cpp"), Map.entry("c", "c"), Map.entry("rs", "rust"),
			Map.entry("go", "go"), Map.entry("groovy", "groovy"), Map.entry("gvy", "groovy"),
			Map.entry("js", "javascript"), Map.entry("mjs", "javascript"));

	private ExecutionRequestFactory() {
	}

	/**
	 * Creates a {@code /test} payload using the current source and console input.
	 * @param file source file path used to infer the language
	 * @param code current editor contents
	 * @param input standard input for this run
	 * @return request fields expected by the submit module
	 */
	public static Map<String, Object> test(Path file, String code, String input) {
		return Map.of("fileName", fileName(file), "code", Objects.requireNonNull(code, "code"), "input",
				input == null ? "" : input);
	}

	/**
	 * Creates a {@code /submit} payload for the selected problem. The server builds the
	 * subtasks from its stored problem definition, so the client only sends the identity
	 * of the problem and the current source.
	 * @param file source file path used to infer the language
	 * @param code current editor contents
	 * @param problemId selected problem id used by the server for the subtasks and review
	 * @return request fields expected by the submit module
	 * @throws IllegalArgumentException when the problem id is missing or the file type is
	 * unsupported
	 */
	public static Map<String, Object> submit(Path file, String code, Long problemId) {
		Objects.requireNonNull(code, "code");
		if (problemId == null || problemId <= 0) {
			throw new IllegalArgumentException("The selected problem has no valid id to submit.");
		}

		String fileName = fileName(file);
		return Map.of("fileName", fileName, "language", language(fileName), "code", code, "problemId", problemId);
	}

	/**
	 * Creates a {@code /debug} payload with the current source, input, and editor
	 * breakpoints.
	 * @param file source file path used to infer the language
	 * @param code current editor contents
	 * @param input standard input for the debug session
	 * @param breakpoints one-based breakpoint lines
	 * @return request fields expected by the debug route
	 */
	public static Map<String, Object> debug(Path file, String code, String input, List<Integer> breakpoints) {
		return Map.of("fileName", fileName(file), "code", Objects.requireNonNull(code, "code"), "input", safe(input),
				"breakpoints", breakpoints == null ? List.of() : List.copyOf(breakpoints));
	}

	/**
	 * Creates a {@code /debug/control} payload for the server-owned debug session.
	 * @param requestId server-generated debug session id
	 * @param action SIMPLE-IDE debug action
	 * @return request fields expected by the debug control route
	 */
	public static Map<String, Object> debugControl(String requestId, String action) {
		if (requestId == null || requestId.isBlank()) {
			throw new IllegalArgumentException("A debug session id is required.");
		}
		if (action == null || action.isBlank()) {
			throw new IllegalArgumentException("A debug control action is required.");
		}
		return Map.of("requestId", requestId, "action", action);
	}

	private static String fileName(Path file) {
		Path source = Objects.requireNonNull(file, "file");
		Path name = source.getFileName();
		if (name == null || name.toString().isBlank()) {
			throw new IllegalArgumentException("A source file name is required.");
		}
		return name.toString();
	}

	private static String language(String fileName) {
		int separator = Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\'));
		int dot = fileName.lastIndexOf('.');
		String extension = dot <= separator || dot == fileName.length() - 1 ? ""
				: fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
		String language = LANGUAGE_BY_EXTENSION.get(extension);
		if (language == null) {
			throw new IllegalArgumentException("Unsupported source file type for submission: " + fileName);
		}
		return language;
	}

	private static String safe(String value) {
		return value == null ? "" : value;
	}

}
