package org.xide.controller.problems;

import java.util.List;

import org.xide.editor.service.AllowedLanguagesService;
import org.xide.problem.dto.CompetitionDataDTO;
import org.xide.problem.service.CompetitionService;
import org.xide.problem.service.ProblemService;
import org.xide.sockets.annotations.SocketBody;
import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

/**
 * Client-side controller receiving the competition countdown and the lightweight problem
 * list from the server.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
@WebSocketController
public class GetProblems {

	@WebSocketRoute("/competition/time-to-start")
	public void timeToStart(@SocketBody long time) {
		CompetitionService.setCompetitionTime(time);
	}

	@WebSocketRoute("/competition/time-to-end")
	public void timeToEnd(@SocketBody long time) {
		CompetitionService.setCompetitionEndTime(time);
	}

	@WebSocketRoute("/competition/problem/list")
	public void listProblems(@SocketBody CompetitionDataDTO competition) {
		ProblemService.setProblems(List.of(competition.problems()));
		AllowedLanguagesService.setAllowedLanguages(List.of(competition.allowedLanguages()));
	}

}
