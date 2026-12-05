package org.xide.editor.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import org.xide.editor.dto.AllowedLanguageDTO;

/**
 * Validates workspace names and ensures source files use a competition-approved
 * extension.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkspaceFileSupport {

	private WorkspaceFileSupport() {
	}

	public static String sourceFileName(String requestedName, AllowedLanguageDTO language) {
		if (language == null || !isValidExtension(language.fileExtension())) {
			throw new IllegalArgumentException("The selected language has no valid source extension.");
		}
		String name = validateSingleName(requestedName, "file");
		String extension = language.fileExtension().toLowerCase(Locale.ROOT);
		String lowerName = name.toLowerCase(Locale.ROOT);
		if (lowerName.endsWith(extension)) {
			if (name.length() == extension.length()) {
				throw new IllegalArgumentException("A source file name must include a base name.");
			}
			return name;
		}
		if (name.lastIndexOf('.') >= 0) {
			throw new IllegalArgumentException("Use the " + extension + " extension for this language.");
		}
		return name + extension;
	}

	public static boolean isAllowedSourceFile(String fileName, List<AllowedLanguageDTO> allowedLanguages) {
		if (!isSingleName(fileName) || allowedLanguages == null) {
			return false;
		}
		String lowerName = fileName.toLowerCase(Locale.ROOT);
		return allowedLanguages.stream()
			.filter(language -> language != null && isValidExtension(language.fileExtension()))
			.anyMatch(language -> lowerName.endsWith(language.fileExtension().toLowerCase(Locale.ROOT))
					&& lowerName.length() > language.fileExtension().length());
	}

	public static String folderName(String requestedName) {
		return validateSingleName(requestedName, "folder");
	}

	private static String validateSingleName(String requestedName, String kind) {
		if (!isSingleName(requestedName)) {
			throw new IllegalArgumentException("Enter a valid " + kind + " name without a path.");
		}
		return requestedName.trim();
	}

	private static boolean isSingleName(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		String trimmed = name.trim();
		if (trimmed.equals(".") || trimmed.equals("..") || trimmed.contains("/") || trimmed.contains("\\")) {
			return false;
		}
		try {
			return Path.of(trimmed).getNameCount() == 1 && !Path.of(trimmed).isAbsolute();
		}
		catch (RuntimeException error) {
			return false;
		}
	}

	private static boolean isValidExtension(String extension) {
		return extension != null && extension.matches("\\.[A-Za-z0-9]+");
	}

}
