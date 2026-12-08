package org.xide.editor.ui.execution;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import org.xide.editor.service.EditorSource;
import org.xide.editor.ui.execution.actions.SubmitExecutionAction;
import org.xide.editor.ui.execution.actions.TestExecutionAction;

import io.simpleide.ui.io.IOPanel;

/**
 * One editor action that sends a request to the submit module and renders its response.
 * {@link TestExecutionAction} and {@link SubmitExecutionAction} are the supported
 * implementations.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public interface ExecutionAction {

	/**
	 * Server route that receives the request.
	 * @return the route
	 */
	String route();

	/**
	 * Builds the request payload.
	 * @param source current editor contents
	 * @param input complete console input; submit actions may ignore it
	 * @return the route payload
	 */
	Map<String, Object> request(EditorSource source, String input);

	/**
	 * Renders a successful response in the console.
	 * @param result response payload
	 * @param ioPanel console owned by the editor
	 */
	void render(JsonNode result, IOPanel ioPanel);

}
