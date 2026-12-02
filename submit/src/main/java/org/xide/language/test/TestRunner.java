package org.xide.language.test;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.sandbox.test.TestSandbox;
import org.xide.sandbox.time.TimeLimit;

/**
 * Runs a {@code /test} request: resolves the language, compiles and runs the program once
 * and returns the structured {@link TestResult}.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class TestRunner {

	private final SubmitConfig config;

	private final TestSandbox sandbox;

	/**
	 * Creates a runner.
	 * @param config worker configuration
	 */
	public TestRunner(SubmitConfig config) {
		this.config = config;
		this.sandbox = new TestSandbox();
	}

	/**
	 * Runs the program.
	 * @param request test request
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public TestResult run(TestRequest request) throws InterruptedException {
		Language language = Language.resolve(request.language(), request.fileName());
		long defaultTimeout = language.defaultExecutionTimeoutMs(config.defaultTimeoutMs());
		long timeout = TimeLimit.resolve(request.timeoutMs(), defaultTimeout, config.maxTimeoutMs()).millis();
		long compileTimeout = TimeLimit.resolve(null, config.compileTimeoutMs(), config.maxTimeoutMs()).millis();
		int memoryMb = request.memoryOrDefault(config.memoryMb());
		return sandbox.run(config, language, request.fileName(), request.code(), request.input(), timeout,
				compileTimeout, memoryMb);
	}

}
