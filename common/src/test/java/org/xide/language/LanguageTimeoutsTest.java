package org.xide.language;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Verifies shared language-specific fast-execution timeout defaults.
 *
 * @since v1.1.0
 * @author BrunoRNS
 */
class LanguageTimeoutsTest {

	@Test
	void appliesTheSubmitWorkerFactorsForEachLanguage() {
		assertEquals(5_000, LanguageTimeouts.defaultExecutionTimeoutMs("c", null, 5_000));
		assertEquals(5_000, LanguageTimeouts.defaultExecutionTimeoutMs("cpp", null, 5_000));
		assertEquals(5_000, LanguageTimeouts.defaultExecutionTimeoutMs("go", null, 5_000));
		assertEquals(5_000, LanguageTimeouts.defaultExecutionTimeoutMs("rust", null, 5_000));
		assertEquals(10_000, LanguageTimeouts.defaultExecutionTimeoutMs("java", null, 5_000));
		assertEquals(10_000, LanguageTimeouts.defaultExecutionTimeoutMs("python3", null, 5_000));
		assertEquals(10_000, LanguageTimeouts.defaultExecutionTimeoutMs("javascript", null, 5_000));
		assertEquals(15_000, LanguageTimeouts.defaultExecutionTimeoutMs("groovy", null, 5_000));
		assertEquals(20_000, LanguageTimeouts.defaultExecutionTimeoutMs("kotlin", null, 5_000));
		assertEquals(10_000, LanguageTimeouts.defaultExecutionTimeoutMs("csharp", null, 5_000));
	}

	@Test
	void resolvesAnUnknownLanguageByFileExtensionAndFallsBackToTheBaseOtherwise() {
		assertEquals(4_000, LanguageTimeouts.defaultExecutionTimeoutMs("not-a-language", "main.py", 2_000));
		assertEquals(2_000, LanguageTimeouts.defaultExecutionTimeoutMs("not-a-language", null, 2_000));
	}

	@Test
	void clampsTheBaseAndSaturatesInsteadOfOverflowing() {
		assertEquals(2, LanguageTimeouts.defaultExecutionTimeoutMs("java", null, 0));
		assertEquals(Long.MAX_VALUE, LanguageTimeouts.defaultExecutionTimeoutMs("kotlin", null, Long.MAX_VALUE));
	}

}
