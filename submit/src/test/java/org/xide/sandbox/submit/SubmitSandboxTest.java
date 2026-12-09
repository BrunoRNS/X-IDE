package org.xide.sandbox.submit;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.xide.language.Language;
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
		assertTrue(program.inputs.isEmpty());
		assertTrue(program.closed);
	}

	private static final class RecordingProgram implements SubmitSandbox.Program {

		private final List<String> inputs = new ArrayList<>();

		private final List<Long> timeouts = new ArrayList<>();

		private final List<Integer> memories = new ArrayList<>();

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
			return new ProcessOutcome(input, 0, false, false, 0);
		}

		@Override
		public void close() {
			closed = true;
		}

	}

}
