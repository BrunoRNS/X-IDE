package org.xide.sockets.controllers.competition;

import java.time.Duration;
import java.time.LocalDateTime;

import jakarta.websocket.Session;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;
import org.xide.states.CompetitionState;

/**
 * WebSocket controller for competition timing and the problem list.
 * {@code /competition/time-to-start} and {@code /competition/time-to-end} return seconds
 * until the scheduled start/end of {@link org.xide.states.CompetitionState}, or {@code
 * -1} when unset and {@code 0} once passed. {@code /competition/problem/list} returns
 * only ids and titles; PDFs are served by {@code GET /competition/problems/{id}/pdf} on
 * demand.
 *
 * @since v1.0.0
 * @author LuisOtavio13
 */
@WebSocketController
public class CompetitionSocketController {

	/**
	 * Lightweight problem descriptor sent to clients. The PDF itself is downloaded from
	 * {@code GET /competition/problems/{id}/pdf} only when the student opens it.
	 *
	 * @param id problem id
	 * @param title problem title
	 * @since v1.0.0
	 * @author LuisOtavio13
	 */
	public static record ProblemSummaryDto(Long id, String title) {
	}

	@WebSocketRoute("/competition/time-to-start")
	public long timeToStart(Session session) {
		return secondsUntil(CompetitionState.getStartDate());
	}

	@WebSocketRoute("/competition/time-to-end")
	public long timeToEnd(Session session) {
		return secondsUntil(CompetitionState.getEndDate());
	}

	@WebSocketRoute(value = "/competition/problem/list", protectedRoute = true)
	public ProblemSummaryDto[] listProblems(Session session) {
		if (!CompetitionState.isItStarted()) {
			return new ProblemSummaryDto[0];
		}
		return CompetitionState.getProblems()
			.stream()
			.map(problem -> new ProblemSummaryDto(problem.getId(), problem.getTitle()))
			.toArray(ProblemSummaryDto[]::new);
	}

	private static long secondsUntil(LocalDateTime target) {
		if (target == null) {
			return -1;
		}
		return Math.max(0, Duration.between(LocalDateTime.now(), target).toSeconds());
	}

}