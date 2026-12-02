package org.xide.language.debug;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Control command sent by a student to a running debug session.
 *
 * <p>
 * Actions mirror the SIMPLE-IDE debug controls: {@code resume}, {@code pause},
 * {@code stepOver}, {@code stepInto}, {@code stepOut}, {@code stop} and
 * {@code breakpoints}. Action names are case-insensitive and accept the camelCase and
 * kebab-case spellings.
 *
 * @param requestId id of the debug session
 * @param action control action
 * @param breakpoints new one-based breakpoint lines for the {@code breakpoints} action
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DebugControl(String requestId, String action, List<Integer> breakpoints) {

	public DebugControl {
		breakpoints = breakpoints == null ? List.of() : List.copyOf(breakpoints);
	}

}
