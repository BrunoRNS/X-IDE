package org.xide.editor.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Verifies the request payloads sent from the editor to the submit module.
 */
class ExecutionRequestFactoryTest {

	@Test
	void createsTestRequestWithCurrentInputAndFileName() {
		Map<String, Object> request = ExecutionRequestFactory.test(Path.of("/workspace/Main.py"), "print(input())",
				"hello\n");

		assertEquals("Main.py", request.get("fileName"));
		assertEquals("print(input())", request.get("code"));
		assertEquals("hello\n", request.get("input"));
	}

	@Test
	void createsSubmissionRequestWithSelectedProblemAndLanguage() {
		Map<String, Object> request = ExecutionRequestFactory.submit(Path.of("/workspace/Main.py"), "print(5)", 7L);

		assertEquals("Main.py", request.get("fileName"));
		assertEquals("python", request.get("language"));
		assertEquals(7L, request.get("problemId"));
		assertEquals("print(5)", request.get("code"));
		assertThat(request).doesNotContainKey("subtasks");
	}

	@Test
	void rejectsSubmissionWithoutProblemId() {
		assertThatThrownBy(() -> ExecutionRequestFactory.submit(Path.of("Main.py"), "print(5)", null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void rejectsSubmissionForUnsupportedSourceFile() {
		assertThatThrownBy(() -> ExecutionRequestFactory.submit(Path.of("Main.cs"), "print(5)", 7L))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void createsDebugRequestWithInputAndOneBasedBreakpoints() {
		Map<String, Object> request = ExecutionRequestFactory.debug(Path.of("/workspace/Main.py"), "print(input())",
				"hello\n", List.of(2, 5));

		assertEquals("Main.py", request.get("fileName"));
		assertEquals("print(input())", request.get("code"));
		assertEquals("hello\n", request.get("input"));
		assertEquals(List.of(2, 5), request.get("breakpoints"));
	}

	@Test
	void createsControlRequestForServerOwnedSession() {
		assertEquals(Map.of("requestId", "debug-123", "action", "stepOver"),
				ExecutionRequestFactory.debugControl("debug-123", "stepOver"));
	}

}
