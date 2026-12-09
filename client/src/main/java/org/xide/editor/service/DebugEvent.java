package org.xide.editor.service;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One server-forwarded event from a remote SIMPLE-IDE debug session.
 *
 * @param requestId server-generated debug session id
 * @param state event state
 * @param output program output for output events
 * @param terminal whether the session has ended
 * @param message optional status or error detail
 * @since v1.1.0
 * @author BrunoRNS
 */
public record DebugEvent(String requestId, String state, String output, boolean terminal, String message) {

	/**
	 * Decodes the debug event payload received on {@code /debug/event}.
	 * @param payload event JSON object
	 * @return the decoded event
	 * @throws IllegalArgumentException when the payload lacks its session id or state
	 */
	public static DebugEvent from(JsonNode payload) {
		if (payload == null || !payload.isObject()) {
			throw new IllegalArgumentException("A debug event must be a JSON object.");
		}
		String requestId = requiredText(payload, "requestId");
		String state = requiredText(payload, "state");
		return new DebugEvent(requestId, state, optionalText(payload, "output"),
				payload.path("terminal").asBoolean(false), optionalText(payload, "message"));
	}

	private static String requiredText(JsonNode payload, String field) {
		String value = optionalText(payload, field);
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("A debug event requires " + field + ".");
		}
		return value;
	}

	private static String optionalText(JsonNode payload, String field) {
		JsonNode value = payload.get(field);
		return value == null || value.isNull() ? null : value.asText();
	}

}
