package org.xide.protocol;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;

/**
 * Immutable WebSocket protocol frame. {@code route} selects the handler and must not be
 * blank; {@code payload} carries arbitrary JSON; {@code response} marks a message as a
 * response to a previous request; {@code requestId} correlates a response with its
 * request when several callers share the same route.
 *
 * <p>
 * {@code requestId} is optional for backwards compatibility with clients that omit it; a
 * response without one is matched by route. Every frame sent by the submit broker carries
 * one, and the worker echoes it on the response.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public record SocketMessage(String route, JsonNode payload,
		@JsonInclude(JsonInclude.Include.NON_DEFAULT) boolean response,
		@JsonInclude(JsonInclude.Include.NON_NULL) String requestId) {

	public static final String PING = "ping";

	public static final String PONG = "pong";

	public SocketMessage(String route, JsonNode payload) {
		this(route, payload, false, null);
	}

	public SocketMessage(String route, JsonNode payload, boolean response) {
		this(route, payload, response, null);
	}

	public SocketMessage {
		if (route == null || route.isBlank()) {
			throw new IllegalArgumentException("route must not be blank");
		}
	}

	public static SocketMessage text(String route, String payload) {
		return text(route, TextNode.valueOf(payload), null);
	}

	/**
	 * Builds a message whose payload is the given object converted to JSON (strings stay
	 * as text payloads). The conversion to a string happens when the message is encoded
	 * for sending.
	 */
	public static SocketMessage text(String route, Object payload) {
		return text(route, SocketMessageCodec.toJsonNode(payload), null);
	}

	public static SocketMessage text(String route, Object payload, String requestId) {
		return new SocketMessage(route, SocketMessageCodec.toJsonNode(payload), false, requestId);
	}

	public static SocketMessage response(String route, JsonNode payload) {
		return response(route, payload, null);
	}

	public static SocketMessage response(String route, JsonNode payload, String requestId) {
		return new SocketMessage(route, payload, true, requestId);
	}

	public static SocketMessage textResponse(String route, String payload) {
		return response(route, TextNode.valueOf(payload), null);
	}

	/**
	 * Builds a correlated response that the server turns into an {@code /error} frame for
	 * the caller instead of a successful result.
	 */
	public static SocketMessage errorResponse(String route, String message, String requestId) {
		return response(route, SocketMessageCodec.toJsonNode(Map.of("error", message == null ? "" : message)),
				requestId);
	}

	public <T> T getPayload(Class<T> type) {
		return SocketMessageCodec.fromJsonNode(payload, type);
	}

}
