package org.xide.sandbox.debug;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Accumulates execution time only while the debuggee is running, so waiting at a
 * breakpoint never consumes the session budget.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugRunClock {

	private final AtomicLong accumulatedNanos = new AtomicLong();

	private final AtomicLong runningSince = new AtomicLong();

	private final AtomicBoolean finished = new AtomicBoolean();

	/**
	 * Starts the clock after a resume.
	 */
	public void start() {
		runningSince.compareAndSet(0, System.nanoTime());
	}

	/**
	 * Stops the clock at a breakpoint.
	 */
	public void stop() {
		long since = runningSince.getAndSet(0);
		if (since != 0) {
			accumulatedNanos.addAndGet(System.nanoTime() - since);
		}
	}

	/**
	 * Returns the elapsed execution time, including the current running segment.
	 * @return elapsed time in nanoseconds
	 */
	public long runningNanos() {
		long since = runningSince.get();
		return accumulatedNanos.get() + (since == 0 ? 0 : System.nanoTime() - since);
	}

	/**
	 * Stops the clock permanently.
	 */
	public void finish() {
		stop();
		finished.set(true);
	}

	/**
	 * Reports whether the debuggee terminated.
	 * @return {@code true} after {@link #finish()}
	 */
	public boolean finished() {
		return finished.get();
	}

}
