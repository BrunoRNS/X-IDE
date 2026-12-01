package org.xide;

import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.xide.config.SubmitConfig;
import org.xide.language.debug.DebugControl;
import org.xide.language.debug.DebugRequest;
import org.xide.language.debug.DebugRunner;
import org.xide.language.submit.SubmitRequest;
import org.xide.language.submit.SubmitResult;
import org.xide.language.submit.SubmitRunner;
import org.xide.language.test.TestRequest;
import org.xide.language.test.TestResult;
import org.xide.language.test.TestRunner;
import org.xide.sandbox.debug.DebugEvent;
import org.xide.sandbox.debug.DebugSessions;
import org.xide.sandbox.time.ExecutionQueue;

/**
 * Process-wide submit service that owns the single execution queue and the three
 * execution modes.
 *
 * <p>
 * Every request, including the status query, is placed on the same FIFO queue, so
 * submissions, tests and debug sessions never overlap. Submit and test calls block until
 * their turn finishes; a debug start is enqueued and returns immediately, then streams
 * events through the sink until the program terminates.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitService implements AutoCloseable {

	private static volatile SubmitService instance;

	private final SubmitConfig config;

	private final ExecutionQueue queue;

	private final SubmitRunner submitRunner;

	private final TestRunner testRunner;

	private final DebugRunner debugRunner;

	private final Consumer<DebugEvent> debugSink;

	private volatile BooleanSupplier connectionProbe = () -> true;

	private SubmitService(SubmitConfig config, Consumer<DebugEvent> debugSink) {
		this.config = config;
		this.queue = new ExecutionQueue(config.queueCapacity());
		this.submitRunner = new SubmitRunner(config);
		this.testRunner = new TestRunner(config);
		this.debugRunner = new DebugRunner(config);
		this.debugSink = debugSink;
	}

	/**
	 * Creates and installs the process-wide service.
	 * @param config worker configuration
	 * @param debugSink consumer that forwards debug events to the main server
	 * @return the installed service
	 */
	public static synchronized SubmitService create(SubmitConfig config, Consumer<DebugEvent> debugSink) {
		if (instance != null) {
			instance.close();
		}
		instance = new SubmitService(config, debugSink);
		return instance;
	}

	/**
	 * Returns the installed service.
	 * @return the service
	 * @throws IllegalStateException when the service was not created
	 */
	public static SubmitService getInstance() {
		SubmitService existing = instance;
		if (existing == null) {
			throw new IllegalStateException("Submit service is not initialized");
		}
		return existing;
	}

	/**
	 * Installs the probe that reports whether the main server link is open.
	 * @param probe connection probe
	 */
	public void setConnectionProbe(BooleanSupplier probe) {
		if (probe != null) {
			this.connectionProbe = probe;
		}
	}

	/**
	 * Runs a submission synchronously.
	 * @param request submission request
	 * @return the ordered result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public SubmitResult submit(SubmitRequest request) throws InterruptedException {
		return queue.submit(() -> submitRunner.run(request));
	}

	/**
	 * Runs a test synchronously.
	 * @param request test request
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public TestResult test(TestRequest request) throws InterruptedException {
		return queue.submit(() -> testRunner.run(request));
	}

	/**
	 * Enqueues a debug session. Events are delivered through the configured sink.
	 * @param request debug request
	 * @throws InterruptedException when the worker is interrupted while waiting for a
	 * queue slot
	 */
	public void debug(DebugRequest request) throws InterruptedException {
		queue.enqueue(() -> {
			debugRunner.run(request, debugSink);
			return null;
		});
	}

	/**
	 * Applies a control command to a running debug session.
	 * @param control control command
	 * @return {@code true} when the session existed and the action was applied
	 */
	public boolean control(DebugControl control) {
		return DebugSessions.getInstance().control(control);
	}

	/**
	 * Returns the worker status, placed on the same queue as every execution.
	 * @return the JSON-ready status payload
	 * @throws InterruptedException when the worker is interrupted while waiting
	 */
	public Map<String, Object> status() throws InterruptedException {
		return queue.submit(this::snapshot);
	}

	private Map<String, Object> snapshot() {
		return Map.of("connected", connectionProbe.getAsBoolean(), "waiting", queue.waiting(), "running",
				queue.running(), "capacity", config.queueCapacity(), "debugEnabled", config.debugEnabled());
	}

	/**
	 * Returns the worker configuration.
	 * @return the configuration
	 */
	public SubmitConfig config() {
		return config;
	}

	/**
	 * Number of requests waiting for the execution slot.
	 * @return the waiting count
	 */
	public int waiting() {
		return queue.waiting();
	}

	/**
	 * Number of requests currently executing.
	 * @return the running count
	 */
	public int running() {
		return queue.running();
	}

	/**
	 * Stops the execution queue and closes every debug session.
	 */
	@Override
	@SuppressWarnings("ConvertToTryWithResources")
	public void close() {
		DebugSessions.getInstance().closeAll();
		queue.close();
	}

}
