package org.xide.editor.ui;

import java.util.Map;
import java.util.Locale;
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
		JsonNode subtaskResults = result.path("subtaskResults");
		for (int index = 0; index < subtasks.size(); index++) {
			boolean passed = subtasks.get(index).asBoolean(false);
			JsonNode detail = subtaskResults.path(index);
			String verdict = detail.path("verdict").asText(passed ? "ACCEPTED" : "WRONG_ANSWER");
			String line = "Subtask " + (index + 1) + ": " + verdictLabel(verdict);
			if (detail.path("failedCase").canConvertToInt()) {
				line += " (case " + detail.path("failedCase").intValue() + ")";
			}
			ioPanel.appendLine(passed ? OutputType.OUTPUT : OutputType.ERROR, line);
			String message = detail.path("message").asText();
			if (!passed && !message.isBlank()) {
				ioPanel.appendLine(OutputType.ERROR, message);
			}
		}
		boolean passed = result.path("passed").asBoolean(false);
		String verdict = result.path("verdict").asText(passed ? "ACCEPTED" : "WRONG_ANSWER");
		ioPanel.appendLine(passed ? OutputType.OUTPUT : OutputType.ERROR,
				passed ? "All subtasks passed." : "Verdict: " + verdictLabel(verdict) + ".");
		renderCodeReview(result, ioPanel, passed);
	}

	private static String verdictLabel(String verdict) {
		return switch (verdict.toUpperCase(Locale.ROOT)) {
			case "ACCEPTED" -> "Accepted";
			case "WRONG_ANSWER" -> "Wrong answer";
			case "TIME_LIMIT_EXCEEDED" -> "Time limit exceeded";
			case "MEMORY_LIMIT_EXCEEDED" -> "Memory limit exceeded";
			case "COMPILATION_ERROR" -> "Compilation error";
			case "RUNTIME_ERROR" -> "Runtime error";
			case "OUTPUT_LIMIT_EXCEEDED" -> "Output limit exceeded";
			default -> verdict.toLowerCase(Locale.ROOT).replace('_', ' ');
		};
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
