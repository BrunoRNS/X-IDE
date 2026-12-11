package org.xide.sandbox.debug;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import io.simpleide.language.io.Input;

/**
 * Input that never delivers a line, so SIMPLE-IDE's stdin forwarder does not compete with
 * the direct write used to deliver the complete input followed by EOF.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugIdleInput extends Input {

	/**
	 * Creates an input that always waits for the requested interval.
	 */
	public DebugIdleInput() {
	}

	/**
	 * Waits for the requested interval without returning a line.
	 * @param waitSeconds maximum wait in seconds
	 * @return always {@code null}
	 * @throws InterruptedException when the thread is interrupted
	 */
	@Override
	public String get(long waitSeconds) throws InterruptedException {
		CountDownLatch idle = new CountDownLatch(1);
		idle.await(Math.min(1_000, Math.max(1, waitSeconds) * 1_000), TimeUnit.MILLISECONDS);
		return null;
	}

}
