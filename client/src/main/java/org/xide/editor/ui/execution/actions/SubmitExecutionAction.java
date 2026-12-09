package org.xide.editor.ui.execution.actions;

import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.ExecutionRequestFactory;
import org.xide.editor.ui.execution.ExecutionAction;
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
	}

}
