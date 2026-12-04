package org.xide.sandbox.time;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Single-threaded FIFO execution queue.
 *
 * <p>
 * Every submission, test, debug start and status request is placed on this queue, so
 * sandboxed processes never overlap. Callers block on {@link #submit(Callable)} until
 * their turn finishes, which keeps the WebSocket request synchronous as required. The
 * queue is bounded: when it is full, callers wait for a free slot instead of growing
 * memory without limit.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class ExecutionQueue implements AutoCloseable {

	private final ExecutorService executor;

	private final Semaphore capacity;

	private final AtomicInteger waiting = new AtomicInteger();

	private final AtomicInteger running = new AtomicInteger();

	/**
	 * Creates a queue.
	 * @param capacity maximum number of queued or running tasks
	 */
	public ExecutionQueue(int capacity) {
		int effectiveCapacity = Math.max(1, capacity);
		this.capacity = new Semaphore(effectiveCapacity, true);
		this.executor = Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "xide-submit-execution");
			thread.setDaemon(false);
			return thread;
		});
	}

	/**
	 * Runs a task after every previously queued task and blocks until it finishes.
	 * @param task task to run
	 * @param <T> result type
	 * @return the task result
	 * @throws InterruptedException when the caller is interrupted while waiting
	 */
	public <T> T submit(Callable<T> task) throws InterruptedException {
		Future<T> future = enqueue(task);
		try {
			return future.get();
		}
		catch (ExecutionException error) {
			Throwable c = error.getCause();
			Throwable cause = c == null ? error : c;
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			throw new IllegalStateException("Execution failed", cause);
		}
	}

	/**
	 * Enqueues a task without waiting for its result. The caller receives a future that
	 * completes when the task finishes.
	 * @param task task to run
	 * @param <T> result type
	 * @return the pending result
	 * @throws InterruptedException when the caller is interrupted while waiting for a
	 * free queue slot
	 */
	public <T> Future<T> enqueue(Callable<T> task) throws InterruptedException {
		capacity.acquire();
		waiting.incrementAndGet();
		try {
			return executor.submit(() -> {
				waiting.decrementAndGet();
				running.incrementAndGet();
				try {
					return task.call();
				}
				finally {
					running.decrementAndGet();
					capacity.release();
				}
			});
		}
		catch (RuntimeException error) {
			waiting.decrementAndGet();
			capacity.release();
			throw error;
		}
	}

	/**
	 * Number of tasks waiting for the executor.
	 * @return the waiting count
	 */
	public int waiting() {
		return waiting.get();
	}

	/**
	 * Number of tasks currently running.
	 * @return the running count
	 */
	public int running() {
		return running.get();
	}

	/**
	 * Stops the queue, waiting briefly for the running task.
	 */
	@Override
	public void close() {
		executor.shutdownNow();
		try {
			executor.awaitTermination(5, TimeUnit.SECONDS);
		}
		catch (InterruptedException error) {
			Thread.currentThread().interrupt();
		}
	}

}
