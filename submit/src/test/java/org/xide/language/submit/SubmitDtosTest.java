package org.xide.language.submit;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.xide.protocol.SocketMessageCodec;

class SubmitDtosTest {

	@Test
	void ignoresUnknownFieldsAndNormalizesNulls() {
		JsonNode json = SocketMessageCodec
			.toJsonNode(Map.of("input", "1 2\n", "expectedOutput", "3\n", "unknown", true));
		TestCase testCase = SocketMessageCodec.fromJsonNode(json, TestCase.class);
		assertEquals("1 2\n", testCase.input());
		assertEquals("3\n", testCase.expectedOutput());
		assertEquals("", new TestCase(null, null).input());
	}

	@Test
	void subtaskCopiesItsCasesAndResolvesLimits() {
		Subtask subtask = new Subtask(null, null, null);
		assertTrue(subtask.cases().isEmpty());
		assertFalse(subtask.hasCases());
		assertEquals(5_000, subtask.timeoutOrDefault(5_000));
		assertEquals(256, subtask.memoryOrDefault(256));
		assertEquals(2_000, new Subtask(2_000L, 512, List.of()).timeoutOrDefault(5_000));
		assertEquals(512, new Subtask(2_000L, 512, List.of()).memoryOrDefault(256));
	}

	@Test
	void subtaskCasesAreImmutable() {
		Subtask subtask = new Subtask(1_000L, 128, List.of(new TestCase("", "1")));
		assertThatThrownBy(() -> subtask.cases().add(new TestCase("", "2")))
			.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void requestCopiesSubtasksAndResolvesLimits() {
		SubmitRequest request = new SubmitRequest(null, null, "", null, null, null);
		assertTrue(request.subtasks().isEmpty());
		assertEquals(5_000, request.timeoutOrDefault(5_000));
		assertEquals(256, request.memoryOrDefault(256));
	}

	@Test
	void submitResultComputesTheOverallAnd() {
		assertTrue(SubmitResult.of(List.of(true, true)).passed());
		assertFalse(SubmitResult.of(List.of(true, false)).passed());
		assertFalse(SubmitResult.of(List.of()).passed());
		assertEquals(List.of(true, false), SubmitResult.of(List.of(true, false)).subtasks());
	}

	@Test
	void submitResultIsImmutable() {
		SubmitResult result = new SubmitResult(List.of(true), true);
		assertThatThrownBy(() -> result.subtasks().add(false)).isInstanceOf(UnsupportedOperationException.class);
		assertTrue(new SubmitResult(null, false).subtasks().isEmpty());
	}

	@Test
	void serializesDetailedSubtaskVerdicts() {
		SubmitResult result = SubmitResult
			.ofResults(List.of(SubtaskResult.failed(SubmissionVerdict.TIME_LIMIT_EXCEEDED, 2, "Time limit exceeded.")));

		JsonNode json = SocketMessageCodec.toJsonNode(result);

		assertEquals("TIME_LIMIT_EXCEEDED", json.path("subtaskResults").get(0).path("verdict").asText());
		assertEquals(2, json.path("subtaskResults").get(0).path("failedCase").intValue());
		assertEquals("Time limit exceeded.", json.path("subtaskResults").get(0).path("message").asText());
	}

}
