package org.xide.models.enums;

import java.util.Locale;

/**
 * Programming languages supported for solutions and examples.
 * {@link #fromDatabase(String)} accepts stored values and display labels (e.g.
 * {@code c++}/{@code cpp}, {@code js}).
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public enum Lang {

	PYTHON("python", "Python 3", ".py"), KOTLIN("kotlin", "Kotlin", ".kt"), JAVA("java", "Java", ".java"),
	CPP("cpp", "C++", ".cpp"), C("c", "C", ".c"), RUST("rust", "Rust", ".rs"), GO("go", "Go", ".go"),
	GROOVY("groovy", "Groovy", ".groovy"), JAVASCRIPT("javascript", "JavaScript", ".js");

	private final String name;

	private final String displayName;

	private final String fileExtension;

	private Lang(String name, String displayName, String fileExtension) {
		this.name = name;
		this.displayName = displayName;
		this.fileExtension = fileExtension;
	}

	public String displayName() {
		return displayName;
	}

	public String fileExtension() {
		return fileExtension;
	}

	/** Accepts the database values and the labels displayed in the problem form. */
	public static Lang fromDatabase(String value) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("Choose a programming language.");
		}

		String normalized = value.trim().toLowerCase(Locale.ROOT);
		return switch (normalized) {
			case "python" -> PYTHON;
			case "kotlin" -> KOTLIN;
			case "java" -> JAVA;
			case "c++", "cpp" -> CPP;
			case "c" -> C;
			case "rust" -> RUST;
			case "go", "golang" -> GO;
			case "groovy" -> GROOVY;
			case "javascript", "js" -> JAVASCRIPT;
			default -> throw new IllegalArgumentException("Unsupported language: " + value);
		};
	}

	@Override
	public String toString() {
		return name;
	}

}
