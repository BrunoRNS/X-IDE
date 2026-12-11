package org.xide.sandbox.test;

import org.xide.config.SubmitConfig;
import org.xide.language.Language;
import org.xide.language.test.TestResult;
import org.xide.sandbox.ProcessOutcome;
import org.xide.sandbox.SandboxedProgram;

/**
 * Low-level test execution: compiles the program once and runs it once with the complete
 * input.
 *
 * <p>
 * Compilation failures return the compiler diagnostics with {@code time = null} and
 * {@code compileError = true}. A timeout returns the partial output with {@code time =
 * null}. A normal Docker-worker run reports user CPU time in seconds.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
public final class TestSandbox {

	private static final String COMPILER_DIAGNOSTIC_PREFIX = "ERROR: Could not compile ";

	/**
	 * Runs a program.
	 * @param config worker configuration
	 * @param language resolved language
	 * @param fileName source file name
	 * @param code source code
	 * @param input standard input delivered with EOF
	 * @param timeout execution timeout in milliseconds
	 * @param compileTimeout compilation timeout in milliseconds
	 * @param memoryMb memory limit
	 * @return the structured result
	 * @throws InterruptedException when the worker is interrupted
	 */
	public TestResult run(SubmitConfig config, Language language, String fileName, String code, String input,
			long timeout, long compileTimeout, int memoryMb) throws InterruptedException {
		try (SandboxedProgram program = SandboxedProgram.create(config, language, fileName, code, memoryMb)) {
			ProcessOutcome compiled = program.compile(compileTimeout);
			if (!compiled.succeeded()) {
				return new TestResult(compiled.output(), null, false, true);
			}
			ProcessOutcome outcome = program.executeWithUserCpuTime(input, timeout, memoryMb);
			if (isSimpleIdeCompilerDiagnostic(language, outcome.output())) {
				return new TestResult(outcome.output(), null, false, true);
			}
			Double seconds = outcome.timedOut() ? null : outcome.durationMs() / 1000.0;
			return new TestResult(outcome.output(), seconds, outcome.timedOut(), null);
		}
	}

	private static boolean isSimpleIdeCompilerDiagnostic(Language language, String output) {
		return switch (language) {
			case JAVA, KOTLIN, GROOVY -> output.startsWith(COMPILER_DIAGNOSTIC_PREFIX);
			default -> false;
		};
	}

}
