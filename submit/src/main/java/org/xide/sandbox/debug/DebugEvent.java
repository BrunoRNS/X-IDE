package org.xide.sandbox.debug;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Event emitted by a debug session.
 *
 * <p>
 * {@code state} is one of {@code started}, {@code stopped}, {@code continued},
 * {@code output}, {@code terminated}, {@code timeout} or {@code error}. Output events
 * carry one line in {@code output}; state events carry a human-readable {@code message}
 * when the adapter provides one. The {@code terminal} flag marks the last event of a
 * session.
 *
 * @param requestId debug session correlation id
 * @param state event state
 * @param output output line for {@code output} events
 * @param terminal whether the session ended
 * @param message optional diagnostic message
 * @since v1.1.0
 * @author BrunoRNS
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DebugEvent(String requestId, String state, String output, boolean terminal, String message) {

	/**
	 * Session accepted and adapter starting.
	 * @param requestId session id
	 * @return the event
	 */
	public static DebugEvent started(String requestId) {
		return new DebugEvent(requestId, "started", null, false, null);
	}

	/**
	 * Execution stopped at a breakpoint or after a step.
	 * @param requestId session id
	 * @param threadId stopped thread
	 * @param reason adapter stop reason
	 * @return the event
	 */
	public static DebugEvent stopped(String requestId, int threadId, String reason) {
		return new DebugEvent(requestId, "stopped", null, false, "thread " + threadId + ": " + reason);
	}

	/**
	 * Execution resumed.
	 * @param requestId session id
	 * @return the event
	 */
	public static DebugEvent continued(String requestId) {
		return new DebugEvent(requestId, "continued", null, false, null);
	}

	/**
	 * One line of program output.
	 * @param requestId session id
	 * @param text output line
	 * @return the event
	 */
	public static DebugEvent output(String requestId, String text) {
		return new DebugEvent(requestId, "output", text, false, null);
	}

	/**
	 * The program finished.
	 * @param requestId session id
	 * @return the event
	 */
	public static DebugEvent terminated(String requestId) {
		return new DebugEvent(requestId, "terminated", null, true, null);
	}

	/**
	 * The session exceeded its configured duration.
	 * @param requestId session id
	 * @return the event
	 */
	public static DebugEvent timeout(String requestId) {
		return new DebugEvent(requestId, "timeout", null, true,
				"Tempo limite de execução atingido sem ponto de parada");
	}

	/**
	 * The session could not start or failed.
	 * @param requestId session id
	 * @param message diagnostic message
	 * @return the event
	 */
	public static DebugEvent error(String requestId, String message) {
		return new DebugEvent(requestId, "error", null, true, message);
	}

}
