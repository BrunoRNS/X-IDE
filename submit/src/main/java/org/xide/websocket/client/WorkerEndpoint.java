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

	@OnOpen
	public void onOpen(Session session) {
		client.opened(session);
		LOGGER.info(() -> "Connected to the main server: " + session.getRequestURI());
		// The main server records this worker IP only after a successful ping/pong and
		// keeps it for the lifetime of its JVM.
		client.send(SocketMessage.text("/develop/ping", SocketMessage.PING));
	}

	@OnMessage
	public void onMessage(String json) {
		SocketMessage message = null;
		try {
			message = SocketMessageCodec.decode(json);
			if (message.response()) {
				// A response to a worker-initiated request (for example the handshake
				// ping). Dispatching it again would answer the answer forever.
				return;
			}
			Optional<SocketMessage> response = router.dispatch(message);
			response.ifPresent(client::send);
		}
		catch (Exception error) {
			LOGGER.log(Level.WARNING, "Worker route failed", error);
			if (message != null) {
				client.send(SocketMessage.textResponse(message.route(), "Worker error: "
						+ (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage())));
			}
		}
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
