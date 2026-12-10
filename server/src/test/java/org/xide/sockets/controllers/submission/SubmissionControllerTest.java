package org.xide.sockets.controllers.submission;

import java.lang.reflect.Proxy;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.websocket.Session;
import org.junit.jupiter.api.Test;
import org.xide.models.User;
import org.xide.models.enums.SubmissionState;
import org.xide.protocol.SocketMessage;
import org.xide.protocol.SocketMessageCodec;
import org.xide.repository.SubmissionRepository.SubmissionSummary;
import org.xide.sockets.ClientSessions;
import org.xide.sockets.annotations.WebSocketRouter;

class SubmissionControllerTest {

	@Test
	void returnsSubmissionsForTheAuthenticatedUserAndRequestedProblem() {
		Session session = fakeSession();
		ClientSessions.registerLogin(new User("Ada", "secret", "ada@example.com", 12L), session);
		try {
			SubmissionController controller = new SubmissionController();
			controller.submissionLookup = (userId, problemId) -> {
				assertEquals(12L, userId);
				assertEquals(34L, problemId);
				return List.of(new SubmissionSummary(12L, 34L, SubmissionState.ACCEPTED,
						LocalDateTime.of(2026, 12, 10, 13, 0)));
			};
			WebSocketRouter router = new WebSocketRouter();
			router.register(controller);

			SocketMessage request = SocketMessage.text("/problem/submission/me",
					new SubmissionController.DtoGetSubmission(34L));
			SocketMessage expected = SocketMessage.response("/problem/submission/me", SocketMessageCodec
				.toJsonNode(List.of(new SubmissionController.SubmissionDto(12L, 34L, "accepted", "2026-12-10T13:00"))));

			assertTrue(router.isProtected("/problem/submission/me"));
			assertEquals(Optional.of(expected), router.dispatch(request, session));
		}
		finally {
			ClientSessions.unregister(session);
		}
	}

	@Test
	void rejectsRequestsWithoutAnAuthenticatedUser() {
		Session session = fakeSession();
		SubmissionController controller = new SubmissionController();
		controller.submissionLookup = (userId, problemId) -> {
			throw new AssertionError("Submission lookup must not run for an unauthenticated session");
		};
		WebSocketRouter router = new WebSocketRouter();
		router.register(controller);

		IllegalStateException exception = assertThrows(IllegalStateException.class,
				() -> {
					router.dispatch(SocketMessage.text("/problem/submission/me", Map.of("idProblem", 34L)), session);
				});
		assertTrue(exception.getCause() instanceof IllegalArgumentException);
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

}
