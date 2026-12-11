package org.xide.language.test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Payload of a {@code /test} request. The worker runs the program once and returns only
 * the captured output when the program finishes or the timeout expires.
 *
 * <p>
 * The request carries its own {@code timeoutMs} and {@code memoryMb}; when the timeout is
 * absent, the worker applies the default scaled for the resolved language.
 *
 * @param language language id, or {@code null} to infer it from {@code fileName}
 * @param fileName source file name, or {@code null} to use the language default
 * @param code source code
 * @param input standard input delivered all at once, terminated with EOF
 * @param timeoutMs execution timeout, or {@code null}
 * @param memoryMb memory limit override, or {@code null}
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TestRequest(String language, String fileName, String code, String input, Long timeoutMs,
		Integer memoryMb) {

	public TestRequest {
		input = input == null ? "" : input;
	}

	/**
	 * Returns the effective timeout.
	 * @param fallback configured default in milliseconds
	 * @return the request timeout, or the fallback
	 */
	public long timeoutOrDefault(long fallback) {
		return orDefault(timeoutMs, fallback);
	}

	/**
	 * Returns the effective memory.
	 * @param fallback configured default in megabytes
	 * @return the request memory, or the fallback
	 */
	public int memoryOrDefault(int fallback) {
		return orDefault(memoryMb, fallback);
	}

	private <T> T orDefault(T value, T fallback) {
		return value == null ? fallback : value;
	}

}
