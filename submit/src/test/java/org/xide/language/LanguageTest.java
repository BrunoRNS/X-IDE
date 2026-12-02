package org.xide.language;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LanguageTest {

	@Test
	void resolvesByIdAliasAndCase() {
		assertEquals(Language.JAVASCRIPT, Language.fromId("JS").orElseThrow());
		assertEquals(Language.PYTHON, Language.fromId("python").orElseThrow());
		assertEquals(Language.CPP, Language.fromId("c++").orElseThrow());
	}

	@Test
	void resolvesByExtensionWithOrWithoutDot() {
		assertEquals(Language.PYTHON, Language.fromExtension("py").orElseThrow());
		assertEquals(Language.CPP, Language.fromExtension(".cpp").orElseThrow());
		assertEquals(Language.KOTLIN, Language.fromExtension("kt").orElseThrow());
		assertEquals(Language.KOTLIN, Language.fromExtension("kts").orElseThrow());
	}

	@Test
	void resolvePrefersTheExplicitId() {
		assertEquals(Language.CPP, Language.resolve("cpp", "main.py"));
		assertEquals(Language.PYTHON, Language.resolve(null, "main.py"));
	}

	@Test
	void rejectsUnknownLanguages() {
		assertTrue(Language.fromId("brainfuck").isEmpty());
		assertThatThrownBy(() -> Language.resolve("brainfuck", "main.unknown"))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void onlySimpleIdeDebugLanguagesAreDebuggable() {
		assertTrue(Language.JAVA.debuggable());
		assertTrue(Language.GO.debuggable());
		assertTrue(Language.JAVASCRIPT.debuggable());
		assertTrue(Language.PYTHON.debuggable());
		assertTrue(!Language.C.debuggable());
		assertTrue(!Language.CPP.debuggable());
		assertTrue(!Language.CSHARP.debuggable());
		assertTrue(!Language.RUST.debuggable());
		assertTrue(!Language.KOTLIN.debuggable());
		assertTrue(!Language.GROOVY.debuggable());
	}

	@Test
	void scalesExecutionDefaultsByMeasuredLanguageRuntime() {
		assertEquals(2_000, Language.C.defaultExecutionTimeoutMs(2_000));
		assertEquals(2_000, Language.RUST.defaultExecutionTimeoutMs(2_000));
		assertEquals(4_000, Language.PYTHON.defaultExecutionTimeoutMs(2_000));
		assertEquals(4_000, Language.JAVA.defaultExecutionTimeoutMs(2_000));
		assertEquals(6_000, Language.GROOVY.defaultExecutionTimeoutMs(2_000));
		assertEquals(8_000, Language.KOTLIN.defaultExecutionTimeoutMs(2_000));
	}

	@Test
	void usesLanguageSpecificDebugDefaults() {
		assertEquals(120_000, Language.JAVA.defaultDebugTimeoutMs());
		assertEquals(60_000, Language.GO.defaultDebugTimeoutMs());
		assertEquals(60_000, Language.JAVASCRIPT.defaultDebugTimeoutMs());
		assertEquals(60_000, Language.PYTHON.defaultDebugTimeoutMs());
	}

	@Test
	void sanitizesClientFileNames() {
		assertEquals("Main.java", Language.JAVA.defaultFileName());
		assertEquals("Main.java", Language.JAVA.safeFileName("solution.java"));
		assertEquals("main.py", Language.PYTHON.safeFileName(null));
		assertEquals("main.py", Language.PYTHON.safeFileName("../../etc/passwd"));
		assertEquals("solution.py", Language.PYTHON.safeFileName("solution.py"));
		assertEquals("main.py", Language.PYTHON.safeFileName("solution.cpp"));
		assertEquals("main.kt", Language.KOTLIN.defaultFileName());
		assertEquals("solution.kt", Language.KOTLIN.safeFileName("solution.kt"));
		assertEquals("solution.kts", Language.KOTLIN.safeFileName("solution.kts"));
	}

}
