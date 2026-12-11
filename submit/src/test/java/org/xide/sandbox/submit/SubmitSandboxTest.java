package org.xide.sandbox.submit;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.xide.language.Language;
import org.xide.language.submit.SubmissionVerdict;
import org.xide.language.submit.Subtask;
import org.xide.language.submit.TestCase;
import org.xide.sandbox.ProcessOutcome;

class SubmitSandboxTest {

	@Test
	void compilesOnceAndRunsEveryCaseAcrossOrderedSubtasks() throws InterruptedException {
		RecordingProgram program = new RecordingProgram();
		SubmitSandbox sandbox = new SubmitSandbox((config, language, fileName, code, memoryMb) -> {
			program.compileMemoryMb = memoryMb;
			return program;
		});
		List<Subtask> subtasks = List.of(
				new Subtask(1_000L, 128, List.of(new TestCase("first", "first"), new TestCase("second", "second"))),
				new Subtask(8_000L, 256, List.of(new TestCase("third", "expected different output"))));

		var result = sandbox.run(null, Language.PYTHON, "main.py", "print(input())", subtasks, 5_000, 6_000, 64,
				10_000);

		assertEquals(1, program.compileCount);
		assertEquals(List.of("first", "second", "third"), program.inputs);
		assertEquals(List.of(1_000L, 1_000L, 6_000L), program.timeouts);
		assertEquals(List.of(128, 128, 256), program.memories);
		assertEquals(256, program.compileMemoryMb);
		assertEquals(10_000, program.compileTimeoutMs);
		assertEquals(List.of(true, false), result.subtasks());
		assertEquals(SubmissionVerdict.WRONG_ANSWER, result.subtaskResults().get(1).verdict());
		assertFalse(result.passed());
		assertTrue(program.closed);
	}

	@Test
	void compilationFailureFailsEverySubtaskWithoutRunningCases() throws InterruptedException {
		RecordingProgram program = new RecordingProgram();
		program.compilation = new ProcessOutcome("compile error", 1, false, false, 0);
		SubmitSandbox sandbox = new SubmitSandbox((config, language, fileName, code, memoryMb) -> program);
		List<Subtask> subtasks = List.of(new Subtask(null, null, List.of(new TestCase("", "one"))),
				new Subtask(null, null, List.of(new TestCase("", "two"))));

		var result = sandbox.run(null, Language.PYTHON, "main.py", "invalid", subtasks, 5_000, 6_000, 64, 10_000);

		assertEquals(List.of(false, false), result.subtasks());
		assertEquals(SubmissionVerdict.COMPILATION_ERROR, result.subtaskResults().get(0).verdict());
		assertEquals("compile error", result.subtaskResults().get(0).message());
		assertTrue(program.inputs.isEmpty());
		assertTrue(program.closed);
	}

	@Test
	void appliesExecutionBudgetIndependentlyToEachSubtask() throws InterruptedException {
		RecordingProgram program = new RecordingProgram();
		program.executionDurations = Map.of("first", 60L, "second", 60L, "third", 60L);
		SubmitSandbox sandbox = new SubmitSandbox((config, language, fileName, code, memoryMb) -> program);
		List<Subtask> subtasks = List.of(
				new Subtask(100L, 128,
						List.of(new TestCase("first", "first"), new TestCase("second", "second"),
								new TestCase("not-run", "not-run"))),
				new Subtask(100L, 128, List.of(new TestCase("third", "third"))));

		var result = sandbox.run(null, Language.PYTHON, "main.py", "print(input())", subtasks, 5_000, 6_000, 64,
				10_000);

		assertEquals(List.of("first", "second", "third"), program.inputs);
		assertEquals(List.of(100L, 40L, 100L), program.timeouts);
		assertEquals(List.of(false, true), result.subtasks());
		assertEquals(SubmissionVerdict.TIME_LIMIT_EXCEEDED, result.subtaskResults().get(0).verdict());
		assertEquals(SubmissionVerdict.ACCEPTED, result.subtaskResults().get(1).verdict());
	}

	@Test
	void reportsRuntimeErrorsAndOutputLimitFailures() throws InterruptedException {
		RecordingProgram program = new RecordingProgram();
		program.exitCodes = Map.of("runtime", 1);
		program.truncatedInputs = List.of("too much output");
		SubmitSandbox sandbox = new SubmitSandbox((config, language, fileName, code, memoryMb) -> program);
		List<Subtask> subtasks = List.of(new Subtask(1_000L, 128, List.of(new TestCase("runtime", "ok"))),
				new Subtask(1_000L, 128, List.of(new TestCase("too much output", "ok"))));

		var result = sandbox.run(null, Language.PYTHON, "main.py", "print(input())", subtasks, 5_000, 6_000, 64,
				10_000);

		assertEquals(List.of(false, false), result.subtasks());
		assertEquals(SubmissionVerdict.RUNTIME_ERROR, result.subtaskResults().get(0).verdict());
		assertEquals("Program exited with code 1. runtime", result.subtaskResults().get(0).message());
		assertEquals(SubmissionVerdict.OUTPUT_LIMIT_EXCEEDED, result.subtaskResults().get(1).verdict());
	}

	private static final class RecordingProgram implements SubmitSandbox.Program {

		private final List<String> inputs = new ArrayList<>();

		private final List<Long> timeouts = new ArrayList<>();

		private final List<Integer> memories = new ArrayList<>();

		private Map<String, Long> executionDurations = Map.of();

		private Map<String, Integer> exitCodes = Map.of();

		private List<String> truncatedInputs = List.of();

		private ProcessOutcome compilation = new ProcessOutcome("", 0, false, false, 0);

		private int compileCount;

		private int compileMemoryMb;

		private long compileTimeoutMs;

		private boolean closed;

		@Override
		public ProcessOutcome compile(long timeoutMs) {
			compileCount++;
			compileTimeoutMs = timeoutMs;
			return compilation;
		}

		@Override
		public ProcessOutcome execute(String input, long timeoutMs, int memoryMb) {
			inputs.add(input);
			timeouts.add(timeoutMs);
			memories.add(memoryMb);
			long duration = executionDurations.getOrDefault(input, 0L);
			boolean timedOut = duration > timeoutMs;
			boolean truncated = truncatedInputs.contains(input);
			int exitCode = timedOut ? -1 : exitCodes.getOrDefault(input, 0);
			return new ProcessOutcome(input, exitCode, timedOut, truncated, Math.min(duration, timeoutMs));
		}

		@Override
		public void close() {
			closed = true;
		}

	}

}
