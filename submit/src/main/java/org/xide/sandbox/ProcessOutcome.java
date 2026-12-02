package org.xide.sandbox;

/**
 * Result of one sandboxed process execution.
 *
 * @param output combined standard output and standard error
 * @param exitCode process exit code, or {@code -1} when it was killed
 * @param timedOut whether the execution hit its timeout
 * @param truncated whether the output was cut at the configured byte cap
 * @param durationMs user CPU time in milliseconds when measured; otherwise wall-clock
 * time
 * @since v1.1.0
 * @author BrunoRNS
 */
public record ProcessOutcome(String output, int exitCode, boolean timedOut, boolean truncated, long durationMs) {

	public ProcessOutcome {
		output = output == null ? "" : output;
	}

	/**
	 * Reports whether the process finished normally with exit code zero.
	 * @return {@code true} when the process completed successfully
	 */
	public boolean succeeded() {
		return !timedOut && exitCode == 0;
	}

}
