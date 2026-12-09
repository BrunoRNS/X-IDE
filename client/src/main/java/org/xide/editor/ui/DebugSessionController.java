package org.xide.editor.ui;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

import javax.swing.SwingUtilities;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xide.editor.service.DebugCommandChannel;
import org.xide.editor.service.DebugEvent;
import org.xide.editor.service.DebugEventStream;
import org.xide.editor.service.DebugSessionLauncher;
import org.xide.editor.service.DebugSessionLauncher.Cancelled;
import org.xide.editor.service.DebugSessionLauncher.Failed;
import org.xide.editor.service.DebugSessionLauncher.Started;
import org.xide.editor.service.EditorExecutors;
import org.xide.editor.service.EditorSource;
import org.xide.editor.service.EditorTransport;
import org.xide.editor.service.ExecutionRequestFactory;

import io.simpleide.ui.io.IOPanel;

/**
 * Owns the lifecycle of one remote SIMPLE-IDE debug session: start, cancellation and
 * shutdown.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugSessionController implements AutoCloseable {

	private static final Logger LOGGER = LoggerFactory.getLogger(DebugSessionController.class);

	private final transient Runnable stateListener;

	private final transient DebugConsole debugConsole;

	private final transient DebugControlDispatcher controlDispatcher;

	private final transient DebugCommandChannel commandChannel;

	private final transient DebugEventStream eventStream;

	private final transient DebugSessionLauncher launcher;

	private final transient ExecutorService launchExecutor = EditorExecutors.newSingleThread("xide-debug-start");

	private volatile long debugGeneration;

	private volatile String debugRequestId;

	private volatile boolean debugStarting;

	private volatile boolean debugCancelRequested;

	private volatile boolean closed;

	public DebugSessionController(EditorTransport transport, IOPanel ioPanel, Runnable stateListener) {
		this.stateListener = stateListener;
		this.debugConsole = new DebugConsole(ioPanel);
		this.commandChannel = new DebugCommandChannel(transport);
		this.controlDispatcher = new DebugControlDispatcher(ioPanel.getDebugControls(), commandChannel, debugConsole,
				() -> debugRequestId, () -> closed);
		this.launcher = new DebugSessionLauncher(transport, commandChannel, () -> debugGeneration, () -> closed,
				() -> debugCancelRequested);
		this.eventStream = new DebugEventStream(transport, () -> debugGeneration, () -> closed,
				(event, generation) -> SwingUtilities.invokeLater(() -> handleDebugEvent(event, generation)),
				(error, generation) -> SwingUtilities.invokeLater(() -> {
					if (!closed && generation == debugGeneration) {
						debugConsole.appendError("Received an invalid debug event: " + EditorErrors.message(error));
					}
				}));
	}

	/**
	 * Starts a remote debug session for the given snapshot.
	 * @param source current editor contents
	 * @param breakpoints one-based breakpoint lines
	 * @param input standard input for the session
	 */
	public void start(EditorSource source, List<Integer> breakpoints, String input) {
		final Map<String, Object> request;
		try {
			request = ExecutionRequestFactory.debug(source.path(), source.code(), input, breakpoints);
		}
		catch (IllegalArgumentException error) {
			debugConsole.appendError(error.getMessage());
			return;
		}
		if (closed || isActive()) {
			return;
		}

		long generation = ++debugGeneration;
		debugStarting = true;
		debugCancelRequested = false;
		stateListener.run();
		debugConsole.beginSession();
		try {
			launchExecutor.execute(() -> launchRemoteDebugger(request, generation));
		}
		catch (RejectedExecutionException error) {
			debugStarting = false;
			debugConsole.finishMode();
			stateListener.run();
			debugConsole.appendError("The editor is closing; debugging could not be started.");
		}
	}

	/**
	 * Whether a debug session is starting or running.
	 * @return the debug activity state
	 */
	public boolean isActive() {
		return debugStarting || debugRequestId != null;
	}

	/** Stops the active session, or cancels one that is still starting. */
	public void stop() {
		String requestId = debugRequestId;
		if (requestId == null) {
			if (debugStarting) {
				debugCancelRequested = true;
				return;
			}
			debugGeneration++;
			debugStarting = false;
			debugCancelRequested = false;
			debugConsole.finishMode();
			stateListener.run();
			return;
		}
		controlDispatcher.send("stop");
	}

	@Override
	@SuppressWarnings("ConvertToTryWithResources")
	public void close() {
		if (closed) {
			return;
		}
		String requestId = debugRequestId;
		if (requestId != null) {
			commandChannel.stop(requestId, "Could not stop the remote debug session while closing the editor");
		}
		closed = true;
		debugGeneration++;
		eventStream.close();
		launchExecutor.shutdownNow();
		controlDispatcher.close();
		debugConsole.finishMode();
	}

	private void launchRemoteDebugger(Map<String, Object> request, long generation) {
		DebugSessionLauncher.Result result = launcher.launch(request, generation);
		if (result instanceof Failed failed) {
			LOGGER.error("Remote debug session failed to start", failed.error());
		}
		SwingUtilities.invokeLater(() -> applyLaunchResult(result, generation));
	}

	private void applyLaunchResult(DebugSessionLauncher.Result result, long generation) {
		if (result instanceof Started started) {
			applyStarted(started.requestId(), generation);
		}
		else if (result instanceof Cancelled) {
			finishCancelledStart(generation);
		}
		else if (result instanceof Failed failed) {
			applyFailed(failed, generation);
		}
	}

	private void applyStarted(String requestId, long generation) {
		if (closed || generation != debugGeneration) {
			stopStaleDebugSession(requestId);
			return;
		}
		if (debugCancelRequested) {
			stopStaleDebugSession(requestId);
			finishCancelledStart(generation);
			return;
		}
		debugStarting = false;
		debugCancelRequested = false;
		debugRequestId = requestId;
		debugConsole.sessionStarted();
		controlDispatcher.started();
		stateListener.run();
		eventStream.start(requestId, generation);
	}

	private void applyFailed(Failed failed, long generation) {
		if (closed || generation != debugGeneration) {
			return;
		}
		debugStarting = false;
		debugCancelRequested = false;
		debugConsole.finishMode();
		if (!failed.cancelled()) {
			debugConsole.appendError("Could not start remote debugging: " + EditorErrors.message(failed.error()));
		}
		stateListener.run();
	}

	private void finishCancelledStart(long generation) {
		if (!closed && generation == debugGeneration) {
			debugStarting = false;
			debugCancelRequested = false;
			debugConsole.finishMode();
			stateListener.run();
		}
	}

	private void stopStaleDebugSession(String requestId) {
		commandChannel.stop(requestId, "Could not stop a stale remote debug session");
	}

	private void handleDebugEvent(DebugEvent event, long generation) {
		if (closed || generation != debugGeneration || !event.requestId().equals(debugRequestId)) {
			return;
		}
		if (debugConsole.renderEvent(event)) {
			finishDebugSession("Debug session ended.");
		}
	}

	private void finishDebugSession(String message) {
		debugRequestId = null;
		debugStarting = false;
		debugCancelRequested = false;
		controlDispatcher.finish();
		debugConsole.finishMode();
		debugConsole.appendDebug(message);
		stateListener.run();
	}

}
