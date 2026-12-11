package org.xide.language.submit;

import java.util.List;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.sandbox.submit.SubmitSandbox;
import org.xide.sandbox.time.TimeLimit;

/**
 * Runs a {@code /submit} request: validates the subtask structure, resolves the language,
 * compiles once, runs every case of every subtask and returns the ordered result.
 *
 * <p>
 * An empty subtask list, or a subtask without cases, is rejected with an explicit error
 * instead of passing by accident.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitRunner {

	private final SubmitConfig config;

	private final SubmitSandbox sandbox;

	/**
	 * Creates a runner.
	 * @param config worker configuration
	 */
	public SubmitRunner(SubmitConfig config) {
		this.config = config;
		this.sandbox = new SubmitSandbox();
	}

	/**
	 * Runs every subtask of a submission.
	 * @param request submission request
	 * @return the ordered result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public SubmitResult run(SubmitRequest request) throws InterruptedException {
		validate(request);
		Language language = Language.resolve(request.language(), request.fileName());
		long languageDefaultTimeout = language.defaultExecutionTimeoutMs(config.defaultTimeoutMs());
		long defaultTimeout = TimeLimit.resolve(request.timeoutMs(), languageDefaultTimeout, config.maxTimeoutMs())
			.millis();
		long compileTimeout = TimeLimit.resolve(null, config.compileTimeoutMs(), config.maxTimeoutMs()).millis();
		int defaultMemory = request.memoryOrDefault(config.memoryMb());
		return sandbox.run(config, language, request.fileName(), request.code(), request.subtasks(), defaultTimeout,
				config.maxTimeoutMs(), defaultMemory, compileTimeout);
	}

	private static void validate(SubmitRequest request) {
		List<Subtask> subtasks = request.subtasks();
		if (subtasks.isEmpty()) {
			throw new IllegalArgumentException("A /submit request must contain at least one subtask");
		}
		for (int index = 0; index < subtasks.size(); index++) {
			if (!subtasks.get(index).hasCases()) {
				throw new IllegalArgumentException("Subtask " + index + " must contain at least one case");
			}
		}
	}

}
