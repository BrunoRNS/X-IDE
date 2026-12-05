package org.xide.sockets.controllers.competition;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.websocket.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xide.models.Problem;
import org.xide.models.User;
import org.xide.models.enums.Lang;
import org.xide.protocol.SocketMessage;
import org.xide.sockets.ClientSessions;
import org.xide.sockets.annotations.WebSocketRouter;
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

		CompetitionSocketController.CompetitionDataDto data = controller.listProblems(null);
		CompetitionSocketController.ProblemSummaryDto[] problems = data.problems();

		assertEquals(2, problems.length);
		assertEquals(1L, problems[0].id());
		assertEquals("Sum", problems[0].title());
		assertEquals(2L, problems[1].id());
		assertEquals("Shortest Path", problems[1].title());
	}

	@Test
	void loggedInStudentReceivesOnlyLanguagesPermittedByActiveCompetition() {
		Session session = fakeSession();
		Problem javaProblem = new Problem();
		javaProblem.setId(1L);
		javaProblem.setTitle("Java problem");
		javaProblem.setTimes(Map.of(Lang.JAVA, 1_000.0));
		Problem pythonProblem = new Problem();
		pythonProblem.setId(2L);
		pythonProblem.setTitle("Python problem");
		pythonProblem.setTimes(Map.of(Lang.PYTHON, 1_000.0));
		CompetitionState.setProblems(List.of(javaProblem, pythonProblem));
		CompetitionState.setItStarted(true);
		ClientSessions.registerLogin(new User("Ada", "secret", "ada@example.com", 1L), session);

		try {
			WebSocketRouter router = new WebSocketRouter();
			router.register(controller);
			assertTrue(router.isProtected("/competition/problem/list"));
			assertTrue(ClientSessions.isLogged(session));

			SocketMessage response = router.dispatch(new SocketMessage("/competition/problem/list", null), session)
				.orElseThrow();

			assertEquals(2, response.payload().get("allowedLanguages").size());
			assertEquals("python", response.payload().get("allowedLanguages").get(0).get("id").asText());
			assertEquals(".py", response.payload().get("allowedLanguages").get(0).get("fileExtension").asText());
			assertEquals("java", response.payload().get("allowedLanguages").get(1).get("id").asText());
		}
		finally {
			ClientSessions.unregister(session);
		}
	}

	@Test
	void listProblemsReturnsAnEmptyArrayWhenNoCompetitionWasStarted() {
		assertEquals(0, controller.listProblems(null).problems().length);
		assertEquals(0, controller.listProblems(null).allowedLanguages().length);
	}

	private static Session fakeSession() {
		return (Session) Proxy.newProxyInstance(Session.class.getClassLoader(), new Class<?>[] { Session.class },
				(proxy, method, args) -> switch (method.getName()) {
					case "hashCode" -> System.identityHashCode(proxy);
					case "equals" -> proxy == args[0];
					case "toString" -> "fake-session";
					default -> null;
				});
	}

	private static void reset() {
		CompetitionState.stop();
		CompetitionState.setStartDate(null);
		CompetitionState.setEndDate(null);
	}

}