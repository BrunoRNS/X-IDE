package org.xide.protocol;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Jackson-based codec translating between {@link SocketMessage} and JSON text, and
 * converting arbitrary objects to {@link com.fasterxml.jackson.databind.JsonNode} trees.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
public class SocketMessageCodec {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	public SocketMessageCodec() {
	}

	public static SocketMessage decode(String json) throws Exception {
		SocketMessage message = MAPPER.readValue(json, SocketMessage.class);
		if (message == null) {
			throw new IllegalArgumentException("WebSocket message must be a JSON object");
		}
		return message;
	}

	public static String encode(SocketMessage message) throws Exception {
		String in = MAPPER.writeValueAsString(message);
		return in;
	}

	public static <T> T fromJsonNode(JsonNode node, Class<T> type) {
		if (node == null || node.isNull()) {
			return null;
		}

		try {
			return MAPPER.treeToValue(node, type);
		}
		catch (Exception e) {
			throw new IllegalArgumentException("Cannot deserialize payload to " + type.getName(), e);
		}
	}

	public static <T> T fromJsonNode(JsonNode node, TypeReference<T> type) {
		if (node == null || node.isNull()) {
			return null;
		}

		try {
			return MAPPER.convertValue(node, type);
		}
		catch (Exception e) {
			throw new IllegalArgumentException("Cannot deserialize payload", e);
		}
	}

	public static JsonNode toJsonNode(Object value) {
		return MAPPER.valueToTree(value);
	}

	/**
	 * Converts a JSON tree to a Java value of the given type.
	 * @param value the JSON tree to convert
	 * @param type the target type
	 * @param <T> the target type
	 * @return the converted value, or {@code null} when {@code value} is {@code null}
	 */
	public static <T> T fromJsonNode(JsonNode value, Class<T> type) {
		return value == null ? null : MAPPER.convertValue(value, type);
	}

}
