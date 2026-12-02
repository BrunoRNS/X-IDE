package org.xide.sandbox.debug;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.language.debug.DebugRequest;
import org.xide.sandbox.SandboxPermissions;

import io.simpleide.api.Debugger;
import io.simpleide.api.LanguageServers;
import io.simpleide.dap.DapManager;
import io.simpleide.dap.DapSession;
import io.simpleide.language.io.Input;
import io.simpleide.language.io.Output;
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
			return;
		}
		Language language;
		try {
			language = Language.resolve(request.language(), request.fileName());
		}
		catch (RuntimeException error) {
			events.accept(DebugEvent.error(requestId, error.getMessage()));
			return;
		}
		if (!language.debuggable()) {
			events.accept(DebugEvent.error(requestId,
					"Debugging is not supported for " + language.displayName() + " by SIMPLE-IDE 1.1.0"));
			return;
		}

		Path workspace = null;
		AutoCloseable outputListener = null;
		DapSession session = null;
		RunClock clock = new RunClock();
		AtomicBoolean timedOut = new AtomicBoolean();
		long timeout = Math.min(request.timeoutOrDefault(config.debugTimeoutMs()), config.debugTimeoutMs());
		long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeout);
		long startupLimit = language == Language.JAVA ? JAVA_STARTUP_TIMEOUT_MS : STARTUP_TIMEOUT_MS;
		long startupTimeout = Math.min(timeout, startupLimit);
		ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(runnable -> {
			Thread thread = new Thread(runnable, "xide-debug-timeout");
			thread.setDaemon(true);
			return thread;
		});
		ScheduledFuture<?> watchTask = null;
		try {
			workspace = config.workspaceRoot().resolve("debug-" + UUID.randomUUID());
			SandboxPermissions.prepareWorkspace(workspace);
			Path source = workspace.resolve(language.safeFileName(request.fileName()));
			Files.writeString(source, request.code() == null ? "" : request.code(), StandardCharsets.UTF_8);
			SandboxPermissions.makeReadable(source);

			outputListener = Output.getInstance().addListener(line -> {
				if (!isMarker(line.text())) {
					events.accept(DebugEvent.output(requestId, line.text()));
				}
			});

			DapSession.Listener listener = new DapSession.Listener() {
				@Override
				public void onStopped(int threadId, String reason) {
					clock.stop();
					events.accept(DebugEvent.stopped(requestId, threadId, reason));
				}

				@Override
				public void onContinued() {
					clock.start();
					events.accept(DebugEvent.continued(requestId));
				}

				@Override
				public void onTerminated() {
					clock.finish();
					terminated.countDown();
					events.accept(DebugEvent.terminated(requestId));
				}
			};

			clock.start();
			session = awaitStart(language, source, request.breakpoints(), listener, startupTimeout, events, requestId);
			if (session == null) {
				return;
			}
			DebugSessions.getInstance().register(requestId, session, source);
			events.accept(DebugEvent.started(requestId));
			prepareInput(session, request.input(), events, requestId);
			DapSession watched = session;
			watchTask = watchdog.scheduleAtFixedRate(() -> {
				if (!clock.finished() && clock.runningNanos() >= timeoutNanos && timedOut.compareAndSet(false, true)) {
					events.accept(DebugEvent.timeout(requestId));
					try {
						watched.close();
					}
					catch (RuntimeException ignored) {
						// The adapter may already be stopping.
					}
					terminated.countDown();
				}
			}, 0, 50, TimeUnit.MILLISECONDS);
			terminated.await();
		}
		catch (IOException error) {
			events.accept(DebugEvent.error(requestId, "Unable to prepare the debug workspace: " + error.getMessage()));
		}
		finally {
			clock.finish();
			if (watchTask != null) {
				watchTask.cancel(false);
			}
			watchdog.shutdownNow();
			DebugSessions.getInstance().unregister(requestId);
			closeQuietly(outputListener);
			if (session != null) {
				session.close();
			}
			if (language == Language.JAVA && workspace != null) {
				disconnectLanguageServer(workspace);
			}
			SandboxPermissions.deleteRecursively(workspace);
		}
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
	 */
	private DapSession awaitStart(Language language, Path source, List<Integer> breakpoints,
			DapSession.Listener listener, long startupTimeout, Consumer<DebugEvent> events, String requestId)
			throws InterruptedException {
		AtomicReference<DapSession> opened = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountDownLatch done = new CountDownLatch(1);
		starters.execute(() -> {
			try {
				opened.set(start(language, source, breakpoints, listener));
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

	private DapSession start(Language language, Path source, List<Integer> breakpoints, DapSession.Listener listener)
			throws DapManager.DapUnavailableException {
		if (language != Language.JAVA) {
			return Debugger.start(source, breakpoints, listener);
		}
		try {
			LspClient client = LanguageServers.connect(source, null).get(60, TimeUnit.SECONDS);
			return Debugger.startJava(source, client, breakpoints, listener);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
			throw new DapManager.DapUnavailableException("Java language server startup was interrupted", error);
		}
		catch (ExecutionException | TimeoutException | RuntimeException error) {
			throw new DapManager.DapUnavailableException(
					"Java debugging requires the JDT language server: " + error.getMessage(), error);
		}
	}

	private void prepareInput(DapSession session, String input, Consumer<DebugEvent> events, String requestId) {
		String payload = input == null ? "" : input;
		boolean replaced = replaceInput(session, new IdleInput());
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

	private static boolean isMarker(String text) {
		return Output.WAITING_FOR_STDIN.equals(text) || Output.INITIALIZED.equals(text) || Output.FINISHED.equals(text);
	}

	private static void disconnectLanguageServer(Path source) {
		try {
			LanguageServers.disconnect(source);
		}
		catch (RuntimeException ignored) {
			// The shared language server may already be stopping.
		}
	}

	private static void closeQuietly(AutoCloseable closeable) {
		if (closeable == null) {
			return;
		}
		try {
			closeable.close();
		}
		catch (Exception ignored) {
			// The listener is best effort.
		}
	}

	/**
	 * Accumulates execution time only while the debuggee is running, so waiting at a
	 * breakpoint never consumes the session budget.
	 *
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	private static final class RunClock {

		private final AtomicLong accumulatedNanos = new AtomicLong();

		private final AtomicLong runningSince = new AtomicLong();

		private final AtomicBoolean finished = new AtomicBoolean();

		void start() {
			runningSince.compareAndSet(0, System.nanoTime());
		}

		void stop() {
			long since = runningSince.getAndSet(0);
			if (since != 0) {
				accumulatedNanos.addAndGet(System.nanoTime() - since);
			}
		}

		long runningNanos() {
			long since = runningSince.get();
			return accumulatedNanos.get() + (since == 0 ? 0 : System.nanoTime() - since);
		}

		void finish() {
			stop();
			finished.set(true);
		}

		boolean finished() {
			return finished.get();
		}

	}

	/**
	 * Input that never delivers a line, so SIMPLE-IDE's stdin forwarder does not compete
	 * with the direct write used to deliver the complete input followed by EOF.
	 *
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	private static final class IdleInput extends Input {

		@Override
		public String get(long waitSeconds) throws InterruptedException {
			CountDownLatch idle = new CountDownLatch(1);
			idle.await(Math.min(1_000, Math.max(1, waitSeconds) * 1_000), TimeUnit.MILLISECONDS);
			return null;
		}

	}

}
