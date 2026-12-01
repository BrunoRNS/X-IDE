package org.xide.language.debug;

import java.util.function.Consumer;

import org.xide.config.SubmitConfig;
import org.xide.sandbox.debug.DebugEvent;
import org.xide.sandbox.debug.DebugSandbox;

/**
 * Runs a {@code /debug} request: resolves the language and delegates the Debug Adapter
 * Protocol session to {@link DebugSandbox}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class DebugRunner {

	private final SubmitConfig config;

	private final DebugSandbox sandbox;

	/**
	 * Creates a runner.
	 * @param config worker configuration
	 */
	public DebugRunner(SubmitConfig config) {
		this.config = config;
		this.sandbox = new DebugSandbox(config);
	}

	/**
	 * Runs a debug session until the program terminates or the timeout expires.
	 * @param request debug request
	 * @param sink event consumer that forwards state and output to the main server
	 * @throws InterruptedException when the worker is interrupted
	 */
	public void run(DebugRequest request, Consumer<DebugEvent> sink) throws InterruptedException {
		sandbox.run(request, sink);
	}

	public SubmitConfig getConfig() {
		return this.config;
	}

}
