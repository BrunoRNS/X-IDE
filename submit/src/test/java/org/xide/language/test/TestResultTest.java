package org.xide.language.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.xide.protocol.SocketMessageCodec;

class TestResultTest {

	@Test
	void keepsTimeAsNullWhenThereWasNoExecution() {
		JsonNode json = SocketMessageCodec.toJsonNode(new TestResult("partial", null, true, null));
		assertTrue(json.has("time"));
		assertTrue(json.get("time").isNull());
		assertTrue(json.get("timeout").asBoolean());
		assertFalse(json.has("compileError"));
	}

	@Test
	void includesCompileErrorOnlyOnFailure() {
		JsonNode failed = SocketMessageCodec.toJsonNode(new TestResult("error", null, false, true));
		assertTrue(failed.get("compileError").asBoolean());

		JsonNode success = SocketMessageCodec.toJsonNode(new TestResult("3\n", 0.042, false, null));
		assertEquals(0.042, success.get("time").asDouble());
		assertFalse(success.has("compileError"));
	}

}
