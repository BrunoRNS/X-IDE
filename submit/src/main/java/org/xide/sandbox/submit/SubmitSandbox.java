package org.xide.sandbox.submit;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.language.submit.SubmitResult;
import org.xide.language.submit.SubmissionVerdict;
import org.xide.language.submit.Subtask;
import org.xide.language.submit.SubtaskResult;
import org.xide.language.submit.TestCase;
import org.xide.sandbox.ProcessOutcome;
import org.xide.sandbox.SandboxedProgram;

/**
 * Low-level submit execution: compiles a program once, runs every case of every subtask
 * and compares each output with the expected text.
 *
 * <p>
 * The program is compiled with the largest memory limit requested by any subtask, so a
 * larger subtask never fails because of a smaller one. Each case runs in a new process
 * and a subtask passes only when all of its cases pass. Compilation failures fail every
 * subtask because no run can succeed.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class SubmitSandbox {

	private final ProgramFactory programFactory;

	/**
	 * Creates a submit executor using the production SIMPLE-IDE sandbox.
	 */
	public SubmitSandbox() {
		this(SubmitSandbox::createProgram);
	}

	SubmitSandbox(ProgramFactory programFactory) {
		this.programFactory = Objects.requireNonNull(programFactory, "programFactory");
	}

	/**
	 * Runs a batch of subtasks.
	 * @param config worker configuration
	 * @param language resolved language
	 * @param fileName source file name
	 * @param code source code
	 * @param subtasks subtasks run in order
	 * @param defaultTimeout request-wide timeout in milliseconds
	 * @param maxTimeout configured maximum timeout in milliseconds
	 * @param defaultMemory request-wide memory limit in megabytes
	 * @param compileTimeout timeout for the compilation step
	 * @return the ordered result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public SubmitResult run(SubmitConfig config, Language language, String fileName, String code,
			List<Subtask> subtasks, long defaultTimeout, long maxTimeout, int defaultMemory, long compileTimeout)
			throws InterruptedException {
		if (subtasks.isEmpty()) {
			return SubmitResult.of(List.of());
		}
		int compileMemory = subtasks.stream()
			.mapToInt(subtask -> subtask.memoryOrDefault(defaultMemory))
			.max()
			.orElse(defaultMemory);
		try (Program program = programFactory.create(config, language, fileName, code, compileMemory)) {
			ProcessOutcome compiled = program.compile(compileTimeout);
			if (!compiled.succeeded()) {
				return SubmitResult.compilationFailure(subtasks.size(), diagnostic(compiled.output()));
			}
			List<SubtaskResult> results = new ArrayList<>(subtasks.size());
			for (Subtask subtask : subtasks) {
				results.add(runSubtask(program, subtask, defaultTimeout, maxTimeout, defaultMemory));
			}
			return SubmitResult.ofResults(results);
		}
	}

	private static SubtaskResult runSubtask(Program program, Subtask subtask, long defaultTimeout, long maxTimeout,
			int defaultMemory) throws InterruptedException {
		long timeout = Math.min(subtask.timeoutOrDefault(defaultTimeout), maxTimeout);
		long elapsed = 0;
		int memory = subtask.memoryOrDefault(defaultMemory);
		int caseIndex = 0;
		for (TestCase testCase : subtask.cases()) {
			caseIndex++;
			long remaining = timeout - elapsed;
			if (remaining <= 0) {
				return SubtaskResult.failed(SubmissionVerdict.TIME_LIMIT_EXCEEDED, caseIndex,
						"Subtask exceeded its " + timeout + " ms execution-time limit.");
			}
			ProcessOutcome outcome = program.execute(testCase.input(), remaining, memory);
			long duration = Math.max(0, outcome.durationMs());
			elapsed = duration >= remaining ? timeout : elapsed + duration;
			if (outcome.timedOut()) {
				return SubtaskResult.failed(SubmissionVerdict.TIME_LIMIT_EXCEEDED, caseIndex,
						"Subtask exceeded its " + timeout + " ms execution-time limit.");
			}
			if (outcome.truncated()) {
				return SubtaskResult.failed(SubmissionVerdict.OUTPUT_LIMIT_EXCEEDED, caseIndex,
						"Program output exceeded the configured output limit.");
			}
			if (outcome.exitCode() != 0) {
				String details = diagnostic(outcome.output());
				String message = "Program exited with code " + outcome.exitCode() + ".";
				if (!details.isEmpty()) {
					message += " " + details;
				}
				return SubtaskResult.failed(SubmissionVerdict.RUNTIME_ERROR, caseIndex, message);
			}
			if (!OutputComparator.matches(testCase.expectedOutput(), outcome.output())) {
				return SubtaskResult.failed(SubmissionVerdict.WRONG_ANSWER, caseIndex,
						"Output did not match the expected result.");
			}
		}
		return SubtaskResult.accepted();
	}

	private static String diagnostic(String output) {
		if (output == null || output.isBlank()) {
			return "";
		}
		String text = output.strip();
		if (text.length() <= 2_000) {
			return text;
		}
		return text.substring(0, 2_000) + "\n[diagnostic truncated]";
	}

	private static Program createProgram(SubmitConfig config, Language language, String fileName, String code,
			int memoryMb) {
		SandboxedProgram sandboxedProgram = SandboxedProgram.create(config, language, fileName, code, memoryMb);
		return new Program() {
			@Override
			public ProcessOutcome compile(long timeoutMs) throws InterruptedException {
				return sandboxedProgram.compile(timeoutMs);
			}

			@Override
			public ProcessOutcome execute(String input, long timeoutMs, int executionMemoryMb)
					throws InterruptedException {
				return sandboxedProgram.execute(input, timeoutMs, executionMemoryMb);
			}

			@Override
			public void close() {
				sandboxedProgram.close();
			}
		};
	}

	/**
	 * Creates a program implementation for one submit batch.
	 */
	@FunctionalInterface
	interface ProgramFactory {

		Program create(SubmitConfig config, Language language, String fileName, String code, int memoryMb);

	}

	/**
	 * Minimal compiled program contract used by ordered subtask execution.
	 */
	interface Program extends AutoCloseable {

		ProcessOutcome compile(long timeoutMs) throws InterruptedException;

		ProcessOutcome execute(String input, long timeoutMs, int memoryMb) throws InterruptedException;

		@Override
		void close();

	}

}
