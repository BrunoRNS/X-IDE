package org.xide.sockets;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.protocol.SocketMessage;

/**
 * Shared validation and timeout helpers for the student-facing sandbox controllers.
 *
 * <p>
 * Test, submit and debug controllers all forward an object payload to the worker and wait
 * for the correlated response. The helpers here keep those controllers focused on their
 * route-specific timeout calculation.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SandboxRequests {

	/**
	 * Extra time granted for compilation and queueing on top of the client timeout.
	 */
	public static final long COMPILE_GRACE_MS = 60_000;

	/**
	 * Maximum time the server waits for any worker response.
	 */
	public static final long MAX_WAIT_MS = 3_600_000;

	private SandboxRequests() {
	}

	/**
	 * Returns the object payload of a request.
	 * @param request request frame
	 * @param route route used in the error message
	 * @return the object payload
	 * @throws IllegalArgumentException when the payload is missing or not an object
	 */
	public static JsonNode requirePayload(SocketMessage request, String route) {
		JsonNode payload = request.payload();
		if (payload == null || payload.isNull() || !payload.isObject()) {
			throw new IllegalArgumentException("Missing JSON payload for " + route);
		}
		return payload;
	}

	/**
	 * Clamps a computed wait to the allowed range.
	 * @param waitMs requested wait in milliseconds
	 * @return the bounded wait
	 */
	public static long bounded(long waitMs) {
		return Math.min(Math.max(waitMs, COMPILE_GRACE_MS), MAX_WAIT_MS);
	}

}
