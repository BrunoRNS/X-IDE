package org.xide.sandbox.time;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TimeLimitTest {

	@Test
	void usesTheDefaultWhenRequestedIsMissing() {
		assertEquals(5_000, TimeLimit.resolve(null, 5_000, 60_000).millis());
	}

	@Test
	void usesTheDefaultForZeroAndNegativeValues() {
		assertEquals(5_000, TimeLimit.resolve(0L, 5_000, 60_000).millis());
		assertEquals(5_000, TimeLimit.resolve(-10L, 5_000, 60_000).millis());
	}

	@Test
	void keepsAValidRequest() {
		assertEquals(2_000, TimeLimit.resolve(2_000L, 5_000, 60_000).millis());
	}

	@Test
	void clampsAtTheMaximum() {
		assertEquals(60_000, TimeLimit.resolve(120_000L, 5_000, 60_000).millis());
	}

	@Test
	void neverReturnsLessThanOneMillisecond() {
		assertEquals(1, new TimeLimit(0).millis());
		assertEquals(1, TimeLimit.resolve(1L, 5_000, 0).millis());
	}

}
