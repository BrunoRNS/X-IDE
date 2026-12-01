package org.xide.sockets.endpoints;

import java.util.Optional;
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
import org.xide.sockets.ClientSessions;
import org.xide.sockets.WebSocketServer;
import org.xide.sockets.annotations.WebSocketRouter;

/**
 * Server-side Jakarta WebSocket endpoint at {@code /socket}. Decodes
 * {@link org.xide.protocol.SocketMessage} frames, rejects requests to protected routes
 * without a logged-in session, dispatches via the shared router, sends responses
 * synchronously, records response frames, tracks sessions in
 * {@link org.xide.sockets.ClientSessions}, and reports errors on {@code /error}.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
@ServerEndpoint("/socket")
public final class WebSocketEndpoint {

	private static final Logger LOGGER = Logger.getLogger(WebSocketEndpoint.class.getName());

	private volatile WebSocketRouter router;

	@OnOpen
	public void onOpen(Session session) {
		router = WebSocketServer.getInstance().getRouter();
		ClientSessions.register(session);
		LOGGER.info(() -> "WebSocket client connected: " + session.getId());
	}

	@OnMessage
	public void onMessage(Session session, String json) {
		WebSocketRouter activeRouter = router;
		if (activeRouter == null) {
			send(session,
					SocketMessage.response("/error", SocketMessageCodec.toJsonNode("WebSocket router is not ready")));
			return;
		}

		try {
			SocketMessage message = SocketMessageCodec.decode(json);
			if (message.response()) {
				ClientSessions.recordPong(message);
				return;
			}
			if (activeRouter.isProtected(message.route()) && !ClientSessions.isLogged(session)) {
				send(session,
						SocketMessage.textResponse("/error", "Protected route requires login: " + message.route()));
				return;
			}
			Optional<SocketMessage> response = activeRouter.dispatch(message, session);
			response.ifPresent(result -> send(session, result));
		}
		catch (Exception e) {
			send(session, SocketMessage.response("/error", SocketMessageCodec.toJsonNode(errorMessage(e))));
		}
	}

	@OnClose
	public void onClose(Session session, CloseReason reason) {
		ClientSessions.unregister(session);
		LOGGER.info(() -> "WebSocket client disconnected: " + reason.getReasonPhrase());
	}

	@OnError
	public void onError(Session session, Throwable error) {
		LOGGER.log(Level.WARNING, "WebSocket connection error", error);
	}

	private static String errorMessage(Exception error) {
		String message = error.getMessage();
		Throwable cause = error.getCause();
		if (cause != null && cause.getMessage() != null && !cause.getMessage().isBlank()) {
			return message + ": " + cause.getMessage();
		}
		return message;
	}

	private static void send(Session session, SocketMessage message) {
		try {
			// Synchronous send: a response is always flushed before the next
			// inbound frame is handled, and pushes are ordered before the
			// reply that triggered them.
			session.getBasicRemote().sendText(SocketMessageCodec.encode(message));
		}
		catch (Exception e) {
			LOGGER.log(Level.SEVERE, "Failed to send WebSocket response", e);
		}
	}

}
