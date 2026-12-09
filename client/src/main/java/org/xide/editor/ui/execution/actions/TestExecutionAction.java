package org.xide.editor.ui.execution.actions;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.ExecutionRequestFactory;
import org.xide.editor.ui.execution.ExecutionAction;

import io.simpleide.language.io.OutputType;
import io.simpleide.ui.io.IOPanel;

/**
 * Runs the open source against the complete console input and prints the program output.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class TestExecutionAction implements ExecutionAction {

	@Override
	public String route() {
		return "/test";
	}

	@Override
	public Map<String, Object> request(EditorSource source, String input) {
		return ExecutionRequestFactory.test(source.path(), source.code(), input);
	}

	@Override
	public void render(JsonNode result, IOPanel ioPanel) {
		String output = result.path("output").asText("");
		if (!output.isEmpty()) {
			ioPanel.appendLine(OutputType.OUTPUT, output);
		}
		if (result.path("compileError").asBoolean(false)) {
			ioPanel.appendLine(OutputType.ERROR, "Compilation failed.");
		}
		if (result.path("timeout").asBoolean(false)) {
			ioPanel.appendLine(OutputType.ERROR, "Execution timed out.");
		}
		if (result.hasNonNull("time")) {
			ioPanel.appendLine(OutputType.DEBUG, "Execution time: " + result.path("time").asText() + " seconds.");
		}
		if (output.isEmpty() && !result.path("compileError").asBoolean(false)
				&& !result.path("timeout").asBoolean(false)) {
			ioPanel.appendLine(OutputType.DEBUG, "No output.");
		}
	}

}
