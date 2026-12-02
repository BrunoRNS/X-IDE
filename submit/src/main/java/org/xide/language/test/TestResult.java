package org.xide.language.test;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Payload of a {@code /test} response.
 *
 * <p>
 * {@code time} is the execution time in seconds and stays {@code null} when the program
 * did not run (compilation failure) or was killed by the timeout. {@code compileError} is
 * only present when compilation failed. {@code output} contains stdout and stderr merged
 * in the order the process wrote them.
 *
 * @param output combined standard output and standard error
 * @param time execution time in seconds, or {@code null}
 * @param timeout whether the process was killed by the time limit
 * @param compileError {@code true} only when compilation failed, otherwise absent
 * @since v1.1.0
 * @author BrunoRNS
 */
public record TestResult(String output, Double time, boolean timeout,
		@JsonInclude(JsonInclude.Include.NON_NULL) Boolean compileError) {

	public TestResult {
		output = output == null ? "" : output;
	}

}
