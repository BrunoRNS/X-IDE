package org.xide.problem.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Unit tests for the countdown formatting and rounding used by {@link StartCompetition}.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
class StartCompetitionTest {

	@Test
	void formatsSecondsAsHoursMinutesAndSeconds() {
		assertEquals("00:00:59", StartCompetition.formatDuration(59));
		assertEquals("00:01:00", StartCompetition.formatDuration(60));
		assertEquals("01:01:01", StartCompetition.formatDuration(3661));
	}

	@Test
	void roundsPartialSecondsUpInsteadOfDroppingOneImmediately() {
		assertEquals(120, StartCompetition.remainingSeconds(120_000_000_000L, 0L));
		assertEquals(120, StartCompetition.remainingSeconds(120_000_000_000L, 1L));
		assertEquals(119, StartCompetition.remainingSeconds(120_000_000_000L, 1_000_000_000L));
		assertEquals(0, StartCompetition.remainingSeconds(0L, 1L));
	}

}
