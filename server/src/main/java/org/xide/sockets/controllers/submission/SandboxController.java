package org.xide.sockets.controllers.submission;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.websocket.Session;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.SubmitWorkers;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Student-facing routes that forward execution requests to the isolated submit worker.
 *
 * <p>
 * Submit and test are serialized with a lock because the protocol frame has no request id
 * and the worker answers on the same route. Debug uses a {@code requestId} inside the
 * payload so its events can be routed back to the student that started the session. Every
 * request carries its own timeout and memory limits, and every reply is JSON.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class SandboxController {

	private static final long COMPILE_GRACE_MS = 60_000;

	private static final long MAX_WAIT_MS = 3_600_000;

	private final ReentrantLock executionLock = new ReentrantLock(true);

	/**
	 * Forwards a {@code /submit} request.
	 * @param request request frame
	 * @return the worker's {@code SubmitResult} JSON
	 */
	@WebSocketRoute(value = "/submit", protectedRoute = true)
	public Object submit(SocketMessage request) {
		JsonNode payload = requirePayload(request, "/submit");
		executionLock.lock();
		try {
			return SubmitWorkers.request("/submit", payload, submitWait(payload)).payload();
		}
		finally {
			executionLock.unlock();
		}
	}

	/**
	 * Forwards a {@code /test} request.
	 * @param request request frame
	 * @return the worker's {@code TestResult} JSON
	 */
	@WebSocketRoute(value = "/test", protectedRoute = true)
	public Object test(SocketMessage request) {
		JsonNode payload = requirePayload(request, "/test");
		executionLock.lock();
		try {
			return SubmitWorkers.request("/test", payload, testWait(payload)).payload();
		}
		finally {
			executionLock.unlock();
		}
	}

	/**
	 * Starts a debug session and returns the worker acknowledgement.
	 * @param request request frame
	 * @param session student session that owns the debug events
	 * @return the acknowledgement JSON with {@code state} and {@code requestId}
	 */
	@WebSocketRoute(value = "/debug", protectedRoute = true)
	public Object debug(SocketMessage request, Session session) {
		JsonNode payload = requirePayload(request, "/debug");
		ObjectNode forward = payload.deepCopy();
		// The id is always generated here: accepting one from the student would let a
		// session overwrite another student's debug-event subscription.
		String requestId = UUID.randomUUID().toString();
		forward.put("requestId", requestId);
		SubmitWorkers.registerDebug(requestId, session);
		try {
			return SubmitWorkers.request("/debug", forward, 30_000).payload();
		}
		catch (RuntimeException error) {
			SubmitWorkers.unregisterDebug(requestId);
			throw error;
		}
	}

	/**
	 * Forwards a debug control command.
	 * @param request request frame
	 * @return the worker result JSON
	 */
	@WebSocketRoute(value = "/debug/control", protectedRoute = true)
	public Object control(SocketMessage request, Session session) {
		JsonNode payload = requirePayload(request, "/debug/control");
		String requestId = payload.path("requestId").asText("");
		if (requestId.isBlank()) {
			throw new IllegalArgumentException("/debug/control requires a requestId");
		}
		if (!SubmitWorkers.ownsDebug(requestId, session)) {
			throw new IllegalArgumentException("/debug/control belongs to another student session");
		}
		return SubmitWorkers.request("/debug/control", payload, 30_000).payload();
	}

	/**
	 * Returns the worker status, entering the same queue as every execution.
	 * @param request request frame
	 * @return the status JSON
	 */
	@WebSocketRoute(value = "/sandbox/status", protectedRoute = true)
	public Object status(SocketMessage request) {
		if (!SubmitWorkers.hasWorker()) {
			return Map.of("connected", false, "waiting", 0, "running", 0, "capacity", 0, "debugEnabled", false);
		}
		SocketMessage response = SubmitWorkers.request("/sandbox/status", Map.of(), 30_000);
		SubmitWorkers.updateStatus(response);
		return response.payload();
	}

	private static JsonNode requirePayload(SocketMessage request, String route) {
		JsonNode payload = request.payload();
		if (payload == null || payload.isNull() || !payload.isObject()) {
			throw new IllegalArgumentException("Missing JSON payload for " + route);
		}
		return payload;
	}

	private static long testWait(JsonNode payload) {
		long timeout = payload.path("timeoutMs").asLong(5_000);
		return bounded(timeout + COMPILE_GRACE_MS);
	}

	private static long submitWait(JsonNode payload) {
		long defaultTimeout = payload.path("timeoutMs").asLong(5_000);
		long total = COMPILE_GRACE_MS;
		for (JsonNode subtask : payload.path("subtasks")) {
			long timeout = subtask.path("timeoutMs").asLong(defaultTimeout);
			int cases = Math.max(1, subtask.path("cases").size());
			total += timeout * cases;
		}
		return bounded(total);
	}

	private static long bounded(long waitMs) {
		return Math.min(Math.max(waitMs, COMPILE_GRACE_MS), MAX_WAIT_MS);
	}

}
