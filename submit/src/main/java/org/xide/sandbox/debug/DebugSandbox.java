package org.xide.sandbox.debug;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.language.debug.DebugRequest;
import org.xide.sandbox.SandboxPermissions;
import org.xide.sandbox.debug.adapter.DebugAdapterStarter;
import org.xide.sandbox.debug.stdin.DebugStdin;

import io.simpleide.api.LanguageServers;
import io.simpleide.dap.DapManager;
import io.simpleide.dap.DapSession;
import io.simpleide.language.io.Output;

/**
 * Runs one Debug Adapter Protocol session for the submit worker.
 *
 * <p>
 * The source is written to a private workspace, the adapter is started through
 * SIMPLE-IDE, and program output is streamed line by line until the program terminates or
 * the session timeout expires. The complete input is delivered once and the debuggee
 * standard input is closed afterwards, so the program observes EOF exactly like a
 * submission or a test.
 *
 * <p>
 * JavaScript, Python and Go use the standalone adapters from the SIMPLE-IDE registry.
 * Java uses the JDT language server.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugSandbox {

	private static final Logger LOGGER = Logger.getLogger(DebugSandbox.class.getName());

	/**
	 * Upper bound for the adapter to initialize and launch the debuggee. An invalid
	 * program can make the adapter wait forever for a launch response, so the session
	 * must not depend on {@link Debugger#start} returning.
	 */
	private static final long STARTUP_TIMEOUT_MS = 30_000;

	/**
	 * Java starts through the JDT language server, which indexes the workspace before the
	 * first stop and takes considerably longer than a standalone adapter.
	 */
	private static final long JAVA_STARTUP_TIMEOUT_MS = 90_000;

	private final SubmitConfig config;

	private final ExecutorService starters = Executors.newCachedThreadPool(runnable -> {
		Thread thread = new Thread(runnable, "xide-debug-start");
		thread.setDaemon(true);
		return thread;
	});

	/**
	 * Creates a debug sandbox.
	 * @param config worker configuration
	 */
	public DebugSandbox(SubmitConfig config) {
		this.config = config;
	}

	/**
	 * Runs a debug session until the program ends or the timeout expires.
	 * @param request debug request
	 * @param sink event consumer
	 * @throws InterruptedException when the worker is interrupted
	 */
	public void run(DebugRequest request, Consumer<DebugEvent> sink) throws InterruptedException {
		RunState state = open(request, sink);
		if (state == null) {
			return;
		}
		try {
			start(state, request);
			state.terminated.await();
		}
		catch (IOException error) {
			state.events.accept(
					DebugEvent.error(state.requestId, "Unable to prepare the debug workspace: " + error.getMessage()));
		}
		finally {
			finish(state);
		}
	}

	/**
	 * Validates the request and creates the state owned by one run.
	 * @param request debug request
	 * @param sink event consumer
	 * @return the run state, or {@code null} after a terminal error was emitted
	 */
	private RunState open(DebugRequest request, Consumer<DebugEvent> sink) {
		String requestId = request.requestId() == null ? UUID.randomUUID().toString() : request.requestId();
		AtomicBoolean terminalSent = new AtomicBoolean();
		CountDownLatch terminated = new CountDownLatch(1);
		Consumer<DebugEvent> events = event -> {
			if (event.terminal()) {
				if (terminalSent.compareAndSet(false, true)) {
					sink.accept(event);
				}
				terminated.countDown();
			}
			else {
				sink.accept(event);
			}
		};
		if (!config.debugEnabled()) {
			events.accept(DebugEvent.error(requestId, "Debug sessions are disabled"));
			return null;
		}
		Language language;
		try {
			language = Language.resolve(request.language(), request.fileName());
		}
		catch (RuntimeException error) {
			events.accept(DebugEvent.error(requestId, error.getMessage()));
			return null;
		}
		if (!language.debuggable()) {
			events.accept(DebugEvent.error(requestId,
					"Debugging is not supported for " + language.displayName() + " by SIMPLE-IDE 1.1.0"));
			return null;
		}
		long timeout = Math.min(request.timeoutOrDefault(language.defaultDebugTimeoutMs()), config.debugTimeoutMs());
		long startupLimit = language == Language.JAVA ? JAVA_STARTUP_TIMEOUT_MS : STARTUP_TIMEOUT_MS;
		ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "xide-debug-timeout");
			thread.setDaemon(true);
			return thread;
		});
		return new RunState(requestId, events, terminated, language, timeout, Math.min(timeout, startupLimit),
				watchdog);
	}

	/**
	 * Prepares the workspace and starts the adapter for one run.
	 * @param state run state
	 * @param request debug request
	 * @throws IOException when the workspace cannot be prepared
	 * @throws InterruptedException when the worker is interrupted
	 */
	private void start(RunState state, DebugRequest request) throws IOException, InterruptedException {
		DebugStdin.clearPending();
		openWorkspace(state, request);
		state.outputListener = attachOutput(state);
		DapSession.Listener listener = createListener(state);
		state.clock.start();
		Path stdinFile = null;
		if (state.language == Language.GO) {
			stdinFile = state.workspace.resolve("stdin.txt");
			Files.writeString(stdinFile, request.input() == null ? "" : request.input(), StandardCharsets.UTF_8);
			SandboxPermissions.makeReadable(stdinFile);
		}
		state.session = awaitStart(state.language, state.source, request.breakpoints(), stdinFile, listener,
				state.startupTimeout, state.events, state.requestId);
		if (state.session == null) {
			return;
		}
		DebugSessions.getInstance().register(state.requestId, state.session, state.source);
		state.events.accept(DebugEvent.started(state.requestId));
		if (state.language != Language.GO) {
			DebugStdin.prepare(state.session, request.input(), state.events, state.requestId);
		}
		scheduleWatchdog(state);
	}

	/**
	 * Creates the private workspace and writes the source file.
	 * @param state run state
	 * @param request debug request
	 * @throws IOException when the workspace cannot be created
	 */
	private void openWorkspace(RunState state, DebugRequest request) throws IOException {
		state.workspace = config.workspaceRoot().resolve("debug-" + UUID.randomUUID());
		SandboxPermissions.prepareWorkspace(state.workspace);
		state.source = state.workspace.resolve(state.language.safeFileName(request.fileName()));
		Files.writeString(state.source, request.code() == null ? "" : request.code(), StandardCharsets.UTF_8);
		SandboxPermissions.makeReadable(state.source);
	}

	/**
	 * Subscribes to the SIMPLE-IDE output stream.
	 * @param state run state
	 * @return the listener that must be closed after the run
	 */
	private AutoCloseable attachOutput(RunState state) {
		return Output.getInstance().addListener(line -> {
			if (!isMarker(line.text())) {
				state.events.accept(DebugEvent.output(state.requestId, line.text()));
			}
		});
	}

	/**
	 * Creates the adapter listener that updates the run clock and forwards events.
	 * @param state run state
	 * @return the adapter listener
	 */
	private DapSession.Listener createListener(RunState state) {
		return new DapSession.Listener() {

			@Override
			public void onStopped(int threadId, String reason) {
				state.clock.stop();
				state.events.accept(DebugEvent.stopped(state.requestId, threadId, reason));
			}

			@Override
			public void onContinued() {
				state.clock.start();
				state.events.accept(DebugEvent.continued(state.requestId));
			}

			@Override
			public void onTerminated() {
				state.clock.finish();
				state.terminated.countDown();
				state.events.accept(DebugEvent.terminated(state.requestId));
			}

		};
	}

	/**
	 * Starts the watchdog that enforces the execution budget.
	 * @param state run state
	 */
	private void scheduleWatchdog(RunState state) {
		DapSession watched = state.session;
		state.watchTask = state.watchdog.scheduleAtFixedRate(() -> {
			if (!state.clock.finished() && state.clock.runningNanos() >= state.timeoutNanos
					&& state.timedOut.compareAndSet(false, true)) {
				state.events.accept(DebugEvent.timeout(state.requestId));
				try {
					watched.close();
				}
				catch (RuntimeException ignored) {
					return;
				}
				state.terminated.countDown();
			}
		}, 0, 50, TimeUnit.MILLISECONDS);
	}

	/**
	 * Releases every resource owned by one run.
	 * @param state run state
	 */
	private void finish(RunState state) {
		state.clock.finish();
		if (state.watchTask != null) {
			state.watchTask.cancel(false);
		}
		state.watchdog.shutdownNow();
		DebugSessions.getInstance().unregister(state.requestId);
		closeQuietly(state.outputListener);
		if (state.session != null) {
			state.session.close();
		}
		if (state.language == Language.JAVA && state.workspace != null) {
			disconnectLanguageServer(state.workspace);
		}
		SandboxPermissions.deleteRecursively(state.workspace);
	}

	/**
	 * Starts the adapter without letting a stuck launch block the session forever.
	 *
	 * <p>
	 * A program that fails to compile can leave the adapter waiting for a launch
	 * response, so {@link Debugger#start} never returns. The call therefore runs on a
	 * helper thread and the session emits a terminal {@code error} event when the startup
	 * budget is exhausted. If the adapter finishes starting later, the orphaned session
	 * is closed.
	 * @param language requested language
	 * @param source source file
	 * @param breakpoints requested breakpoints
	 * @param stdinFile input file for adapters that launch the debuggee internally
	 * @param listener adapter listener
	 * @param startupTimeout startup budget in milliseconds
	 * @param events event consumer
	 * @param requestId session id
	 * @return the started session, or {@code null} after a terminal error was emitted
	 * @throws InterruptedException when the worker is interrupted
	 */
	private DapSession awaitStart(Language language, Path source, List<Integer> breakpoints, Path stdinFile,
			DapSession.Listener listener, long startupTimeout, Consumer<DebugEvent> events, String requestId)
			throws InterruptedException {
		AtomicReference<DapSession> opened = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		starters.execute(() -> {
			try {
				opened.set(DebugAdapterStarter.start(language, source, breakpoints, stdinFile, listener));
			}
			catch (DapManager.DapUnavailableException error) {
				failure.set(error);
			}
			finally {
				done.countDown();
			}
		});
		boolean finished = done.await(startupTimeout, TimeUnit.MILLISECONDS);
		if (!finished) {
			startCleanup(done, opened);
			events.accept(DebugEvent.error(requestId,
					"The debug adapter did not start the program within "
							+ Math.max(1, TimeUnit.MILLISECONDS.toSeconds(startupTimeout))
							+ "s; check that the code compiles and runs"));
			return null;
		}
		Throwable error = failure.get();
		if (error != null) {
			String message = error instanceof DapManager.DapUnavailableException ? error.getMessage()
					: "Unable to start the debug adapter: " + error.getMessage();
			events.accept(DebugEvent.error(requestId, message));
			return null;
		}
		DapSession session = opened.get();
		if (session == null) {
			events.accept(DebugEvent.error(requestId, "The debug adapter did not provide a session"));
		}
		return session;
	}

	/**
	 * Closes a session that finished starting after the startup budget expired.
	 * @param done startup latch
	 * @param opened opened session holder
	 */
	private static void startCleanup(CountDownLatch done, AtomicReference<DapSession> opened) {
		Thread cleanup = new Thread(() -> {
			try {
				done.await();
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				return;
			}
			closeQuietly(opened.get());
		}, "xide-debug-start-cleanup");
		cleanup.setDaemon(true);
		cleanup.start();
	}

	/**
	 * Reports whether an output line is a SIMPLE-IDE marker instead of program output.
	 * @param text output line
	 * @return {@code true} for a marker
	 */
	private static boolean isMarker(String text) {
		return Output.WAITING_FOR_STDIN.equals(text) || Output.INITIALIZED.equals(text) || Output.FINISHED.equals(text);
	}

	/**
	 * Disconnects the shared JDT language server that owns a Java session.
	 * @param source source file
	 */
	private static void disconnectLanguageServer(Path source) {
		try {
			LanguageServers.disconnect(source);
		}
		catch (RuntimeException ignored) {
			LOGGER.log(Level.FINER, "Failed to disconnect language server: {0}", ignored.getMessage());
		}
	}

	/**
	 * Closes a resource without propagating failures.
	 * @param closeable resource to close, may be {@code null}
	 */
	private static void closeQuietly(AutoCloseable closeable) {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		}
		catch (Exception ignored) {
			LOGGER.log(Level.FINER, "Failed to close resource: {0}", ignored.getMessage());
		}
	}

	/**
	 * State owned by one debug run.
	 *
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	private static final class RunState {

		private final String requestId;

		private final Consumer<DebugEvent> events;

		private final CountDownLatch terminated;

		private final Language language;

		private final long timeoutNanos;

		private final long startupTimeout;

		private final ScheduledExecutorService watchdog;

		private final DebugRunClock clock = new DebugRunClock();

		private final AtomicBoolean timedOut = new AtomicBoolean();

		private Path workspace;

		private Path source;

		private AutoCloseable outputListener;

		private DapSession session;

		private ScheduledFuture<?> watchTask;

		private RunState(String requestId, Consumer<DebugEvent> events, CountDownLatch terminated, Language language,
				long timeoutMs, long startupTimeout, ScheduledExecutorService watchdog) {
			this.requestId = requestId;
			this.events = events;
			this.terminated = terminated;
			this.language = language;
			this.timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs);
			this.startupTimeout = startupTimeout;
			this.watchdog = watchdog;
		}

	}

}
