package org.xide.ia;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CodeValidatorServiceTest {

	@Test
	void retainsRestrictionForItsTargetLanguage() {
		String restriction = "For Java, use ArrayList<Integer>.";

		assertEquals(restriction, CodeValidatorService.restrictionForLanguage(restriction, "java"));
	}

	@Test
	void excludesLanguageScopedRestrictionFromOtherTargets() {
		assertEquals(
				"The original teacher restriction is scoped only to java. The target language is c, so the restriction does not apply to this submission.",
				CodeValidatorService.restrictionForLanguage("For Java, use ArrayList<Integer>.", "c"));
	}

	@Test
	void preservesUnscopedRestrictions() {
		String restriction = "Do not use recursion. For Java, use ArrayList<Integer>.";

		assertEquals(restriction, CodeValidatorService.restrictionForLanguage(restriction, "c"));
	}

}
