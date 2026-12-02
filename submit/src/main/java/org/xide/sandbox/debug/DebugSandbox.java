package org.xide.sandbox.debug;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.language.debug.DebugRequest;
import org.xide.sandbox.SandboxPermissions;

import io.simpleide.api.Debugger;
import io.simpleide.api.LanguageServers;
import io.simpleide.dap.DapAdapter;
import io.simpleide.dap.JavaDebugBridge;
import io.simpleide.dap.DapManager;
import io.simpleide.dap.DapRegistry;
import io.simpleide.dap.DapSession;
import io.simpleide.language.io.Input;
import io.simpleide.language.io.Output;
import io.simpleide.language.config.LangPlatform;
import io.simpleide.lsp.client.LspClient;

/**
 * Runs one Debug Adapter Protocol session for the submit worker.
 *
 * <p>
 * The source is written to a private workspace, the adapter is started through the
 * SIMPLE-IDE {@link Debugger} API, and program output is streamed line by line until the
 * program terminates or the session timeout expires. The complete input is delivered once
 * and the debuggee standard input is closed afterwards, so the program observes EOF
 * exactly like a submission or a test.
 *
 * <p>
 * JavaScript, Python and Go use the standalone adapters from the SIMPLE-IDE registry.
 * Java uses the JDT language server through {@link LanguageServers} and
 * {@link Debugger#startJava}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugSandbox {

	private static final long INPUT_TIMEOUT_MS = 5_000;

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
		clearPendingInput();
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
			prepareInput(state.session, request.input(), state.events, state.requestId);
		}
		scheduleWatchdog(state);
	}

	private static void clearPendingInput() throws InterruptedException {
		Input input = Input.getInstance();
		while (input.get(0) != null) {
		}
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
				opened.set(start(language, source, breakpoints, stdinFile, listener));
			}
			catch (Throwable error) {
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
	 * Starts the standalone adapter or the JDT language server.
	 * @param language requested language
	 * @param source source file
	 * @param breakpoints requested breakpoints
	 * @param stdinFile input file for adapters that launch the debuggee internally
	 * @param listener adapter listener
	 * @return the started session
	 * @throws DapManager.DapUnavailableException when the adapter cannot start
	 */
	private DapSession start(Language language, Path source, List<Integer> breakpoints, Path stdinFile,
			DapSession.Listener listener) throws DapManager.DapUnavailableException {
		if (language == Language.JAVASCRIPT || language == Language.GO) {
			DapRegistry registry = DapRegistry.loadDefault();
			List<DapAdapter> adapters = registry.getAdapters().stream().map(adapter -> {
				if (language == Language.JAVASCRIPT && !"js-debug".equals(adapter.getId())
						|| language == Language.GO && !"delve".equals(adapter.getId())) {
					return adapter;
				}
				Map<String, Object> launchArguments = new HashMap<>(adapter.getLaunchArguments());
				if (language == Language.JAVASCRIPT) {
					launchArguments.put("console", "integratedTerminal");
				}
				else {
					launchArguments.put("stdinFrom", Objects.requireNonNull(stdinFile).toString());
				}
				return new DapAdapter(adapter.getId(), adapter.getName(), adapter.getVersion(), adapter.getLanguageId(),
						adapter.getCommand(), adapter.getArguments(), adapter.getDownloads(), adapter.getTransport(),
						launchArguments, adapter.getEnvironment());
			}).toList();
			return new DapManager(new DapRegistry(adapters), LangPlatform.getCurrentPlatform()).start(source,
					breakpoints, listener);
		}
		if (language != Language.JAVA) {
			return Debugger.start(source, breakpoints, listener);
		}
		try {
			LspClient client = LanguageServers.connect(source, null).get(60, TimeUnit.SECONDS);
			JavaDebugBridge.JavaDebugClient debugClient = client::executeCommand;
			int port = JavaDebugBridge.startDebugSession(debugClient);
			Map<String, Object> launchArguments = JavaDebugBridge.launchArguments(debugClient, source);
			launchArguments.put("console", "integratedTerminal");
			DapSession session = new DapSession(source, port, launchArguments, listener);
			session.start(breakpoints);
			return session;
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
			throw new DapManager.DapUnavailableException("Java language server startup was interrupted", error);
		}
		catch (IOException error) {
			throw new DapManager.DapUnavailableException("Java debug session startup failed: " + error.getMessage(),
					error);
		}
		catch (ExecutionException | TimeoutException | RuntimeException error) {
			throw new DapManager.DapUnavailableException(
					"Java debugging requires the JDT language server: " + error.getMessage(), error);
		}
	}

	/**
	 * Sends the complete input to the debuggee and closes its standard input.
	 * @param session debug session
	 * @param input complete input
	 * @param events event consumer
	 * @param requestId session id
	 */
	private void prepareInput(DapSession session, String input, Consumer<DebugEvent> events, String requestId) {
		String payload = input == null ? "" : input;
		boolean replaced = replaceInput(session, new DebugIdleInput());
		Thread thread = new Thread(() -> {
			Process debuggee = awaitDebuggee(session);
			if (debuggee == null) {
				fallbackInput(session, payload, replaced, events, requestId);
				return;
			}
			try (OutputStream stream = debuggee.getOutputStream()) {
				if (!payload.isEmpty()) {
					stream.write(payload.getBytes(StandardCharsets.UTF_8));
					stream.flush();
				}
			}
			catch (IOException error) {
				events.accept(DebugEvent.error(requestId, "Unable to send input: " + error.getMessage()));
			}
		}, "xide-debug-input");
		thread.setDaemon(true);
		thread.start();
	}

	/**
	 * Restores the shared input and reports that EOF cannot be delivered.
	 * @param session debug session
	 * @param payload complete input
	 * @param replaced whether the idle input was installed
	 * @param events event consumer
	 * @param requestId session id
	 */
	private static void fallbackInput(DapSession session, String payload, boolean replaced, Consumer<DebugEvent> events,
			String requestId) {
		if (replaced) {
			replaceInput(session, Input.getInstance());
		}
		for (String line : payload.split("\\R", -1)) {
			Input.getInstance().set(line);
		}
		events.accept(DebugEvent.error(requestId,
				"The debug adapter does not expose the debuggee process; stdin EOF cannot be delivered"));
	}

	/**
	 * Replaces the input handler of a SIMPLE-IDE debug session.
	 * @param session debug session
	 * @param input replacement input
	 * @return {@code true} when the field was replaced
	 */
	private static boolean replaceInput(DapSession session, Input input) {
		try {
			Field field = DapSession.class.getDeclaredField("input");
			field.setAccessible(true);
			field.set(session, input);
			return true;
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			return false;
		}
	}

	/**
	 * Waits for the adapter to expose the debuggee process.
	 * @param session debug session
	 * @return the live debuggee, or {@code null} when it is not exposed
	 */
	private static Process awaitDebuggee(DapSession session) {
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(INPUT_TIMEOUT_MS);
		while (System.nanoTime() < deadline) {
			Process debuggee = readDebuggee(session);
			if (debuggee != null && debuggee.isAlive()) {
				return debuggee;
			}
			try {
				CountDownLatch nextCheck = new CountDownLatch(1);
				nextCheck.await(50, TimeUnit.MILLISECONDS);
			}
			catch (InterruptedException error) {
				Thread.currentThread().interrupt();
				return null;
			}
		}
		return null;
	}

	/**
	 * Reads the debuggee process from a SIMPLE-IDE debug session.
	 * @param session debug session
	 * @return the process, or {@code null} when it is not exposed
	 */
	private static Process readDebuggee(DapSession session) {
		try {
			Field field = DapSession.class.getDeclaredField("debuggee");
			field.setAccessible(true);
			return (Process) field.get(session);
		}
		catch (ReflectiveOperationException | RuntimeException ignored) {
			return null;
		}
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
			return;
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
			return;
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
