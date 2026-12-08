package org.xide.editor.service.transport;

import java.util.Map;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.client.sockets.WebSocketClient;
import org.xide.protocol.SocketMessage;

/**
 * {@link EditorTransport} backed by the shared {@link WebSocketClient}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WebSocketEditorTransport implements EditorTransport {

	private static final long SEND_TIMEOUT_SECONDS = 5;

	@Override
	public JsonNode request(String route, Map<String, Object> payload, long timeoutSeconds) throws Exception {
		WebSocketClient client = WebSocketClient.getInstance();
		while (client.receive(route, 0, TimeUnit.MILLISECONDS) != null) {
		}
		client.sendRequest(route, payload).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
		while (System.nanoTime() < deadline) {
			long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
			long pollMillis = Math.max(1, Math.min(250, remainingMillis));
			SocketMessage response = client.receive(route, pollMillis, TimeUnit.MILLISECONDS);
			if (response != null) {
				return response.payload();
			}
			SocketMessage error = client.receive("/error", 0, TimeUnit.MILLISECONDS);
			if (error != null) {
				throw new IllegalStateException(webSocketError(error.payload()));
			}
		}
		throw new TimeoutException("The server did not respond to " + route + " in time.");
	}

	@Override
	public Future<Void> send(String route, Map<String, Object> payload) throws Exception {
		return WebSocketClient.getInstance().sendRequest(route, payload);
	}

	@Override
	public SocketMessage receive(String route, long timeout, TimeUnit unit) throws InterruptedException {
		return WebSocketClient.getInstance().receive(route, timeout, unit);
	}

	private static String webSocketError(JsonNode payload) {
		if (payload == null || payload.isNull()) {
			return "The server rejected the request.";
		}
		if (payload.isTextual()) {
			return payload.asText();
		}
		return payload.path("error").asText(payload.toString());
	}

}
