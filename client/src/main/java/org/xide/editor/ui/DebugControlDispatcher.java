package org.xide.editor.ui;

import java.awt.Container;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.swing.SwingUtilities;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.DebugCommandChannel;
import org.xide.editor.service.EditorExecutors;

/**
 * Sends debug toolbar commands and applies their asynchronous result to the toolbar and
 * console.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugControlDispatcher implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(DebugControlDispatcher.class);

	private final transient DebugCommandChannel commandChannel;

	private final transient DebugConsole debugConsole;

	private final transient DebugControls debugControls;

	private final transient Supplier<String> requestId;

	private final transient BooleanSupplier closed;

	private final transient ExecutorService executor = EditorExecutors.newSingleThread("xide-debug-control");

	private boolean stopping;

	public DebugControlDispatcher(Container controls, DebugCommandChannel commandChannel, DebugConsole debugConsole,
			Supplier<String> requestId, BooleanSupplier closed) {
		this.commandChannel = commandChannel;
		this.debugConsole = debugConsole;
		this.requestId = requestId;
		this.closed = closed;
		this.debugControls = new DebugControls(controls, this::send);
	}

	/**
	 * Sends one debug control command.
	 * @param action SIMPLE-IDE debug action
	 */
	public void send(String action) {
		String currentRequestId = requestId.get();
		if (currentRequestId == null || stopping || closed.getAsBoolean()) {
			return;
		}
		if ("stop".equals(action)) {
			stopping = true;
		}
		debugControls.setEnabled(false);
		try {
			executor.execute(() -> execute(currentRequestId, action));
		}
		catch (RejectedExecutionException error) {
			stopping = false;
			debugControls.setEnabled(true);
			debugConsole.appendError("The editor is closing; the debug command could not be sent.");
		}
	}

	/** Enables the controls once the remote session is running. */
	public void started() {
		debugControls.setEnabled(true);
	}

	/** Resets the controls after a session ends. */
	public void finish() {
		stopping = false;
		debugControls.setEnabled(false);
	}

	@Override
	public void close() {
		stopping = false;
		debugControls.setEnabled(false);
		executor.shutdownNow();
	}

	private void execute(String currentRequestId, String action) {
		try {
			JsonNode response = commandChannel.control(currentRequestId, action);
			if (response == null || !response.path("ok").asBoolean(false)) {
				throw new IllegalStateException(response == null ? "The debug control returned no response."
						: response.path("error").asText("The debug session did not accept the command."));
			}
			SwingUtilities.invokeLater(() -> {
				if (closed.getAsBoolean() || !currentRequestId.equals(requestId.get())) {
					return;
				}
				if (!"stop".equals(action)) {
					debugControls.setEnabled(true);
				}
				debugConsole.commandSent(action);
			});
		}
		catch (Exception error) {
			LOGGER.error("Remote debug control {} failed", action, error);
			SwingUtilities.invokeLater(() -> {
				if (!closed.getAsBoolean() && currentRequestId.equals(requestId.get())) {
					stopping = false;
					debugControls.setEnabled(true);
					debugConsole.appendError("Could not send debug command: " + EditorErrors.message(error));
				}
			});
		}
	}

}
