package org.xide.language.submit;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Payload of a {@code /submit} request. The worker compiles the source once and runs
 * every case of every subtask, returning one boolean per subtask in the requested order.
 *
 * <p>
 * {@code timeoutMs} and {@code memoryMb} are the request-wide defaults. The effective
 * timeout for each subtask resolves in this order: the subtask value, then this request
 * value, then the language-specific worker default; it is capped by the configured
 * maximum and shared across that subtask's cases.
 *
 * @param language language id, or {@code null} to infer it from {@code fileName}
 * @param fileName source file name, or {@code null} to use the language default
 * @param code source code
 * @param subtasks subtasks to run in order
 * @param timeoutMs default per-subtask timeout, or {@code null}
 * @param memoryMb default memory limit, or {@code null}
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SubmitRequest(String language, String fileName, String code, List<Subtask> subtasks, Long timeoutMs,
		Integer memoryMb) {

	public SubmitRequest {
		subtasks = Subtask.copyOf(subtasks);
	}

	/**
	 * Returns the effective default timeout.
	 * @param fallback configured default in milliseconds
	 * @return the request timeout, or the fallback
	 */
	public long timeoutOrDefault(long fallback) {
		if (timeoutMs == null) {
			return fallback;
		}
		long timeout = timeoutMs;
		return timeout <= 0 ? fallback : timeout;
	}

	/**
	 * Returns the effective default memory.
	 * @param fallback configured default in megabytes
	 * @return the request memory, or the fallback
	 */
	public int memoryOrDefault(int fallback) {
		if (memoryMb == null) {
			return fallback;
		}
		int memory = memoryMb;
		return memory <= 0 ? fallback : memory;
	}

}
