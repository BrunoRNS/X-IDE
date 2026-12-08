package org.xide.editor.service;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.xide.protocol.SocketMessageCodec;

class DebugEventTest {

	@Test
	void decodesRemoteOutputAndTerminalEvents() {
		JsonNode payload = SocketMessageCodec
			.toJsonNode(Map.of("requestId", "debug-123", "state", "output", "output", "hello\n", "terminal", true));

		DebugEvent event = DebugEvent.from(payload);

		assertEquals("debug-123", event.requestId());
		assertEquals("output", event.state());
		assertEquals("hello\n", event.output());
		assertTrue(event.terminal());
		assertNull(event.message());
	}

	@Test
	void rejectsEventsWithoutRequiredSessionIdentity() {
		JsonNode payload = SocketMessageCodec.toJsonNode(Map.of("state", "started"));

		assertThatThrownBy(() -> DebugEvent.from(payload)).isInstanceOf(IllegalArgumentException.class);
	}

}
