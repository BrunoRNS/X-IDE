package org.xide.sandbox.submit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OutputComparatorTest {

	@Test
	void normalizesCrlfAndTrailingWhitespace() {
		assertEquals("a\nb", OutputComparator.normalize("a  \r\nb\t\r\n\r\n"));
	}

	@Test
	void matchesWhenOnlyWhitespaceDiffers() {
		assertTrue(OutputComparator.matches("3\n", "3   \r\n\r\n"));
	}

	@Test
	void failsOnAnInternalDifference() {
		assertFalse(OutputComparator.matches("3", "4"));
		assertFalse(OutputComparator.matches("a b", "a  b"));
	}

	@Test
	void handlesNullAsEmpty() {
		assertEquals("", OutputComparator.normalize(null));
		assertTrue(OutputComparator.matches(null, " \n"));
	}

}
