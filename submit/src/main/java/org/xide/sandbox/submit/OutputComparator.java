package org.xide.sandbox.submit;

import java.util.Locale;

/**
 * Normalizes program output before comparing it with the expected output of a subtask.
 *
 * <p>
 * Line endings are normalized to {@code \n}, trailing spaces are removed from every line
 * and trailing empty lines are dropped. The comparison is otherwise exact, so a
 * difference inside a line still fails the subtask.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class OutputComparator {

	private OutputComparator() {
	}

	/**
	 * Normalizes output for comparison.
	 * @param value raw output, may be {@code null}
	 * @return the normalized output
	 */
	public static String normalize(String value) {
		if (value == null) {
			return "";
		}
		String[] lines = value.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
		int last = lines.length;
		while (last > 0 && lines[last - 1].isBlank()) {
			last--;
		}
		StringBuilder normalized = new StringBuilder();
		for (int index = 0; index < last; index++) {
			if (index > 0) {
				normalized.append('\n');
			}
			normalized.append(stripTrailingWhitespace(lines[index]));
		}
		return normalized.toString();
	}

	/**
	 * Compares actual output with the expected output using the normalized form.
	 * @param expected expected output
	 * @param actual actual output
	 * @return {@code true} when both normalize to the same text
	 */
	public static boolean matches(String expected, String actual) {
		return normalize(expected).equals(normalize(actual));
	}

	private static String stripTrailingWhitespace(String line) {
		int end = line.length();
		while (end > 0 && Character.isWhitespace(line.charAt(end - 1))) {
			end--;
		}
		return line.substring(0, end);
	}

	/**
	 * Formats a short diagnostic for logs without leaking the full program output.
	 * @param expected expected output
	 * @param actual actual output
	 * @return a one-line diagnostic
	 */
	public static String describeMismatch(String expected, String actual) {
		return String.format(Locale.ROOT, "expected=%s actual=%s", preview(expected), preview(actual));
	}

	private static String preview(String value) {
		String normalized = normalize(value);
		return normalized.length() <= 120 ? normalized : normalized.substring(0, 117) + "...";
	}

}
