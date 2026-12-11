package org.xide.websocket;

import java.util.Map;

import org.xide.WorkerService;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Core worker health routes, present on every role.
 *
 * <p>
 * {@code /develop/ping} confirms that the WebSocket link and the controller scanner are
 * working. {@code /sandbox/status} reports the queue, the enabled roles and the feature
 * status fields.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
@WebSocketController
public final class PingController {

	/**
	 * Answers a ping.
	 * @param request request frame
	 * @return {@code pong}
	 */
	@WebSocketRoute("/develop/ping")
	public String ping(SocketMessage request) {
		return SocketMessage.PONG;
	}

	/**
	 * Returns the worker status.
	 * @param request request frame
	 * @return the JSON-ready status payload
	 */
	@WebSocketRoute("/sandbox/status")
	public Map<String, Object> status(SocketMessage request) {
		return WorkerService.getInstance().status();
	}

}
