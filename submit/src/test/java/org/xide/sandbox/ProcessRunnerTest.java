package org.xide.sandbox;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProcessRunnerTest {

	static List<String> javaCommand(String mainClass) {
		Path javaBinary = Path.of(System.getProperty("java.home"), "bin", "java");
		return List.of(javaBinary.toString(), "-cp", System.getProperty("java.class.path"), mainClass);
	}

	@Test
	void deliversTheWholeInputAndClosesStdin() throws Exception {
		ProcessOutcome outcome = new ProcessRunner(1_024).run(javaCommand(EchoFixture.class.getName()), Path.of("."),
				"hello\nEOF\n", 20_000, Map.of());

		assertTrue(outcome.succeeded());
		assertFalse(outcome.timedOut());
		assertEquals("hello\nEOF\n", outcome.output());
	}

	@Test
	void cutsOutputAtTheConfiguredByteCap() throws Exception {
		ProcessOutcome outcome = new ProcessRunner(1_024).run(javaCommand(FloodFixture.class.getName()), Path.of("."),
				"", 1_000, Map.of());

		assertTrue(outcome.timedOut());
		assertTrue(outcome.truncated());
		assertTrue(outcome.output().length() <= 1_024);
	}

}
