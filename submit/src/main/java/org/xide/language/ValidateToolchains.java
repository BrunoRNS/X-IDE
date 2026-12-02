package org.xide.language;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Checks that every SIMPLE-IDE 1.1.0 toolchain required by the submit worker is
 * installed.
 *
 * <p>
 * The worker image installs the exact toolchains documented by SIMPLE-IDE: GNU C and C++,
 * Mono C#, Go, Rust, Node.js, Python 3 and a JDK. Java, Kotlin and Groovy use the
 * embedded bytecode compiler and only need the JDK. Startup fails fast when a toolchain
 * is missing, instead of accepting a submission that can never run.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ValidateToolchains {

	private static final List<String> REQUIRED = List.of("java", "javac", "gcc", "g++", "mcs", "mono", "go", "rustc",
			"node", "python3");

	private ValidateToolchains() {
	}

	/**
	 * Returns the required executables that are not on {@code PATH}.
	 * @return the missing executables, in a stable order
	 */
	public static List<String> missing() {
		Set<String> missing = new LinkedHashSet<>();
		for (String executable : REQUIRED) {
			if (!onPath(executable)) {
				missing.add(executable);
			}
		}
		return new ArrayList<>(missing);
	}

	/**
	 * Fails when a required toolchain is missing.
	 * @throws IllegalStateException listing every missing executable
	 */
	public static void requireAll() {
		List<String> missing = missing();
		if (!missing.isEmpty()) {
			throw new IllegalStateException("Missing SIMPLE-IDE toolchains on PATH: " + String.join(", ", missing));
		}
	}

	private static boolean onPath(String executable) {
		String path = System.getenv("PATH");
		if (path == null || path.isBlank()) {
			return false;
		}
		for (String entry : path.split(File.pathSeparator)) {
			if (entry.isBlank()) {
				continue;
			}
			File candidate = new File(entry, executable);
			if (candidate.isFile() && candidate.canExecute()) {
				return true;
			}
		}
		return false;
	}

}
