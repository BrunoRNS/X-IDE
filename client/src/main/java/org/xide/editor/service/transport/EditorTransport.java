package org.xide.editor.service.transport;

import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.protocol.SocketMessage;

/**
 * Transport seam used by the editor execution and debug controllers.
 *
 * <p>
 * The production implementation talks to the server through
 * {@link org.xide.client.sockets.WebSocketClient}; tests can replace it without opening a
 * socket.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public interface EditorTransport {

	/**
	 * Sends a request and waits for its matching response.
	 * @param route server route
	 * @param payload request payload
	 * @param timeoutSeconds maximum time to wait for the response
	 * @return the response payload
	 * @throws Exception when the request fails or times out
	 */
	JsonNode request(String route, Map<String, Object> payload, long timeoutSeconds) throws Exception;

	/**
	 * Sends a request without waiting for its response.
	 * @param route server route
	 * @param payload request payload
	 * @return the asynchronous send operation
	 * @throws Exception when the request cannot be sent
	 */
	Future<Void> send(String route, Map<String, Object> payload) throws Exception;

	/**
	 * Waits for the next server message queued on a route.
	 * @param route server route
	 * @param timeout maximum wait time
	 * @param unit timeout unit
	 * @return the next message, or {@code null} when none arrives in time
	 * @throws InterruptedException when the waiting thread is interrupted
	 */
	SocketMessage receive(String route, long timeout, TimeUnit unit) throws InterruptedException;

}
