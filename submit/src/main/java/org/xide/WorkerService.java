package org.xide;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Future;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.xide.config.SubmitConfig;
import org.xide.sandbox.time.ExecutionQueue;

/**
 * Process-wide worker runtime shared by every execution feature.
 *
 * <p>
 * The runtime owns the single FIFO execution queue, the connection probe and the status
 * report. Features register themselves through {@link WorkerFeature}; a feature never
 * reaches into another feature, it only calls {@link #submit(Callable)} or
 * {@link #enqueue(Callable)} here.
 *
 * <p>
 * Submit and test calls block until their turn finishes. Debug starts are enqueued and
 * return immediately, then stream events through {@link #sendEvent(String, Object)} until
 * the program terminates. Status reads atomic counters and never enters the queue.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class WorkerService implements AutoCloseable {

	private static final Logger LOGGER = Logger.getLogger(WorkerService.class.getName());

	private static volatile WorkerService instance;

	private final SubmitConfig config;

	private final ExecutionQueue queue;

	private final List<WorkerFeature> features = new CopyOnWriteArrayList<>();

	private volatile BiConsumer<String, Object> eventSink = (route, payload) -> {
	};

	private volatile BooleanSupplier connectionProbe = () -> true;

	private WorkerService(SubmitConfig config) {
		this.config = config;
		this.queue = new ExecutionQueue(config.queueCapacity());
	}

	/**
	 * Creates and installs the process-wide runtime.
	 * @param config worker configuration
	 * @return the installed runtime
	 */
	public static synchronized WorkerService create(SubmitConfig config) {
		if (instance != null) {
			instance.close();
		}
		instance = new WorkerService(config);
		return instance;
	}

	/**
	 * Returns the installed runtime.
	 * @return the runtime
	 * @throws IllegalStateException when the runtime was not created
	 */
	public static WorkerService getInstance() {
		WorkerService existing = instance;
		if (existing == null) {
			throw new IllegalStateException("Worker service is not initialized");
		}
		return existing;
	}

	/**
	 * Returns the worker configuration.
	 * @return the configuration
	 */
	public SubmitConfig config() {
		return config;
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
	 * Installs the sink used by features to push events to the main server.
	 * @param sink event sink
	 */
	public void setEventSink(BiConsumer<String, Object> sink) {
		if (sink != null) {
			this.eventSink = sink;
		}
	}

	/**
	 * Pushes a feature event to the main server.
	 * @param route destination route
	 * @param payload event payload
	 */
	public void sendEvent(String route, Object payload) {
		eventSink.accept(route, payload);
	}

	/**
	 * Registers a feature so it contributes status fields and receives close calls.
	 * @param feature feature to register
	 */
	public void registerFeature(WorkerFeature feature) {
		if (feature != null) {
			features.add(feature);
		}
	}

	/**
	 * Runs a task after every previously queued task and blocks until it finishes.
	 * @param task task to run
	 * @param <T> result type
	 * @return the task result
	 * @throws InterruptedException when the caller is interrupted while waiting
	 */
	public <T> T submit(Callable<T> task) throws InterruptedException {
		return queue.submit(task);
	}

	/**
	 * Enqueues a task without waiting for its result.
	 * @param task task to run
	 * @param <T> result type
	 * @return the pending result
	 * @throws InterruptedException when the caller is interrupted while waiting for a
	 * free queue slot
	 */
	public <T> Future<T> enqueue(Callable<T> task) throws InterruptedException {
		return queue.enqueue(task);
	}

	/**
	 * Returns a snapshot of the worker status, merged with every registered feature.
	 * @return the JSON-ready status payload
	 */
	public Map<String, Object> status() {
		Map<String, Object> status = new LinkedHashMap<>();
		status.put("connected", connectionProbe.getAsBoolean());
		status.put("waiting", queue.waiting());
		status.put("running", queue.running());
		status.put("capacity", config.queueCapacity());
		status.put("roles", config.roles());
		for (WorkerFeature feature : features) {
			Map<String, Object> extra = feature.status();
			if (extra != null) {
				status.putAll(extra);
			}
		}
		return Map.copyOf(status);
	}

	/**
	 * Closes every feature and stops the execution queue.
	 */
	@Override
	@SuppressWarnings("ConvertToTryWithResources")
	public void close() {
		for (WorkerFeature feature : features) {
			try {
				feature.close();
			}
			catch (RuntimeException ignored) {
				LOGGER.log(Level.FINER, "Failed to close feature: {0}", ignored.getMessage());
			}
		}
		features.clear();
		queue.close();
	}

}
