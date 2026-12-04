package org.xide.sockets.controllers.competition;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xide.models.Problem;
import org.xide.states.CompetitionState;

/**
 * Unit tests for
 * {@link org.xide.sockets.controllers.competition.CompetitionSocketController} countdown
 * routes over {@link org.xide.states.CompetitionState}.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
class CompetitionSocketControllerTest {

	private final CompetitionSocketController controller = new CompetitionSocketController();

	@BeforeEach
	@SuppressWarnings("unused")
	void setUp() {
		reset();
	}

	@AfterEach
	@SuppressWarnings("unused")
	void tearDown() {
		reset();
	}

	@Test
	void timeToStartReturnsMinusOneWhenStartIsUnset() {
		assertEquals(-1L, controller.timeToStart(null));
	}

	@Test
	void timeToEndReturnsMinusOneWhenEndIsUnset() {
		assertEquals(-1L, controller.timeToEnd(null));
	}

	@Test
	void timeToStartCountsDownToAFutureStart() {
		CompetitionState.setStartDate(LocalDateTime.now().plusSeconds(120));

		long seconds = controller.timeToStart(null);

		assertTrue(seconds > 110 && seconds <= 120);
	}

	@Test
	void timeToStartReturnsZeroWhenStartIsPast() {
		CompetitionState.setStartDate(LocalDateTime.now().minusSeconds(60));

		assertEquals(0L, controller.timeToStart(null));
	}

	@Test
	void timeToEndCountsDownToAFutureEnd() {
		CompetitionState.setEndDate(LocalDateTime.now().plusSeconds(300));

		long seconds = controller.timeToEnd(null);

		assertTrue(seconds > 290 && seconds <= 300);
	}

	@Test
	void timeToEndReturnsZeroWhenEndIsPast() {
		CompetitionState.setEndDate(LocalDateTime.now().minusSeconds(60));

		assertEquals(0L, controller.timeToEnd(null));
	}

	@Test
	void listProblemsReturnsTheIdsAndTitlesOfTheCompetitionProblems() {
		Problem first = new Problem();
		first.setId(1L);
		first.setTitle("Sum");
		Problem second = new Problem();
		second.setId(2L);
		second.setTitle("Shortest Path");
		CompetitionState.setProblems(List.of(first, second));
		CompetitionState.setItStarted(true);

		CompetitionSocketController.ProblemSummaryDto[] problems = controller.listProblems(null);

		assertEquals(2, problems.length);
		assertEquals(1L, problems[0].id());
		assertEquals("Sum", problems[0].title());
		assertEquals(2L, problems[1].id());
		assertEquals("Shortest Path", problems[1].title());
	}

	@Test
	void listProblemsReturnsAnEmptyArrayWhenNoCompetitionWasStarted() {
		assertEquals(0, controller.listProblems(null).length);
	}

	private static void reset() {
		CompetitionState.stop();
		CompetitionState.setStartDate(null);
		CompetitionState.setEndDate(null);
	}

}