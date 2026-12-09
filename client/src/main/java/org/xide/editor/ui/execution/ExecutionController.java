package org.xide.editor.ui.execution;

import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.swing.SwingUtilities;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.transport.EditorExecutors;
import org.xide.editor.service.transport.EditorTransport;
import org.xide.editor.ui.EditorErrors;

import io.simpleide.language.io.OutputType;
import io.simpleide.ui.io.IOPanel;

/**
 * Sends test and submit actions through the editor transport, keeps their busy state and
 * reports responses in the console.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ExecutionController implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(ExecutionController.class);

	private static final long RESPONSE_TIMEOUT_MINUTES = 5;

	private final transient EditorTransport transport;

	private final transient ExecutorService executor = EditorExecutors.newSingleThread("xide-editor-execution");

	private final transient IOPanel ioPanel;

	private final transient BooleanSupplier externalBusy;

	private final transient Runnable stateListener;

	private boolean executionBusy;

	private volatile boolean closed;

	public ExecutionController(EditorTransport transport, IOPanel ioPanel, BooleanSupplier externalBusy,
			Runnable stateListener) {
		this.transport = transport;
		this.ioPanel = ioPanel;
		this.externalBusy = externalBusy;
		this.stateListener = stateListener;
	}

	/**
	 * Starts an execution action unless another editor activity is running.
	 * @param action test or submit action
	 * @param source current editor contents
	 * @param input complete console input for the request
	 */
	public void execute(ExecutionAction action, EditorSource source, String input) {
		final Map<String, Object> request;
		try {
			request = action.request(source, input);
		}
		catch (IllegalArgumentException | IllegalStateException error) {
			appendError(error.getMessage());
			return;
		}
		if (executionBusy || closed || externalBusy.getAsBoolean()) {
			return;
		}
		executionBusy = true;
		stateListener.run();
		ioPanel.clearOutput();
		ioPanel.appendLine(OutputType.DEBUG, "Sending " + action.route() + " request...");
		try {
			executor.execute(() -> send(action, request));
		}
		catch (RejectedExecutionException error) {
			executionBusy = false;
			stateListener.run();
			appendError("The editor is closing; execution could not be started.");
		}
	}

	/**
	 * Whether a test or submit request is in flight.
	 * @return the execution busy state
	 */
	public boolean isBusy() {
		return executionBusy;
	}

	@Override
	public void close() {
		closed = true;
		executor.shutdownNow();
	}

	private void send(ExecutionAction action, Map<String, Object> request) {
		try {
			JsonNode payload = transport.request(action.route(), request,
					TimeUnit.MINUTES.toSeconds(RESPONSE_TIMEOUT_MINUTES));
			if (payload == null || payload.isNull()) {
				throw new IllegalStateException("The server returned an empty " + action.route() + " response.");
			}
			if (payload.has("error")) {
				throw new IllegalStateException(payload.path("error").asText("Execution request failed."));
			}
			SwingUtilities.invokeLater(() -> {
				if (closed) {
					return;
				}
				executionBusy = false;
				stateListener.run();
				action.render(payload, ioPanel);
			});
		}
		catch (Exception error) {
			LOGGER.error("Execution request {} failed", action.route(), error);
			SwingUtilities.invokeLater(() -> {
				if (closed) {
					return;
				}
				executionBusy = false;
				stateListener.run();
				appendError(EditorErrors.message(error));
			});
		}
	}

	private void appendError(String message) {
		if (message != null && !message.isBlank()) {
			ioPanel.appendLine(OutputType.ERROR, message);
		}
	}

}
