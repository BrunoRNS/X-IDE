package org.xide.sockets.controllers.submit;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.config.SubmissionTimeouts;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.SandboxRequests;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Student-facing route that forwards submissions to the isolated submit worker.
 *
 * <p>
 * The worker correlates every response by the request id, so concurrent submissions do
 * not need a server-side execution lock. The wait is derived from the request limits:
 * compilation grace plus the timeout of every subtask case, bounded by
 * {@link SandboxRequests#MAX_WAIT_MS}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SubmitController {

	/**
	 * Forwards a {@code /submit} request.
	 * @param request request frame
	 * @return the worker's {@code SubmitResult} JSON
	 */
	@WebSocketRoute(value = "/submit", protectedRoute = true)
	public Object submit(SocketMessage request) {
		JsonNode payload = SandboxRequests.requirePayload(request, "/submit");
		return SubmitWorkers.request("/submit", payload, submitWait(payload)).payload();
	}

	private static long submitWait(JsonNode payload) {
		String language = payload.path("language").asText(null);
		String fileName = payload.path("fileName").asText(null);
		Long requestedDefault = requestTimeout(payload);
		long defaultTimeout = SubmissionTimeouts.resolve(language, fileName, requestedDefault);
		long total = SandboxRequests.COMPILE_GRACE_MS;
		for (JsonNode subtask : payload.path("subtasks")) {
			long timeout = SubmissionTimeouts.resolveRequestedTimeout(requestTimeout(subtask), defaultTimeout);
			int cases = Math.max(1, subtask.path("cases").size());
			total += timeout * cases;
		}
		return SandboxRequests.bounded(total);
	}

	private static Long requestTimeout(JsonNode request) {
		JsonNode timeout = request.get("timeoutMs");
		return timeout != null && timeout.isNumber() ? timeout.longValue() : null;
	}

}
