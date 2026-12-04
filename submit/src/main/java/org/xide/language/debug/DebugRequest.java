package org.xide.language.debug;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Payload of a {@code /debug} request. The worker starts a Debug Adapter Protocol
 * session, returns an acknowledgement, and streams state and output events afterwards.
 *
 * @param language language id, or {@code null} to infer it from {@code fileName}
 * @param fileName source file name, or {@code null} to use the language default
 * @param code source code
 * @param input standard input delivered all at once, terminated with EOF
 * @param breakpoints one-based breakpoint lines
 * @param timeoutMs maximum session duration, or {@code null}
 * @param requestId correlation id assigned by the main server
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DebugRequest(String language, String fileName, String code, String input, List<Integer> breakpoints,
		Long timeoutMs, String requestId) {

	public DebugRequest {
		input = input == null ? "" : input;
		breakpoints = breakpoints == null ? List.of() : List.copyOf(breakpoints);
	}

	/**
	 * Returns the effective session timeout.
	 * @param fallback configured default in milliseconds
	 * @return the request timeout, or the fallback
	 */
	public long timeoutOrDefault(long fallback) {
		if (this.timeoutMs == null) {
			return fallback;
		}
		long timeout = timeoutMs;
		return timeout <= 0 ? fallback : timeout;
	}

}
