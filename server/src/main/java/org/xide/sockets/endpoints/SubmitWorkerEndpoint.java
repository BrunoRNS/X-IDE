package org.xide.sockets.endpoints;

import java.io.IOException;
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
 * Responses complete the pending request future, feature push frames (such as debug
 * events) are dispatched to their registered handler, and status frames update the cached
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
		String problem = tokenProblem(session);
		if (problem != null) {
			close(session, problem);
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
			if (SubmitWorkers.dispatchPush(message)) {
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
	 * Checks the shared worker token. A deployment may opt out only by explicitly setting
	 * {@code SUBMIT_ALLOW_UNTOKENED_WORKER=true}, which is intended for local
	 * development; otherwise an unconfigured token would silently reduce authentication
	 * to IP pinning.
	 * @param session worker session
	 * @return reason to reject the handshake, or {@code null} when it may proceed
	 */
	private static String tokenProblem(Session session) {
		String expected = env("SUBMIT_WORKER_TOKEN");
		if (expected == null || expected.isBlank()) {
			if (Boolean.parseBoolean(env("SUBMIT_ALLOW_UNTOKENED_WORKER"))) {
				return null;
			}
			LOGGER.warning("Rejecting submit worker: no submit worker token is registered");
			return "No submit worker token registered on the server";
		}

		List<String> provided = session.getRequestParameterMap().get("token");
		if (provided != null) {
			for (String value : provided) {
				if (expected.equals(value)) {
					return null;
				}
			}
		}

		return "Submit worker token does not match the server";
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
		catch (IOException ignored) {
			LOGGER.fine(() -> "Failed to close submit worker session: " + ignored.getMessage());
		}
		catch (Exception ignored) {
			LOGGER.fine(() -> "Failed to close submit worker session: " + ignored.getMessage());
		}
	}

}
