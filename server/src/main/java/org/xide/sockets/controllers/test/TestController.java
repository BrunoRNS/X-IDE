package org.xide.sockets.controllers.test;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.config.SubmissionTimeouts;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.SandboxRequests;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Student-facing route that forwards {@code /test} to the isolated worker.
 *
 * <p>
 * The program runs once in the worker and the correlated response is relayed unchanged to
 * the student. The wait is derived from the client timeout plus the compile grace; the
 * shared worker registry already correlates responses, so no execution lock is needed.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class TestController {

	/**
	 * Forwards a {@code /test} request.
	 * @param request request frame
	 * @return the worker's {@code TestResult} JSON
	 */
	@WebSocketRoute(value = "/test", protectedRoute = true)
	public Object test(SocketMessage request) {
		JsonNode payload = SandboxRequests.requirePayload(request, "/test");
		long clientTimeoutMs = SubmissionTimeouts.resolve(payload);
		long wait = SandboxRequests.bounded(clientTimeoutMs + SandboxRequests.COMPILE_GRACE_MS);
		return SubmitWorkers.request("/test", payload, wait).payload();
	}

}
