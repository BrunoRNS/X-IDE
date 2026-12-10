package org.xide.editor.ui;

import java.nio.file.Path;
import java.util.Map;

import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.xide.editor.service.EditorSource;
import org.xide.problem.dto.ProblemDTO;

import io.simpleide.ui.io.IOPanel;

/**
 * Verifies the submit action sends the selected problem and shows the AI review as the
 * final judged stage.
 */
class SubmitExecutionActionTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	@Test
	void requestCarriesTheSelectedProblemAndLanguage() {
		SubmitExecutionAction action = new SubmitExecutionAction(problem());

		Map<String, Object> request = action.request(new EditorSource(Path.of("/workspace/Main.py"), "print(5)"), "");

		assertEquals(7L, request.get("problemId"));
		assertEquals("python", request.get("language"));
		assertEquals("Main.py", request.get("fileName"));
	}

	@Test
	void rendersTheAiReviewAfterTheSubtasks() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[true],"passed":true,"codeReviewPassed":true}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("Subtask 1: Accepted"));
		assertTrue(panel.getOutputText().contains("All subtasks passed."));
		assertTrue(panel.getOutputText().contains("AI review: passed"));
	}

	@Test
	void rendersAFailedAiReview() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[true],"passed":true,"codeReviewPassed":false}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("AI review: failed"));
	}

	@Test
	void rendersAnUnavailableAiReviewWithoutChangingTheSubtaskResult() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[true],"passed":true,"codeReviewPassed":null,
				 "codeReviewError":"Code review is temporarily unavailable."}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("AI review: unavailable"));
		assertTrue(panel.getOutputText().contains("All subtasks passed."));
	}

	@Test
	void rendersWrongAnswerAndSkipsTheAiReviewWhenDetailsAreUnavailable() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[false],"passed":false,"codeReviewPassed":null}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("Subtask 1: Wrong answer"));
		assertTrue(panel.getOutputText().contains("Verdict: Wrong answer."));
		assertTrue(panel.getOutputText().contains("AI review: not run (subtasks failed)"));
	}

	@Test
	void rendersTheSpecificTimeoutVerdictAndCase() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[false],"passed":false,"verdict":"TIME_LIMIT_EXCEEDED",
				 "subtaskResults":[{"passed":false,"verdict":"TIME_LIMIT_EXCEEDED","failedCase":2,
				  "message":"Subtask exceeded its 10,000 ms execution-time limit."}]}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("Subtask 1: Time limit exceeded (case 2)"));
		assertTrue(panel.getOutputText().contains("Verdict: Time limit exceeded."));
	}

	@Test
	void rendersCompilationDiagnostics() throws Exception {
		IOPanel panel = new IOPanel();
		JsonNode result = MAPPER.readTree("""
				{"subtasks":[false],"passed":false,"verdict":"COMPILATION_ERROR",
				 "subtaskResults":[{"passed":false,"verdict":"COMPILATION_ERROR","failedCase":null,
				  "message":"cannot find symbol"}]}
				""");

		render(new SubmitExecutionAction(problem()), result, panel);

		assertTrue(panel.getOutputText().contains("Compilation error"));
		assertTrue(panel.getOutputText().contains("cannot find symbol"));
	}

	private static ProblemDTO problem() {
		return new ProblemDTO(7L, "Sum");
	}

	private static void render(SubmitExecutionAction action, JsonNode result, IOPanel panel) throws Exception {
		SwingUtilities.invokeAndWait(() -> action.render(result, panel));
	}

}
