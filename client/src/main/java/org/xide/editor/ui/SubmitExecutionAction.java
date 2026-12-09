package org.xide.editor.ui;

import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.ExecutionRequestFactory;
import org.xide.problem.dto.ProblemDTO;

import io.simpleide.language.io.OutputType;
import io.simpleide.ui.io.IOPanel;

/**
 * Submits the open source for the selected problem and prints each subtask result.
 *
 * <p>
 * The request carries the selected problem id; the server builds the subtasks and the
 * console input is not used.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitExecutionAction implements ExecutionAction {

	private final ProblemDTO problem;

	public SubmitExecutionAction(ProblemDTO problem) {
		this.problem = Objects.requireNonNull(problem, "problem");
	}

	@Override
	public String route() {
		return "/submit";
	}

	@Override
	public Map<String, Object> request(EditorSource source, String input) {
		return ExecutionRequestFactory.submit(source.path(), source.code(), problem.id());
	}

	@Override
	public void render(JsonNode result, IOPanel ioPanel) {
		JsonNode subtasks = result.path("subtasks");
		for (int index = 0; index < subtasks.size(); index++) {
			boolean passed = subtasks.get(index).asBoolean(false);
			ioPanel.appendLine(passed ? OutputType.OUTPUT : OutputType.ERROR,
					"Subtask " + (index + 1) + ": " + (passed ? "passed" : "failed"));
		}
		boolean passed = result.path("passed").asBoolean(false);
		ioPanel.appendLine(passed ? OutputType.OUTPUT : OutputType.ERROR,
				passed ? "All subtasks passed." : "One or more subtasks failed.");
		renderCodeReview(result, ioPanel, passed);
	}

	/**
	 * Prints the optional AI review as another judged stage, after the subtasks. The
	 * server only runs it when every subtask passed; it never changes the judge result.
	 */
	private static void renderCodeReview(JsonNode result, IOPanel ioPanel, boolean passed) {
		if (!passed) {
			ioPanel.appendLine(OutputType.DEBUG, "AI review: not run (subtasks failed)");
			return;
		}
		if (result.path("codeReviewPassed").isBoolean()) {
			boolean approved = result.path("codeReviewPassed").booleanValue();
			ioPanel.appendLine(approved ? OutputType.OUTPUT : OutputType.ERROR,
					"AI review: " + (approved ? "passed" : "failed"));
			return;
		}
		if (result.hasNonNull("codeReviewError")) {
			ioPanel.appendLine(OutputType.DEBUG,
					"AI review: unavailable (" + result.path("codeReviewError").asText() + ")");
		}
	}

}
