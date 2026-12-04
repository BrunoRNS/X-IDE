package org.xide.websocket.client;

import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.websocket.ClientEndpoint;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.sockets.annotations.WebSocketRouter;

/**
 * Worker-side Jakarta WebSocket endpoint used as a Tyrus client.
 *
 * <p>
 * The main server sends requests on the worker connection. Each frame is dispatched
 * through the shared {@link WebSocketRouter}, and a non-null handler result is sent back
 * as a response frame. Handler failures are also answered so the server never waits for a
 * request that will not complete.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@ClientEndpoint
public final class WorkerEndpoint {

	private static final Logger LOGGER = Logger.getLogger(WorkerEndpoint.class.getName());

	private final WebSocketRouter router;

	private final WorkerClient client;

	/**
	 * Creates an endpoint.
	 * @param router worker router
	 * @param client owning client used to send responses
	 */
	public WorkerEndpoint(WebSocketRouter router, WorkerClient client) {
		this.router = router;
		this.client = client;
	}

	/**
	 * Starts the handshake after the WebSocket connects.
	 * @param session opened session
	 */
	@OnOpen
	public void onOpen(Session session) {
		client.opened(session);
		LOGGER.info(() -> "Connected to the main server: " + session.getRequestURI());
		client.send(SocketMessage.text("/develop/ping", SocketMessage.PING));
	}

	/**
	 * Dispatches one request and sends its response.
	 * @param json encoded request frame
	 */
	@OnMessage
	public void onMessage(String json) {
		SocketMessage message = null;
		try {
			SocketMessage incoming = SocketMessageCodec.decode(json);
			message = incoming;
			if (incoming.response()) {
				return;
			}
			Optional<SocketMessage> response = router.dispatch(incoming);
			if (response.isPresent()) {
				SocketMessage reply = response.get();
				SocketMessage correlated = withRequestId(reply, incoming.requestId());
				client.send(correlated);
			}
		}
		catch (Exception error) {
			LOGGER.log(Level.WARNING, "Worker route failed", error);
			if (message != null) {
				client.send(SocketMessage.errorResponse(message.route(),
						"Worker error: "
								+ (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()),
						message.requestId()));
			}
		}
	}

	/**
	 * Echoes the caller's correlation id on the response. The router only knows the route
	 * and payload, so this is done at the transport boundary for every controller.
	 */
	private static SocketMessage withRequestId(SocketMessage response, String requestId) {
		if (requestId == null || requestId.equals(response.requestId())) {
			return response;
		}
		return SocketMessage.response(response.route(), response.payload(), requestId);
	}

	@OnClose
	public void onClose(Session session) {
		LOGGER.info("Disconnected from the main server");
		client.closed();
	}

	@OnError
	public void onError(Session session, Throwable error) {
		LOGGER.log(Level.WARNING, "Worker WebSocket error", error);
		client.closed();
	}

}
