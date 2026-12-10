package org.xide.language.submit;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * One subtask of an exercise submission: a group of input/output cases with its own
 * timeout and memory limit.
 *
 * <p>
 * Its timeout is one execution-time budget shared by its cases. The timer starts in the
 * worker after compilation, so request transit and other subtasks do not consume it. A
 * subtask passes only when every case passes. The subtask limits take priority over the
 * request limits, which take priority over the worker configuration.
 *
 * @param timeoutMs per-subtask timeout, or {@code null} to use the request default
 * @param memoryMb per-subtask memory limit, or {@code null} to use the request default
 * @param cases input/output cases run in order
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Subtask(Long timeoutMs, Integer memoryMb, List<TestCase> cases) {

	public Subtask {
		cases = cases == null ? List.of() : List.copyOf(cases);
	}

	/**
	 * Returns the effective timeout for this subtask.
	 * @param fallback default timeout in milliseconds
	 * @return the subtask timeout, or the fallback
	 */
	public long timeoutOrDefault(long fallback) {
		if (timeoutMs == null) {
			return fallback;
		}
		long timeout = timeoutMs;
		return timeout <= 0 ? fallback : timeout;
	}

	/**
	 * Returns the effective memory for this subtask.
	 * @param fallback default memory in megabytes
	 * @return the subtask memory, or the fallback
	 */
	public int memoryOrDefault(int fallback) {
		if (memoryMb == null) {
			return fallback;
		}
		int memory = memoryMb;
		return memory <= 0 ? fallback : memory;
	}

	/**
	 * Reports whether this subtask has at least one case.
	 * @return {@code true} when {@link #cases()} is not empty
	 */
	public boolean hasCases() {
		return !cases.isEmpty();
	}

	/**
	 * Returns the subtasks of a submission.
	 * @param subtasks requested subtasks, may be {@code null}
	 * @return an immutable list
	 */
	public static List<Subtask> copyOf(List<Subtask> subtasks) {
		return subtasks == null ? List.of() : List.copyOf(subtasks);
	}

	public List<TestCase> getCases() {
		return cases;
	}

}
