package org.xide.sockets.controllers.competition;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import jakarta.websocket.Session;
import org.xide.models.Problem;
import org.xide.models.enums.Lang;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;
import org.xide.states.CompetitionState;

/**
 * WebSocket controller for competition timing and the problem list.
 * {@code /competition/time-to-start} and {@code /competition/time-to-end} return seconds
 * until the scheduled start/end of {@link org.xide.states.CompetitionState}, or {@code
 * -1} when unset and {@code 0} once passed. The protected
 * {@code /competition/problem/list} route returns problem summaries and permitted
 * competition languages; PDFs are served by {@code GET /competition/problems/{id}/pdf} on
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

	/**
	 * Language permitted by at least one problem in the active competition.
	 *
	 * @param id stable language id
	 * @param displayName human-readable language name
	 * @param fileExtension source file extension
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	public static record AllowedLanguageDto(String id, String displayName, String fileExtension) {
	}

	/**
	 * Active competition data needed by the desktop client.
	 *
	 * @param problems lightweight problem descriptors
	 * @param allowedLanguages languages permitted by the competition
	 * @since v1.1.0
	 * @author BrunoRNS
	 */
	public static record CompetitionDataDto(ProblemSummaryDto[] problems, AllowedLanguageDto[] allowedLanguages) {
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
	public CompetitionDataDto listProblems(Session session) {
		if (!CompetitionState.isItStarted()) {
			return new CompetitionDataDto(new ProblemSummaryDto[0], new AllowedLanguageDto[0]);
		}
		List<Problem> problems = CompetitionState.getProblems();
		ProblemSummaryDto[] summaries = problems.stream()
			.map(problem -> new ProblemSummaryDto(problem.getId(), problem.getTitle()))
			.toArray(ProblemSummaryDto[]::new);
		AllowedLanguageDto[] allowedLanguages = Arrays.stream(Lang.values())
			.filter(language -> problems.stream()
				.anyMatch(problem -> problem.getTimes() != null && problem.getTimes().containsKey(language)))
			.map(language -> new AllowedLanguageDto(language.toString(), language.displayName(),
					language.fileExtension()))
			.toArray(AllowedLanguageDto[]::new);
		return new CompetitionDataDto(summaries, allowedLanguages);
	}

	private static long secondsUntil(LocalDateTime target) {
		if (target == null) {
			return -1;
		}
		return Math.max(0, Duration.between(LocalDateTime.now(), target).toSeconds());
	}

}