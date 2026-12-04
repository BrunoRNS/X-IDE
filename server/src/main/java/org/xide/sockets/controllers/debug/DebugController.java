package org.xide.sockets.controllers.debug;

import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.websocket.Session;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.SandboxRequests;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Student-facing routes that start and control an isolated debug session.
 *
 * <p>
 * The server owns the debug session id: it deep-copies the request, writes a fresh
 * {@code requestId} and registers the student session before forwarding the start to the
 * worker. Worker events on {@code /debug/event} are then delivered only to that session.
 * Control commands are accepted only from the same session.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class DebugController {

	private static final long WAIT_MS = 30_000;

	/**
	 * Starts a debug session on the worker and returns its acknowledgement.
	 * @param request request frame
	 * @param session owning student session
	 * @return the worker acknowledgement, including the server generated request id
	 */
	@WebSocketRoute(value = "/debug", protectedRoute = true)
	public JsonNode debug(SocketMessage request, Session session) {
		JsonNode payload = SandboxRequests.requirePayload(request, "/debug");
		String requestId = UUID.randomUUID().toString();
		ObjectNode forward = payload.deepCopy();
		forward.put("requestId", requestId);
		DebugClients.register(requestId, session);
		try {
			SocketMessage response = SubmitWorkers.request("/debug", forward, WAIT_MS);
			return response.payload();
		}
		catch (RuntimeException error) {
			DebugClients.unregister(requestId);
			throw error;
		}
	}

	/**
	 * Applies a control command to a debug session owned by the caller.
	 * @param request request frame
	 * @param session calling student session
	 * @return the worker control result
	 */
	@WebSocketRoute(value = "/debug/control", protectedRoute = true)
	public JsonNode control(SocketMessage request, Session session) {
		JsonNode payload = SandboxRequests.requirePayload(request, "/debug/control");
		JsonNode id = payload.get("requestId");
		if (id == null || id.isNull() || id.asText().isBlank()) {
			throw new IllegalArgumentException("/debug/control requires a requestId");
		}
		String requestId = id.asText();
		if (!DebugClients.owns(requestId, session)) {
			throw new IllegalArgumentException("/debug/control requires the owning debug session");
		}
		SocketMessage response = SubmitWorkers.request("/debug/control", payload.deepCopy(), WAIT_MS);
		return response.payload();
	}

}
