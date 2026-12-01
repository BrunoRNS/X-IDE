package org.xide.sockets.endpoints;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.websocket.CloseReason;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.SubmitWorkers;
import org.xide.utils.EnvRead;

/**
 * Server-side endpoint used by the isolated submit worker.
 *
 * <p>
 * The worker connects outbound to {@code /ws/submit}. The first frame it sends is a
 * ping/pong; only then is its IP recorded and accepted for the lifetime of this JVM.
 * Responses complete the pending request future, {@code /debug/event} frames are routed
 * only to the student that started the debug session, and status frames update the cached
 * worker status.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@ServerEndpoint("/submit")
public final class SubmitWorkerEndpoint {

	private static final Logger LOGGER = Logger.getLogger(SubmitWorkerEndpoint.class.getName());

	@OnOpen
	public void onOpen(Session session) {
		if (!tokenMatches(session)) {
			close(session, "Invalid submit worker token");
			return;
		}
		if (!SubmitWorkers.register(session)) {
			return;
		}
		LOGGER.info(() -> "Submit worker connection opened: " + session.getId());
	}

	@OnMessage
	public void onMessage(Session session, String json) {
		try {
			SocketMessage message = SocketMessageCodec.decode(json);
			if (message.response()) {
				if ("/sandbox/status".equals(message.route())) {
					SubmitWorkers.updateStatus(message);
				}
				SubmitWorkers.complete(message);
				return;
			}
			if ("/develop/ping".equals(message.route())) {
				if (SubmitWorkers.authenticate(session)) {
					send(session, SocketMessage.textResponse("/develop/ping", SocketMessage.PONG));
				}
				return;
			}
			if (!SubmitWorkers.hasWorker()) {
				send(session, SocketMessage.textResponse("/error", "Submit worker is not authenticated"));
				return;
			}
			if ("/debug/event".equals(message.route())) {
				SubmitWorkers.forwardDebugEvent(message);
				return;
			}
			LOGGER.fine(() -> "Ignoring unexpected worker frame on " + message.route());
		}
		catch (Exception error) {
			LOGGER.log(Level.WARNING, "Submit worker frame failed", error);
			send(session, SocketMessage.textResponse("/error", "Worker endpoint error: "
					+ (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())));
		}
	}

	@OnClose
	public void onClose(Session session, CloseReason reason) {
		SubmitWorkers.unregister(session);
		LOGGER.info(() -> "Submit worker disconnected: " + reason.getReasonPhrase());
	}

	@OnError
	public void onError(Session session, Throwable error) {
		LOGGER.log(Level.WARNING, "Submit worker WebSocket error", error);
		SubmitWorkers.unregister(session);
	}

	/**
	 * The shared secret is mandatory. A deployment may opt out only by explicitly setting
	 * {@code SUBMIT_ALLOW_UNTOKENED_WORKER=true}, which is intended for local
	 * development; otherwise an unconfigured token would silently reduce authentication
	 * to IP pinning.
	 */
	private static boolean tokenMatches(Session session) {
		String expected = env("SUBMIT_WORKER_TOKEN");
		if (expected == null || expected.isBlank()) {
			boolean allowUntokened = Boolean.parseBoolean(env("SUBMIT_ALLOW_UNTOKENED_WORKER"));
			if (!allowUntokened) {
				LOGGER.warning("Rejecting submit worker: SUBMIT_WORKER_TOKEN is not configured");
			}
			return allowUntokened;
		}
		List<String> provided = session.getRequestParameterMap().get("token");
		return provided != null && provided.stream().anyMatch(expected::equals);
	}

	private static String env(String name) {
		String value = System.getenv(name);
		return value == null || value.isBlank() ? EnvRead.get(name) : value;
	}

	private static void send(Session session, SocketMessage message) {
		try {
			session.getBasicRemote().sendText(SocketMessageCodec.encode(message));
		}
		catch (Exception error) {
			LOGGER.log(Level.FINE, "Unable to answer the submit worker", error);
		}
	}

	private static void close(Session session, String reason) {
		try {
			session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, reason));
		}
		catch (Exception ignored) {
			// The session may already be closed.
		}
	}

}
