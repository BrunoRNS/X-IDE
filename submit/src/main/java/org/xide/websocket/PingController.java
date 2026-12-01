package org.xide.websocket;

import java.util.Map;

import org.xide.SubmitService;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Worker health routes.
 *
 * <p>
 * {@code /develop/ping} confirms that the WebSocket link and the controller scanner are
 * working. {@code /sandbox/status} reports the queue and capacity state and is placed on
 * the same FIFO queue as every execution.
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
	 * @throws InterruptedException when the worker is interrupted while waiting for the
	 * queue
	 */
	@WebSocketRoute("/sandbox/status")
	public Map<String, Object> status(SocketMessage request) throws InterruptedException {
		return SubmitService.getInstance().status();
	}

}
