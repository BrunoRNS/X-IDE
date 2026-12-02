package org.xide.sockets.controllers.sandbox;

import java.util.Map;

import org.xide.protocol.SocketMessage;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Student-facing route that reports the isolated worker status.
 *
 * <p>
 * The worker is optional: when none is connected the route still answers with a
 * disconnected snapshot instead of an error.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SandboxStatusController {

	/**
	 * Returns the worker status.
	 * @param request request frame
	 * @return the status JSON
	 */
	@WebSocketRoute(value = "/sandbox/status", protectedRoute = true)
	public Object status(SocketMessage request) {
		if (!SubmitWorkers.hasWorker()) {
			return Map.of("connected", false, "waiting", 0, "running", 0, "capacity", 0);
		}
		SocketMessage response = SubmitWorkers.request("/sandbox/status", Map.of(), 30_000);
		SubmitWorkers.updateStatus(response);
		return response.payload();
	}

}
